const ns = "de.pheise.vibemarket.";
const personal = ns + "personal";
const policy = "com.atproto.personalspace.policy";
const activityCollections = {
  running: "space.for-my.activity",
  meetup: ns + "meetup",
  dating: ns + "dating",
  music: ns + "music",
  gaming: ns + "gaming",
  learning: ns + "learning",
  secondhand: ns + "secondhand",
  photography: ns + "photography",
  football: ns + "football",
} as const satisfies Record<Category, string>;
export const collections = {
  ...activityCollections,
  community: ns + "community",
  membership: ns + "membership",
  friend: ns + "friend",
  follow: "app.bsky.graph.follow",
} as const;
export type Activity =
  | { kind: "running"; meters: number; seconds: number; day: string }
  | { kind: "dating"; introduction: string; interest: string }
  | { kind: "meetup"; title: string; startsAt: string }
  | { kind: "music"; artist: string; track: string }
  | { kind: "gaming"; game: string; mode: string }
  | { kind: "learning"; topic: string; minutes: number }
  | { kind: "secondhand"; item: string; condition: string; euroCents: number }
  | { kind: "photography"; theme: string; prompt: string }
  | { kind: "football"; team: string; competition: string };
export type Category = Activity["kind"];
export type PublicActivity = Exclude<Activity, { kind: "dating" }>;
export type Receipt = { uri: string; cid: string };
export type Row = {
  uri?: string;
  rkey?: string;
  cid: string;
  value: Record<string, unknown>;
};
export type Page = { records: Row[]; cursor?: string };
export type Transport = (
  path: `/${string}`,
  init: RequestInit,
) => Promise<Response>;
export class VibeError extends Error {
  constructor(
    readonly status: number,
    readonly code: string,
  ) {
    super(`VibeMarket: ${code} (${status})`);
  }
}
function label(s: string) {
  if (
    typeof s !== "string" ||
    !s.trim() ||
    new TextEncoder().encode(s).length > 300
  )
    throw new TypeError("Expected 1–300 UTF-8 bytes");
  return s.trim();
}
function positive(n: number) {
  if (!Number.isSafeInteger(n) || n < 1)
    throw new RangeError("Expected a positive integer");
  return n;
}
function did(s: string) {
  if (typeof s !== "string" || !/^did:[a-z0-9]+:[A-Za-z0-9._:%-]+$/.test(s))
    throw new TypeError("Invalid DID");
  return s;
}
function stamp() {
  return new Date().toISOString();
}
export function encodeActivity(a: Activity) {
  const meta = { $type: collections[a.kind], createdAt: stamp() };
  switch (a.kind) {
    case "running": {
      const startedAt = a.day + "T12:00:00.000Z";
      if (
        !/^\d{4}-\d{2}-\d{2}$/.test(a.day) ||
        new Date(startedAt).toISOString() !== startedAt
      )
        throw new RangeError("Expected YYYY-MM-DD");
      return {
        ...meta,
        sport: "run",
        startedAt,
        startedAtPrecision: "day",
        distance: String(positive(a.meters)),
        movingTime: positive(a.seconds),
      };
    }
    case "secondhand":
      if (
        !Number.isInteger(a.euroCents) ||
        a.euroCents < 0 ||
        a.euroCents > 2147483647
      )
        throw new RangeError(
          "Expected a non-negative 32-bit price in euro cents",
        );
      return {
        ...meta,
        item: label(a.item),
        condition: label(a.condition),
        euroCents: a.euroCents,
      };
    case "photography":
      return { ...meta, theme: label(a.theme), prompt: label(a.prompt) };
    case "football":
      return {
        ...meta,
        team: label(a.team),
        competition: label(a.competition),
      };
    case "music":
      return { ...meta, artist: label(a.artist), track: label(a.track) };
    case "dating":
      return {
        ...meta,
        introduction: label(a.introduction),
        interest: label(a.interest),
      };
    case "learning":
      return { ...meta, topic: label(a.topic), minutes: positive(a.minutes) };
    case "gaming":
      return { ...meta, game: label(a.game), mode: label(a.mode) };
    case "meetup":
      return {
        ...meta,
        title: label(a.title),
        startsAt: new Date(a.startsAt).toISOString(),
      };
    default:
      throw new TypeError("Unknown activity");
  }
}
async function decode<T>(response: Response): Promise<T> {
  const body = await response.json().catch(() => null);
  if (!response.ok || !body)
    throw new VibeError(response.status, body?.error ?? "InvalidResponse");
  return body;
}
/** Bind a signed OAuth fetch handler or a test transport to one account. */
export class VibeMarket {
  searchPeople = searchPeople;
  resolveHandle = resolveHandle;
  async findFriend(subject: string) {
    did(subject);
    return (
      await scan(
        (c) => this.friends(c),
        (r) => r.value.subject === subject,
      )
    ).found;
  }
  async findMembership(uri: string) {
    return (
      await scan(
        (c) => this.memberships(c),
        (r) => r.value.community === uri,
      )
    ).found;
  }
  async addFriendOnce(subject: string) {
    if (subject === this.did) throw TypeError("Cannot add yourself");
    return (await this.findFriend(subject)) ? null : this.addFriend(subject);
  }
  async joinOnce(uri: string) {
    return (await this.findMembership(uri)) ? null : this.join(uri);
  }
  /** @deprecated Mixed-library access. Use separate Vaults and request memberships independently. */
  async openLibrary(category: Category): Promise<PersonalLibrary> {
    return {
      did: this.did,
      memberships: await libraryPage((c) => this.memberships(c), "community"),
      friends: await libraryPage((c) => this.friends(c), "subject"),
      activities: await libraryPage((c) => this.activities(category, c)),
    };
  }
  async portability(category: Category) {
    return {
      did: this.did,
      friends: await check((c) => this.friends(c)),
      memberships: await check((c) => this.memberships(c)),
      activities: await check((c) => this.activities(category, c)),
    };
  }
  readonly did: string;
  readonly #send: Transport;
  constructor(account: string, send: Transport) {
    this.did = did(account);
    this.#send = send;
  }
  /** For personal scripts on a trusted HTTPS PDS. App passwords cannot access Spaces. */
  static async login(pds: string, identifier: string, appPassword: string) {
    const url = new URL(pds);
    if (
      url.protocol !== "https:" ||
      url.username ||
      url.password ||
      url.href !== url.origin + "/"
    )
      throw new TypeError("Expected HTTPS PDS origin");
    const session = await decode<{ did: string; accessJwt: string }>(
      await fetch(url.origin + "/xrpc/com.atproto.server.createSession", {
        method: "POST",
        headers: { "content-type": "application/json" },
        body: JSON.stringify({ identifier, password: appPassword }),
        redirect: "error",
      }),
    );
    return new VibeMarket(session.did, (path, init) =>
      fetch(url.origin + path, {
        ...init,
        redirect: "error",
        headers: {
          ...init.headers,
          authorization: "Bearer " + session.accessJwt,
        },
      }),
    );
  }
  async #rpc<T>(
    method: string,
    params: Record<string, unknown>,
    write = false,
  ) {
    const path = `/xrpc/com.atproto.${method}` as const;
    return decode<T>(
      await this.#send(
        write
          ? path
          : `${path}?${new URLSearchParams(params as Record<string, string>)}`,
        write
          ? {
              method: "POST",
              headers: { "content-type": "application/json" },
              body: JSON.stringify(params),
            }
          : { method: "GET" },
      ),
    );
  }
  /** Run as the new GROUP DID, after consent to public discovery. */
  declareGroup() {
    const collection = "org.atgrp.declaration";
    return this.#rpc<Receipt>(
      "repo.putRecord",
      {
        repo: this.did,
        collection,
        rkey: "self",
        record: { $type: collection },
      },
      true,
    );
  }
  createPublicBoard() {
    return this.#rpc<{ space: string }>(
      "space.createSpace",
      {
        spaceType: ns + "board",
        skey: "self",
        policy: {
          $type: "org.atgrp.policy",
          publicRead: true,
          grants: ["admin", "member"].map((role) => ({
            role,
            read: true,
            write: true,
          })),
        },
      },
      true,
    );
  }
  /** Act as a member. Discover host from the group's DID document before calling. */
  async requestJoin(group: string, host: string) {
    const service = await describe(host);
    const result = await decode<{ status: string }>(
      await this.#send("/xrpc/org.atgrp.requestJoin", {
        method: "POST",
        headers: {
          "content-type": "application/json",
          "atproto-proxy": did(service.did) + "#atgrp",
        },
        body: JSON.stringify({ group: did(group) }),
      }),
    );
    if (result.status === "admitted") await this.confirmJoin(group);
    return result;
  }
  confirmJoin(group: string) {
    const collection = "org.atgrp.confirmation";
    return this.#rpc<Receipt>(
      "space.putRecord",
      {
        repo: this.did,
        space: "at:space/" + did(group) + "/org.atgrp.members/self",
        collection,
        rkey: "self",
        record: { $type: collection, createdAt: stamp() },
      },
      true,
    );
  }
  publishToBoard(group: string, a: PublicActivity) {
    if ((a as Activity).kind === "dating")
      throw new Error("Dating records are private");
    const record = encodeActivity(a);
    return this.#rpc<Receipt>(
      "space.createRecord",
      {
        repo: this.did,
        space: "at:space/" + did(group) + "/" + ns + "board/self",
        collection: record.$type,
        record,
      },
      true,
    );
  }
  get privateSpace() {
    return `at:space/${this.did}/${personal}/self`;
  }
  async createPrivateSpace() {
    const result = await this.#rpc<{ space: string }>(
      "space.createSpace",
      { spaceType: personal, skey: "self", policy: { $type: policy } },
      true,
    );
    if (result.space !== this.privateSpace) throw new Error("Unexpected space");
    return result.space;
  }
  async #target(isPrivate: boolean) {
    if (!isPrivate) return { repo: this.did };
    const space = this.privateSpace;
    const info = await this.#rpc<{ space: string; policy: { $type: string } }>(
      "space.getSpace",
      { space },
    );
    if (info.space !== space || info.policy.$type !== policy)
      throw new Error("Expected a personal space");
    return { space, repo: this.did };
  }
  async #create(record: { $type: string }, isPrivate = false) {
    return this.#rpc<Receipt>(
      isPrivate ? "space.createRecord" : "repo.createRecord",
      { ...(await this.#target(isPrivate)), collection: record.$type, record },
      true,
    );
  }
  async #list(collection: string, isPrivate: boolean, cursor?: string) {
    return this.#rpc<Page>(
      isPrivate ? "space.listRecords" : "repo.listRecords",
      {
        ...(await this.#target(isPrivate)),
        collection,
        ...(cursor ? { cursor } : {}),
      },
    );
  }
  async #delete(collection: string, rkey: string, isPrivate: boolean) {
    if (
      !/^[a-zA-Z0-9._~:-]{1,512}$/.test(rkey) ||
      rkey === "." ||
      rkey === ".."
    )
      throw new TypeError("Invalid record key");
    await this.#rpc(
      isPrivate ? "space.deleteRecord" : "repo.deleteRecord",
      { ...(await this.#target(isPrivate)), collection, rkey },
      true,
    );
  }
  publishSpace(name: string, category: Category) {
    if (
      typeof category !== "string" ||
      !Object.hasOwn(activityCollections, category)
    )
      throw new TypeError("Invalid category");
    const r = {
      $type: collections.community,
      name: label(name),
      category,
      createdAt: stamp(),
    };
    return this.#create(r);
  }
  join(community: string) {
    if (
      !/^at:\/\/did:[\w.:%-]+\/de\.pheise\.vibemarket\.community\/[\w~.:-]+$/.test(
        community,
      )
    )
      throw new TypeError("Expected a community AT URI");
    const r = { $type: collections.membership, community, createdAt: stamp() };
    return this.#create(r);
  }
  leave(rkey: string) {
    return this.#delete(collections.membership, rkey, false);
  }
  memberships(cursor?: string) {
    return this.#list(collections.membership, false, cursor);
  }
  spaces(cursor?: string) {
    return this.#list(collections.community, false, cursor);
  }
  follow(subject: string) {
    const r = {
      $type: collections.follow,
      subject: did(subject),
      createdAt: stamp(),
    };
    return this.#create(r);
  }
  follows(cursor?: string) {
    return this.#list(collections.follow, false, cursor);
  }
  unfollow(rkey: string) {
    return this.#delete(collections.follow, rkey, false);
  }
  addFriend(subject: string) {
    const r = {
      $type: collections.friend,
      subject: did(subject),
      createdAt: stamp(),
    };
    return this.#create(r, true);
  }
  friends(cursor?: string) {
    return this.#list(collections.friend, true, cursor);
  }
  removeFriend(rkey: string) {
    return this.#delete(collections.friend, rkey, true);
  }
  save(a: Activity) {
    return this.#create(encodeActivity(a), true);
  }
  publish(a: PublicActivity) {
    if ((a as Activity).kind === "dating")
      throw new Error("Dating records are private");
    return this.#create(encodeActivity(a));
  }
  activities(kind: Category, cursor?: string) {
    return this.#list(collections[kind], true, cursor);
  }
  published(kind: PublicActivity["kind"], cursor?: string) {
    return this.#list(collections[kind], false, cursor);
  }
}

