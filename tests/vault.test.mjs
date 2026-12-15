import test from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { Vault, vaultScope, collections } from "../dist/index.js";

const did = "did:plc:a";
const run = { kind: "running", meters: 5000, seconds: 1500, day: "2026-06-30" };
const config = {
  did,
  operator: "Example",
  purpose: "My runs",
  kind: "running",
  access: "edit",
  grantedScope: vaultScope("running", "edit"),
  review: async () => true,
  send: async () => assert.fail("Unexpected request"),
};
const reply = (data) => Response.json(data);
test("every supported kind has a distinct Space and a matching lexicon", () => {
  const scopes = new Set();
  for (const kind of Object.keys(collections).filter(
    (k) => !["community", "membership", "follow"].includes(k),
  )) {
    const lex = JSON.parse(readFileSync("lexicons/vault." + kind + ".json"));
    const scope = vaultScope(kind);
    assert.deepEqual(lex.defs.main.collections, [collections[kind]]);
    assert.equal(
      scope,
      "atproto space:" +
        lex.id +
        "?skey=self&collection=" +
        collections[kind] +
        "&action=read_self",
    );
    scopes.add(lex.id);
  }
  assert.equal(scopes.size, 10);
});
test("review is required, grants must match, private-only records stay private", async () => {
  for (const grantedScope of [
    "atproto",
    config.grantedScope + " repo:other",
    vaultScope("gaming", "edit"),
  ])
    assert.throws(
      () => new Vault({ ...config, grantedScope }),
      /ScopeMismatch/,
    );
  assert.throws(() => new Vault({ ...config, review: null }));
  for (const kind of ["friend", "dating"])
    assert.throws(() => vaultScope(kind, "publish"));
  for (const answer of [false, null, 1]) {
    const v = new Vault({ ...config, review: async () => answer });
    for (const action of [v.create(), v.list(), v.remove("key"), v.save(run)])
      await assert.rejects(action, /Declined/);
  }
  const v = new Vault(config);
  await assert.rejects(v.publish(run), /AccessDenied/);
  assert.throws(() => v.save({ kind: "dating" }));
});
test("an isolated contact list checks policy on every page and never falls back", async () => {
  let visits = 0;
  const v = new Vault({
    ...config,
    kind: "friend",
    grantedScope: vaultScope("friend", "edit"),
    send: async (path, init) => {
      visits++;
      assert.ok(path.startsWith("/xrpc/com.atproto.space."));
      if (path.includes("getSpace"))
        return reply({
          space: v.space,
          policy: {
            $type: visits > 4 ? "public" : "com.atproto.personalspace.policy",
          },
        });
      if (init.body) return reply({ uri: "at://ok", cid: "ok" });
      assert.equal(
        new URL("https://example.org" + path).searchParams.get("cursor"),
        "a+b",
      );
      return reply({ records: [] });
    },
  });
  await v.saveContact("did:plc:b");
  await v.list("a+b");
  await assert.rejects(v.list(), /UnexpectedSpace/);
  assert.equal(visits, 5);
});
test("publish sends only the exact preview, closed sessions cannot resume", async () => {
  let preview;
  const v = new Vault({
    ...config,
    access: "publish",
    grantedScope: vaultScope("running", "publish"),
    review: async (r) => {
      assert.equal(r.destination, "public");
      preview = r.preview;
      return true;
    },
    send: async (path, init) => {
      assert.equal(path, "/xrpc/com.atproto.repo.createRecord");
      assert.equal(init.body, preview);
      assert.ok(!preview.includes("private note"));
      return reply({ uri: "at://ok", cid: "ok" });
    },
  });
  await v.publish({ ...run, notes: "private note" });
  const closed = new Vault({
    ...config,
    review: async () => {
      closed.close();
      return true;
    },
  });
  await assert.rejects(closed.save(run), /Closed/);
});

test("the verified session DID can replace self but a foreign authority cannot", () => {
  const resolved = (authority) =>
    config.grantedScope.replace("?skey=", "?authority=" + authority + "&skey=");
  assert.doesNotThrow(
    () => new Vault({ ...config, grantedScope: resolved(did) }),
  );
  for (const other of ["did:plc:b", "*", "did:plc:a&authority=*"]) {
    assert.throws(
      () => new Vault({ ...config, grantedScope: resolved(other) }),
      /ScopeMismatch/,
    );
  }
});
