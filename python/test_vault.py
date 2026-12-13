import unittest
from vibemarket import Vault, vault_scope, VibeError, POLICY


class VaultTests(unittest.TestCase):
    def test_isolation(self):
        requests = []
        def send(path, body):
            requests.append(path)
            return body or {"space": vault.space, "policy": {"$type": POLICY}}

        grant = vault_scope("music", "edit")
        def make(allow, scope=grant):
            return Vault("did:plc:a", send, kind="music", access="edit", operator="Test",
                         purpose="Bookmarks", granted_scope=scope, review=lambda r: allow)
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
            vault.publish(artist="A", track="B")
        self.assertEqual(requests, [])
        self.assertEqual(vault.save(artist="A", track="B")["space"], vault.space)
        vault.close()
        with self.assertRaises(VibeError):
            vault.list()
        self.assertEqual(len(requests), 2)