export const providers = {
  eurosky: "https://eurosky.social",
  vibe: "https://id.vibemarket.pheise.de",
  bluesky: "https://bsky.social",
} as const;
export const groupHosts = {
  grain: "https://groups.grain.social",
  atmosynth: "https://groups.atmosynth.at",
} as const;
/** @deprecated Grants access to the entire mixed library. Use vaultScope for one feature. */
export const privateScope =
  "space:" +
  personal +
  "?manage=create" +
  [collections.friend, ...Object.values(activityCollections)]
    .map((collection) => "&collection=" + collection)
    .join("");
export const groupScope =
  "atproto repo:org.atgrp.declaration space:de.pheise.vibemarket.board?manage=create&action=read";
export const participationScope =
  "rpc:org.atgrp.requestJoin?aud=* space:org.atgrp.members?authority=*&collection=org.atgrp.confirmation&action=create&action=update";

export function origin(host: string) {
  const url = new URL(host);
  if (url.protocol !== "https:" || url.href !== url.origin + "/")
    throw new TypeError("Use an HTTPS provider origin");
  return url.origin;
}
export async function describe(host: string) {
  return decode<{
    did: string;
    inviteCodeRequired: boolean;
    availableUserDomains: string[];
  }>(
    await fetch(origin(host) + "/xrpc/com.atproto.server.describeServer", {
      redirect: "error",
    }),
  );
}

