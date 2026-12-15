import unittest
from vibemarket import Client, activity, POLICY


class TestSDK(unittest.TestCase):
    def test_marketplace_records(self):
        from vibemarket import PRIVATE_SCOPE

        for kind, fields in [
            ("photography", dict(theme="Night", prompt="Find neon")),
            ("football", dict(team="Ruhr FC", competition="Cup")),
            ("secondhand", dict(item="Jacket", condition="Used", euro_cents=0)),
        ]:
            row = activity(kind, **fields)
            self.assertEqual(row["$type"], "de.pheise.vibemarket." + kind)
            self.assertIn("collection=" + row["$type"], PRIVATE_SCOPE)
            if kind == "secondhand":
                fields["euroCents"] = fields.pop("euro_cents")
            for key, value in fields.items():
                self.assertEqual(row[key], value)
        for price in (-1, 2**31, 0.1, True):
            with self.assertRaises(ValueError):
                activity("secondhand", item="Jacket", condition="Used", euro_cents=price)

    def test_create_account(self):
        from vibemarket import create_account, VIBE

        def authorize(*args):
            return args

        self.assertEqual(
            create_account(VIBE, authorize),
            ("https://id.vibemarket.pheise.de", "atproto", "create"),
        )
        with self.assertRaises(ValueError):
            create_account("https://user@unsafe.example", authorize)

    def test_privacy(self):
        calls = []

        def send(path, body):
            calls.append(path)
            if "getSpace" in path:
                return {"space": sdk.private_space, "policy": {"$type": POLICY}}
            return body

        sdk = Client("did:plc:test", send)
        row = sdk.save("running", meters=5000, seconds=1500, day="2026-06-30")
        self.assertEqual(row["record"]["distance"], "5000")
        self.assertIn("space.createRecord", calls[-1])
        with self.assertRaises(ValueError):
            sdk.publish("dating", introduction="hi", interest="Hiking")
        with self.assertRaises(ValueError):
            activity("running", meters=1, seconds=1, day="2026-06-30", gps="secret")
        self.assertEqual(len(calls), 2)
        self.assertEqual(
            sdk.publish_space("Isar", "running")["record"]["category"], "running"
        )

    def test_guard(self):
        sdk = Client(
            "did:plc:test", lambda path, body: {"space": "other", "policy": {}}
        )
        with self.assertRaises(ValueError):
            sdk.friends()
        with self.assertRaises(ValueError):
            Client.login("http://example.org", "alice", "example")


class TestRecovery(unittest.TestCase):
    def test_returning_member(self):
        from vibemarket import VibeError

        def send(path, body):
            self.assertIsNone(body)
            if "getSpace" in path:
                raise VibeError(403, "Denied")
            if "cursor=" in path:
                return {"records": [{"value": {"community": "at://club"}}]}
            return {"records": [], "cursor": "next"}

        sdk = Client("did:plc:test", send)
        self.assertIsNone(sdk.join_once("at://club"))
        report = sdk.portability("running")
        self.assertEqual(report["friends"]["status"], "denied")
        self.assertEqual(report["memberships"]["count"], 1)

    def test_directory(self):
        from unittest.mock import patch

        with patch("vibemarket._http") as http:
            http.return_value.return_value = {"actors": [{"did": "did:plc:other"}]}
            Client.search_people("A & B", "x+y")
            self.assertIn("q=A+%26+B", http.return_value.call_args.args[0])
            http.assert_called_once_with("https://public.api.bsky.app")


class TestLibrary(unittest.TestCase):
    def test_lazy(self):
        calls = []

        def send(path, body):
            self.assertIsNone(body)
            if "getSpace" in path:
                return {"space": sdk.private_space, "policy": {"$type": POLICY}}
            calls.append(path)
            more = "cursor=" in path
            if more:
                self.assertIn("cursor=a%2Bb%26", path)
            if "membership" in path:
                records = [{"value": {"community": "at://club"}}]
            elif "friend" in path:
                records = [{"value": {"subject": "did:plc:mira"}}]
            else:
                records = [{"rkey": key, "value": {"distance": "5000"}}
                           for key in ("ab" if more else "a")]
            return {"records": records, "cursor": "a+b&"}

        sdk = Client("did:plc:signed", send)
        library = sdk.open_library("running")
        self.assertEqual(library.did, sdk.did)
        self.assertEqual(len(calls), 3)
        second = library.activities.next()
        self.assertEqual(len(calls), 4)
        self.assertEqual([r["rkey"] for r in second.records], ["b"])
        self.assertEqual(second.status, "partial")
        self.assertIsNone(second.next)
        self.assertEqual(library.friends.next().records, [])
        self.assertEqual(library.memberships.next().records, [])

    def test_errors(self):
        from vibemarket import VibeError

        def send(path, body):
            self.assertIsNone(body)
            if "getSpace" in path:
                raise VibeError(status, code)
            return {"records": []}

        for status, code, expected in [
            (403, "Denied", "denied"),
            (400, "SpaceNotFound", "missingSpace"),
            (404, "UnknownMethod", "unavailable"),
        ]:
            library = Client("did:plc:test", send).open_library("football")
            self.assertEqual(library.memberships.status, "ok")
            self.assertEqual(library.friends.status, expected)
            self.assertEqual(library.activities.status, expected)
