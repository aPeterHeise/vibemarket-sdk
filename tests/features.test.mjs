import test from "node:test";
import assert from "node:assert/strict";
import { FeatureClient } from "../dist/index.js";

test("managed actions use one signed identity and reject cross-account or late results", async () => {
  const did = "did:plc:a",
    id = "a".repeat(43);
  const responses = [
    { status: "pending", id, expiresAt: 123 },
    { status: "pending", items: [{ hidden: true }] },
    { status: "completed", id, items: [{ distance: "5000" }] },
    { ids: [id] },
    { status: "confirmed" },
    { did: "did:plc:b" },
  ];
  const actions = [];
  const send = async (path, init) => {
    assert.equal(path, "/vibe/features");
    assert.equal(init.redirect, "error");
    const { v, action } = JSON.parse(init.body);
    assert.equal(v, 1);
    actions.push(action);
    return Response.json({ v, did, ...responses.shift() });
  };
  assert.throws(() => new FeatureClient(did, "atproto space:*", send));
  const client = new FeatureClient(did, "atproto", send);
  assert.equal((await client.request("runs.import")).id, id);
  assert.deepEqual(await client.redeem(id), { status: "pending" });
  assert.equal((await client.redeem(id)).items[0].distance, "5000");
  assert.deepEqual(await client.deletions(), [id]);
  await client.confirmDeletion(id);
  await assert.rejects(client.deletions(), /InvalidResponse/);
  assert.deepEqual(actions, [
    "request",
    "redeem",
    "redeem",
    "deletions",
    "confirmDeletion",
    "deletions",
  ]);
  const late = client.request("runs.import");
  client.close();
  await assert.rejects(late, /Closed/);
  await assert.rejects(client.deletions(), /Closed/);
});
