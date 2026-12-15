"""Synchronous client for portable communities and personal Spaces."""

from dataclasses import dataclass
from typing import Callable, Literal
from datetime import datetime, date, timezone
from urllib.parse import urlsplit, urlencode
from urllib.request import build_opener, HTTPRedirectHandler, Request
from urllib.error import HTTPError
import json
import re
import warnings

EUROSKY = "https://eurosky.social"
VIBE = "https://id.vibemarket.pheise.de"
BLUESKY = "https://bsky.social"
GRAIN = "https://groups.grain.social"
ATMOSYNTH = "https://groups.atmosynth.at"
NS = "de.pheise.vibemarket."
PERSONAL = NS + "personal"
POLICY = "com.atproto.personalspace.policy"
FOLLOW = "app.bsky.graph.follow"
TYPES = {
    name: NS + name
    for name in [
        "dating", "music", "meetup", "learning", "gaming",
        "secondhand", "photography", "football",
    ]
}
TYPES["running"] = "space.for-my.activity"
# Deprecated. Use vault_scope for one feature instead of the mixed library.
PRIVATE_SCOPE = (
    "space:"
    + PERSONAL
    + "?manage=create"
    + "".join("&collection=" + s for s in [NS + "friend", *TYPES.values()])
)
GROUP_SCOPE = "atproto repo:org.atgrp.declaration space:de.pheise.vibemarket.board?manage=create&action=read"


class VibeError(Exception):
    def __init__(self, status, code):
        super().__init__(f"VibeMarket: {code} ({status})")
        self.status = status
        self.code = code


class _NoRedirect(HTTPRedirectHandler):
    def redirect_request(self, *args, **kwargs):
        return None


def _origin(url):
    u = urlsplit(url)
    if (
        u.scheme != "https"
        or not u.hostname
        or u.username is not None
        or u.query
        or u.fragment
        or u.path not in ("", "/")
    ):
        raise ValueError("Expected HTTPS origin")
    return url.rstrip("/")


def _http(origin, token=None):
    base = _origin(origin)
    opener = build_opener(_NoRedirect())

    def send(path, body=None):
        headers = {"Authorization": "Bearer " + token} if token else {}
        if body is not None:
            headers["Content-Type"] = "application/json"
        request = Request(
            base + path,
            json.dumps(body).encode() if body is not None else None,
            headers,
        )
        try:
            with opener.open(request, timeout=20) as res:
                return json.load(res)
        except HTTPError as exc:
            try:
                code = json.load(exc).get("error", "RequestFailed")
            except (ValueError, AttributeError):
                code = "RequestFailed"
            raise VibeError(exc.code, code) from None

    return send


def _did(value):
    if not re.fullmatch(r"did:[a-z0-9]+:[A-Za-z0-9._:%-]+", value):
        raise ValueError("Invalid DID")
    return value


def _label(value):
    if not value.strip() or len(value.encode()) > 300:
        raise ValueError("Expected 1–300 UTF-8 bytes")
    return value.strip()


def _positive(value):
    if type(value) is not int or not 1 <= value <= 9007199254740991:
        raise ValueError("Expected positive integer")
    return value


def _time(dt):
    if dt.tzinfo is None:
        raise ValueError("Include a timezone")
    return (
        dt.astimezone(timezone.utc)
        .isoformat(timespec="milliseconds")
        .replace("+00:00", "Z")
    )


def _record(kind, **fields):
    return {"$type": kind, "createdAt": _time(datetime.now(timezone.utc)), **fields}


