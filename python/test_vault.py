import unittest
from vibemarket import Vault, vault_scope, VibeError, POLICY


class VaultTests(unittest.TestCase):
    def test_isolation(self):
        requests = []
        def send(path, body):
            requests.append(path)
            return body or {"space": vault.space, "policy": {"$type": POLICY}}

        grant = vault_scope("running", "edit")
        def make(allow, scope=grant):
            return Vault("did:plc:a", send, kind="running", access="edit", operator="Test",
                         purpose="Training log", granted_scope=scope, review=lambda r: allow)
        with self.assertRaises(ValueError):
            make(True, grant + " repo:unexpected")
        with self.assertRaises(ValueError):
            vault_scope("dating", "publish")
        with self.assertRaises(VibeError):
            make(False).list()
        with self.assertRaises(ValueError):
            make(True, grant.replace("?skey=", "?authority=did:plc:b&skey="))
        vault = make(True, grant.replace("?skey=", "?authority=did:plc:a&skey="))
        with self.assertRaises(VibeError):
            vault.publish(meters=5000, seconds=1500, day="2026-06-30")
        self.assertEqual(requests, [])
        self.assertEqual(vault.save(meters=5000, seconds=1500, day="2026-06-30")["space"], vault.space)
        vault.close()
        with self.assertRaises(VibeError):
            vault.list()
        self.assertEqual(len(requests), 2)

    def test_features(self):
        from vibemarket import FeatureClient
        transfer_id = "a" * 43
        def send(path, body):
            self.assertEqual(path, "/vibe/features")
            self.assertEqual(body["v"], 1)
            return dict(v=1, did="did:plc:a", id=transfer_id, expiresAt=123,
                        status="pending" if body["action"] == "request" else "completed",
                        items=[dict(distance="5000")])
        with self.assertRaises(ValueError):
            FeatureClient("did:plc:a", "atproto space:*", send)
        client = FeatureClient("did:plc:a", "atproto", send)
        request = client.request("runs.import")
        self.assertNotIn("items", request)
        self.assertEqual(client.redeem(request["id"])["items"], [dict(distance="5000")])
        client.close()
        with self.assertRaises(VibeError):
            client.deletions()