export type Actor = {
  did: string;
  handle: string;
  displayName?: string;
  avatar?: string;
  description?: string;
};
export type SearchPage = { actors: Actor[]; cursor?: string };
export type Recovery = {
  status: "ok" | "denied" | "unavailable" | "partial";
  count: number;
};
type Reader = (cursor?: string) => Promise<Page>;
export type LibraryPage = {
  status: Recovery["status"] | "missingSpace";
  records: Row[];
  next?: () => Promise<LibraryPage>;
};
export type PersonalLibrary = {
  did: string;
  memberships: LibraryPage;
  friends: LibraryPage;
  activities: LibraryPage;
};
async function libraryPage(
  read: Reader,
  field?: "subject" | "community",
  cursor?: string,
  cursors = new Set<string>(),
  identities = new Set<string>(),
): Promise<LibraryPage> {
  let page: Page;
  try {
    page = await read(cursor);
    if (!Array.isArray(page?.records)) throw Error("Invalid page");
  } catch (e) {
    if (e instanceof Error && e.name === "AbortError") throw e;
    if (e instanceof VibeError) {
      if ([401, 403].includes(e.status))
        return { status: "denied", records: [] };
      if (field !== "community" && e.code === "SpaceNotFound")
        return { status: "missingSpace", records: [] };
    }
    return { status: "unavailable", records: [] };
  }
  const records: Row[] = [];
  const seen = new Set(identities);
  const next = page.cursor;
  let partial = next != null && (typeof next !== "string" || cursors.has(next));
  for (const row of page.records) {
    const value = row?.value;
    const id = field
      ? value?.[field]
      : row?.rkey ||
        (typeof row?.uri === "string" && row.uri.split("/").at(-1));
    if (
      !value ||
      typeof value !== "object" ||
      Array.isArray(value) ||
      typeof id !== "string" ||
      !id.trim()
    ) {
      partial = true;
      continue;
    }
    if (!seen.has(id)) records.push(row);
    seen.add(id);
  }
  if (partial) return { status: "partial", records };
  if (!next) return { status: "ok", records };
  return {
    status: "ok",
    records,
    next: () =>
      libraryPage(read, field, next, new Set(cursors).add(next), seen),
  };
}
async function scan(read: Reader, match?: (record: Row) => boolean) {
  const seen = new Set<string>();
  let count = 0,
    cursor: string | undefined;
  for (let i = 0; i < 100; i++) {
    const page = await read(cursor);
    if (!Array.isArray(page.records)) throw Error("Invalid page");
    const found = match && page.records.find(match);
    count += page.records.length;
    if (found || !page.cursor) return { count, found, partial: false };
    if (seen.has(page.cursor)) break;
    seen.add(page.cursor);
    cursor = page.cursor;
  }
  if (match) throw Error("Incomplete lookup");
  return { count, found: undefined, partial: true };
}
async function check(read: Reader): Promise<Recovery> {
  try {
    const { count, partial } = await scan(read);
    return { count, status: partial ? "partial" : "ok" };
  } catch (e) {
    return {
      count: 0,
      status:
        e instanceof VibeError && [401, 403].includes(e.status)
          ? "denied"
          : "unavailable",
    };
  }
}
export const publicIndex = "https://public.api.bsky.app";
async function directory<T>(
  index: string,
  method: string,
  params: Record<string, string>,
) {
  return decode<T>(
    await fetch(
      origin(index) + "/xrpc/" + method + "?" + new URLSearchParams(params),
      { redirect: "error", credentials: "omit", referrerPolicy: "no-referrer" },
    ),
  );
}
export async function searchPeople(
  query: string,
  cursor?: string,
  index = publicIndex,
) {
  const result = await directory<SearchPage>(
    index,
    "app.bsky.actor.searchActors",
    { q: label(query), limit: "25", ...(cursor ? { cursor } : {}) },
  );
  for (const actor of result.actors) did(actor.did);
  return result;
}
export async function resolveHandle(handle: string, index = publicIndex) {
  const clean = label(handle).replace(/^@/, "").toLowerCase();
  if (!/^([a-z0-9-]+\.)+[a-z][a-z0-9-]*$/.test(clean))
    throw TypeError("Expected a handle");
  return did(
    (
      await directory<{ did: string }>(
        index,
        "com.atproto.identity.resolveHandle",
        { handle: clean },
      )
    ).did,
  );
}

export * from "./vault.js";

export * from "./features.js";