def activity(kind, **fields):
    """Build an allowlisted record. Distances are in metres and times in seconds."""
    props = {
        "music": ("artist", "track"),
        "dating": ("introduction", "interest"),
        "learning": ("topic", "minutes"),
        "gaming": ("game", "mode"),
        "meetup": ("title", "starts_at"),
        "running": ("meters", "seconds", "day"),
        "secondhand": ("item", "condition", "euro_cents"),
        "photography": ("theme", "prompt"),
        "football": ("team", "competition"),
    }
    if kind not in props or set(fields) != set(props[kind]):
        raise ValueError("Unexpected activity fields")
    if kind == "running":
        day = date.fromisoformat(fields["day"]).isoformat()
        return _record(
            TYPES[kind],
            sport="run",
            startedAt=day + "T12:00:00.000Z",
            startedAtPrecision="day",
            distance=str(_positive(fields["meters"])),
            movingTime=_positive(fields["seconds"]),
        )
    if kind == "secondhand":
        price = fields["euro_cents"]
        if type(price) is not int or not 0 <= price <= 2147483647:
            raise ValueError("Expected a non-negative 32-bit price in euro cents")
        return _record(
            TYPES[kind],
            item=_label(fields["item"]),
            condition=_label(fields["condition"]),
            euroCents=price,
        )
    if kind == "meetup":
        return _record(
            TYPES[kind],
            title=_label(fields["title"]),
            startsAt=_time(fields["starts_at"]),
        )
    return _record(
        TYPES[kind],
        **{
            k: (_positive(v) if k == "minutes" else _label(v))
            for k, v in fields.items()
        },
    )


def create_account(provider, authorize, scope="atproto"):
    """Open the provider's registration flow using your OAuth adapter."""
    return authorize(_origin(provider), scope, "create")


def create_group(host, authorize):
    """authorize(issuer, scope, prompt) returns a signed group Client."""
    return authorize(_origin(host), GROUP_SCOPE, "create")


@dataclass(frozen=True)
class LibraryPage:
    status: Literal["ok", "partial", "denied", "missingSpace", "unavailable"]
    records: list[dict]
    next: Callable[[], "LibraryPage"] | None = None


@dataclass(frozen=True)
class PersonalLibrary:
    did: str
    memberships: LibraryPage
    friends: LibraryPage
    activities: LibraryPage


def _library_page(read, field=None, cursor=None, cursors=frozenset(), identities=frozenset()):
    try:
        page = read(cursor)
        rows = page["records"]
        if not isinstance(rows, list):
            raise ValueError("Invalid page")
    except VibeError as exc:
        if exc.status in (401, 403):
            return LibraryPage("denied", [])
        if field != "community" and exc.code == "SpaceNotFound":
            return LibraryPage("missingSpace", [])
        return LibraryPage("unavailable", [])
    except Exception:
        return LibraryPage("unavailable", [])

    token = page.get("cursor")
    partial = token is not None and (not isinstance(token, str) or token in cursors)
    seen, records = set(identities), []
    for row in rows:
        if not isinstance(row, dict) or not isinstance(row.get("value"), dict):
            partial = True
            continue
        if field:
            key = row["value"].get(field)
        else:
            key = row.get("rkey")
            if not key and isinstance(row.get("uri"), str):
                key = row["uri"].rsplit("/", 1)[-1]
        if not isinstance(key, str) or not key.strip():
            partial = True
            continue
        if key not in seen:
            records.append(row)
            seen.add(key)
    if partial:
        return LibraryPage("partial", records)
    if not token:
        return LibraryPage("ok", records)
    return LibraryPage(
        "ok", records,
        lambda: _library_page(read, field, token, cursors | {token}, seen),
    )


