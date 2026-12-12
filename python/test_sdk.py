import unittest
from vibemarket import Client, activity, POLICY


class TestSDK(unittest.TestCase):
    def test_create_account(self):
        from vibemarket import create_account, VIBE

        def authorize(*args):
            return args

        self.assertEqual(create_account(VIBE, authorize),
                         ("https://id.vibemarket.pheise.de", "atproto", "create"))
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
            sdk.publish("dating", introduction="hi", interest="Music")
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