class Client:
    def __init__(self, did, send):
        self.did = _did(did)
        self._send = send

    @classmethod
    def login(cls, pds, identifier, app_password):
        """For public data in scripts on a trusted PDS."""
        session = _http(pds)(
            "/xrpc/com.atproto.server.createSession",
            {"identifier": identifier, "password": app_password},
        )
        return cls(session["did"], _http(pds, session["accessJwt"]))

    def _rpc(self, method, params, write=False):
        path = "/xrpc/com.atproto." + method
        return (
            self._send(path, params)
            if write
            else self._send(path + "?" + urlencode(params), None)
        )

    @property
    def private_space(self):
        return f"at:space/{self.did}/{PERSONAL}/self"

    def create_private_space(self):
        space = self._rpc(
            "space.createSpace",
            dict(spaceType=PERSONAL, skey="self", policy={"$type": POLICY}),
            True,
        )["space"]
        if space != self.private_space:
            raise ValueError("Unexpected space")
        return space

    def _target(self, private):
        if not private:
            return {"repo": self.did}
        space = self.private_space
        info = self._rpc("space.getSpace", {"space": space})
        if info["space"] != space or info["policy"]["$type"] != POLICY:
            raise ValueError("Expected personal space")
        return dict(space=space, repo=self.did)

    def _create(self, value, private=False):
        return self._rpc(
            "space.createRecord" if private else "repo.createRecord",
            dict(self._target(private), collection=value["$type"], record=value),
            True,
        )

    def _list(self, collection, cursor, private=False):
        data = dict(self._target(private), collection=collection)
        if cursor:
            data["cursor"] = cursor
        return self._rpc("space.listRecords" if private else "repo.listRecords", data)

    def _delete(self, collection, key, private=False):
        if not re.fullmatch(r"[a-zA-Z0-9._~:-]{1,512}", key) or key in (".", ".."):
            raise ValueError("Invalid record key")
        return self._rpc(
            "space.deleteRecord" if private else "repo.deleteRecord",
            dict(self._target(private), collection=collection, rkey=key),
            True,
        )

    def declare_group(self):
        t = "org.atgrp.declaration"
        return self._rpc(
            "repo.putRecord",
            dict(repo=self.did, collection=t, rkey="self", record={"$type": t}),
            True,
        )

    def create_public_board(self):
        policy = {
            "$type": "org.atgrp.policy",
            "publicRead": True,
            "grants": [
                dict(role=r, read=True, write=True) for r in ("admin", "member")
            ],
        }
        return self._rpc(
            "space.createSpace",
            dict(spaceType=NS + "board", skey="self", policy=policy),
            True,
        )["space"]

    def publish_to_board(self, group, kind, **fields):
        if kind == "dating":
            raise ValueError("Dating records are private")
        space = f"at:space/{_did(group)}/{NS}board/self"
        return self._rpc(
            "space.createRecord",
            dict(
                repo=self.did,
                space=space,
                record=activity(kind, **fields),
                collection=TYPES[kind],
            ),
            True,
        )

    def publish_space(self, name, category):
        if category not in TYPES:
            raise ValueError("Unknown category")
        return self._create(
            _record(NS + "community", name=_label(name), category=category)
        )

    def join(self, community):
        if not re.fullmatch(
            r"at://did:[\w.:%-]+/de\.pheise\.vibemarket\.community/[\w~.:-]+", community
        ):
            raise ValueError("Expected a community AT URI")
        return self._create(_record(NS + "membership", community=community))

    def leave(self, key):
        return self._delete(NS + "membership", key)

    def spaces(self, cursor=None):
        return self._list(NS + "community", cursor)

    def memberships(self, cursor=None):
        return self._list(NS + "membership", cursor)

    def add_friend(self, subject):
        return self._create(_record(NS + "friend", subject=_did(subject)), True)

    def friends(self, cursor=None):
        return self._list(NS + "friend", cursor, True)

    def remove_friend(self, key):
        return self._delete(NS + "friend", key, True)

    def follow(self, subject):
        return self._create(_record(FOLLOW, subject=_did(subject)))

    def follows(self, cursor=None):
        return self._list(FOLLOW, cursor)

    def unfollow(self, key):
        return self._delete(FOLLOW, key)

    def save(self, kind, **fields):
        return self._create(activity(kind, **fields), True)

    def publish(self, kind, **fields):
        if kind == "dating":
            raise ValueError("Dating records are private")
        return self._create(activity(kind, **fields))

    def activities(self, kind, cursor=None):
        return self._list(TYPES[kind], cursor, True)

    def published(self, kind, cursor=None):
        return self._list(TYPES[kind], cursor)

    @staticmethod
    def search_people(query, cursor=None, index="https://public.api.bsky.app"):
        params = {"q": _label(query), "limit": 25}
        if cursor:
            params["cursor"] = cursor
        result = _http(index)("/xrpc/app.bsky.actor.searchActors?" + urlencode(params))
        for actor in result["actors"]:
            _did(actor["did"])
        return result

    @staticmethod
    def resolve_handle(handle, index="https://public.api.bsky.app"):
        handle = _label(handle).removeprefix("@").lower()
        if not re.fullmatch(r"([a-z0-9-]+\.)+[a-z][a-z0-9-]*", handle):
            raise ValueError("Expected a handle")
        return _did(
            _http(index)("/xrpc/com.atproto.identity.resolveHandle?handle=" + handle)[
                "did"
            ]
        )

    @staticmethod
    def _scan(read, match=None):
        cursor, count, seen = None, 0, set()
        for _ in range(100):
            page = read(cursor)
            rows = page["records"]
            if not isinstance(rows, list):
                raise ValueError("Invalid page")
            if match:
                for row in rows:
                    if match(row["value"]):
                        return row
            count += len(rows)
            cursor = page.get("cursor")
            if not cursor:
                return None if match else {"status": "ok", "count": count}
            if cursor in seen:
                break
            seen.add(cursor)
        if match:
            raise ValueError("Incomplete lookup")
        return {"status": "partial", "count": count}

    def find_friend(self, subject):
        _did(subject)
        return self._scan(self.friends, lambda row: row["subject"] == subject)

    def find_membership(self, uri):
        return self._scan(self.memberships, lambda row: row["community"] == uri)

    def add_friend_once(self, subject):
        if subject == self.did:
            raise ValueError("Cannot add yourself")
        return None if self.find_friend(subject) else self.add_friend(subject)

    def join_once(self, uri):
        return None if self.find_membership(uri) else self.join(uri)

    def open_library(self, kind: str) -> PersonalLibrary:
        """Deprecated. Use dedicated Vaults and request memberships separately."""
        warnings.warn("open_library reads the mixed library. Use Vault.", DeprecationWarning, stacklevel=2)
        if kind not in TYPES:
            raise ValueError("Unknown category")
        return PersonalLibrary(
            self.did,
            _library_page(self.memberships, "community"),
            _library_page(self.friends, "subject"),
            _library_page(lambda cursor: self.activities(kind, cursor)),
        )

    def portability(self, kind):
        def check(read):
            try:
                return self._scan(read)
            except Exception as exc:
                denied = isinstance(exc, VibeError) and exc.status in (401, 403)
                return {"count": 0, "status": "denied" if denied else "unavailable"}

        return {
            "did": self.did,
            "friends": check(self.friends),
            "memberships": check(self.memberships),
            "activities": check(lambda cursor: self.activities(kind, cursor)),
        }


@dataclass(frozen=True)
class Review:
    operator: str
    purpose: str
    did: str
    destination: str
    collection: str
    action: str
    preview: str


def vault_scope(kind, access="read"):
    collection = NS + "friend" if kind == "friend" else TYPES[kind]
    if access == "publish" and kind not in ("friend", "dating"):
        return f"atproto repo:{collection}?action=create"
    if access not in ("read", "edit"):
        raise ValueError("Invalid access")
    return (
        f"atproto space:{NS}vault.{kind}?skey=self"
        f"&collection={collection}&action=read_self"
        + ("&action=create&action=delete&manage=create" if access == "edit" else "")
    )


class Vault:
    """One category and one OAuth session. Review must explicitly return True."""

    def __init__(self, did, send, *, kind, access, operator, purpose, granted_scope, review):
        if not operator.strip() or not purpose.strip() or not callable(review):
            raise ValueError("Missing review context")
        expected = vault_scope(kind, access)
        resolved = expected.replace("?skey=", f"?authority={_did(did)}&skey=")
        if all(sorted(granted_scope.split(" ")) != sorted(s.split(" ")) for s in (expected, resolved)):
            raise ValueError("Scope mismatch")
        self._client = Client(did, send)
        self._kind, self._access = kind, access
        self._operator, self._purpose, self._review = operator, purpose, review
        self._collection = NS + "friend" if kind == "friend" else TYPES[kind]
        self._closed = False

    @property
    def space(self):
        return f"at:space/{self._client.did}/{NS}vault.{self._kind}/self"

    def close(self):
        self._closed = True

    def _check(self):
        if self._closed:
            raise VibeError(403, "Closed")

    def _approve(self, action, data):
        self._check()
        public = action == "publish"
        if public != (self._access == "publish") or (self._access == "read" and action != "read"):
            raise VibeError(403, "AccessDenied")
        preview = json.dumps(data, ensure_ascii=False) if isinstance(data, dict) else data
        request = Review(self._operator, self._purpose, self._client.did,
                         "public" if public else self.space, self._collection, action, preview)
        if self._review(request) is not True:
            raise VibeError(403, "Declined")

    def _call(self, method, data, write=False):
        self._check()
        result = self._client._rpc(method, data, write)
        self._check()
        return result

    def _target(self):
        return dict(repo=self._client.did, collection=self._collection)

    def _verify(self):
        info = self._call("space.getSpace", dict(space=self.space))
        if info["space"] != self.space or info["policy"]["$type"] != POLICY:
            raise VibeError(403, "UnexpectedSpace")

    def create(self):
        body = dict(spaceType=NS + "vault." + self._kind, skey="self", policy={"$type": POLICY})
        self._approve("createSpace", body)
        if self._call("space.createSpace", body, True)["space"] != self.space:
            raise VibeError(403, "UnexpectedSpace")
        return self.space

    def list(self, cursor=None):
        self._approve("read", "All own records in this Space")
        self._verify()
        params = dict(self._target(), space=self.space)
        if cursor is not None:
            params["cursor"] = cursor
        return self._call("space.listRecords", params)

    def _write(self, record, public):
        body = dict(self._target(), record=record)
        if not public:
            body["space"] = self.space
        self._approve("publish" if public else "save", body)
        if not public:
            self._verify()
        return self._call("repo.createRecord" if public else "space.createRecord", body, True)

    def save(self, **fields):
        return self._write(activity(self._kind, **fields), False)

    def publish(self, **fields):
        return self._write(activity(self._kind, **fields), True)

    def save_contact(self, subject):
        if self._kind != "friend":
            raise ValueError("Expected a friend vault")
        return self._write(_record(self._collection, subject=_did(subject)), False)

    def remove(self, rkey):
        if not re.fullmatch(r"[a-zA-Z0-9._~:-]{1,512}", rkey) or rkey in (".", ".."):
            raise ValueError("Invalid key")
        body = dict(self._target(), space=self.space, rkey=rkey)
        self._approve("remove", body)
        self._verify()
        return self._call("space.deleteRecord", body, True)


PRIVACY_CENTER = "https://vibemarket.pheise.de/account#connections"


def _ticket(value):
    if not isinstance(value, str) or not re.fullmatch(r"[A-Za-z0-9_-]{43}", value):
        raise ValueError("Invalid transfer ID")
    return value


class FeatureClient:
    """Bind to an identity-only Vibe ID session. Close on sign-out."""

    def __init__(self, did, granted_scope, send):
        if granted_scope != "atproto":
            raise ValueError("Identity-only grant required")
        self._did = _did(did)
        self._send = send
        self._closed = False

    def close(self):
        self._closed = True

    def _call(self, action, **args):
        if self._closed:
            raise VibeError(403, "Closed")
        data = self._send("/vibe/features", dict(v=1, action=action, **args))
        if self._closed or data.get("did") != self._did or data.get("v") != 1:
            raise VibeError(403, "InvalidResponse")
        return data

    def request(self, feature, version=1):
        if not re.fullmatch(r"[a-z][a-z0-9.-]{0,62}", feature) or type(version) is not int or version < 1:
            raise ValueError("Invalid feature")
        data = self._call("request", feature=feature, version=version)
        if data.get("status") != "pending" or type(data.get("expiresAt")) is not int:
            raise VibeError(502, "InvalidResponse")
        return dict(status="pending", id=_ticket(data["id"]), expiresAt=data["expiresAt"])

    def redeem(self, transfer_id):
        data = self._call("redeem", id=_ticket(transfer_id))
        if data["status"] in ("pending", "declined"):
            return dict(status=data["status"])
        if (data["status"] != "completed" or data.get("id") != transfer_id
                or not isinstance(data.get("items"), list) or not data["items"]):
            raise VibeError(502, "InvalidResponse")
        return dict(status="completed", id=transfer_id, items=data["items"])

    def deletions(self):
        return [_ticket(item) for item in self._call("deletions")["ids"]]

    def confirm_deletion(self, transfer_id):
        if self._call("confirmDeletion", id=_ticket(transfer_id))["status"] != "confirmed":
            raise VibeError(502, "InvalidResponse")
