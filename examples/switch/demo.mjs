import { PDS } from "@atproto/pds";
import { checkCollectionRead } from "./check-collection-read.mjs";
import { randomBytes } from "node:crypto";
import { mkdtempSync, rmSync } from "node:fs";
import { tmpdir } from "node:os";
import { VibeMarket } from "../../dist/index.js";
import assert from "node:assert/strict";
import { once } from "node:events";
const data = mkdtempSync(tmpdir() + "/vibemarket-");
const secret = () => randomBytes(32).toString("hex");
import { createServer } from "node:http";
const plc = createServer((req, res) => {
  res.statusCode = req.method === "POST" ? 200 : 404;
  res.end("{}");
}).listen(0, "127.0.0.1");
await once(plc, "listening");
const pds = await PDS.fromEnv({
  devMode: true,
  hostname: "localhost",
  port: 2583,
  serviceHandleDomains: [".test"],
  dataDirectory: data,
  blobstoreDiskLocation: data + "/blobs",
  jwtSecret: secret(),
  adminPassword: secret(),
  dpopSecret: secret(),
  plcRotationKeyK256PrivateKeyHex: secret(),
  inviteRequired: false,
  didPlcUrl: "http://127.0.0.1:" + plc.address().port,
});

await pds.ctx.sequencer.start();
const server = pds.app.listen(0, "127.0.0.1");
await once(server, "listening");
const base = "http://127.0.0.1:" + server.address().port;
try {
  const password = secret().slice(0, 24);
  async function post(method, body) {
    const res = await fetch(base + "/xrpc/com.atproto.server." + method, {
      method: "POST",
      body: JSON.stringify(body),
      headers: { "content-type": "application/json" },
    });
    const result = await res.json();
    if (!res.ok) throw Error(JSON.stringify(result));
    return result;
  }
  const { did } = await post("createAccount", {
    email: "alice@example.com",
    handle: "alice.test",
    password,
  });
  const other = await post("createAccount", {
    email: "bob@example.com",
    handle: "bob.test",
    password: secret().slice(0, 24),
  });
  async function signIn() {
    const { accessJwt } = await post("createSession", {
      identifier: did,
      password,
    });
    return new VibeMarket(did, (path, init) =>
      fetch(base + path, {
        ...init,
        headers: { ...init.headers, authorization: "Bearer " + accessJwt },
      }),
    );
  }
  const first = await signIn();
  const club = await first.publishSpace("Isar Runners", "running");
  console.log("Public community", club.uri);
  await first.join(club.uri);
  await first.createPrivateSpace();
  const activity = {
    kind: "running",
    meters: 5000,
    seconds: 1500,
    day: "2026-06-30",
  };
  await first.save(activity);
  await first.addFriend(other.did);
  // A different account must not be able to read Alice's private records.
  const privateQuery = new URLSearchParams({
    repo: did,
    space: first.privateSpace,
    collection: "space.for-my.activity",
  });
  const denied = await fetch(
    base + "/xrpc/com.atproto.space.listRecords?" + privateQuery,
    {
      headers: { authorization: "Bearer " + other.accessJwt },
    },
  );
  assert.ok([400, 401, 403, 404].includes(denied.status));
  console.log("The PDS denied another account access to the private run.");
  const second = await signIn();
  assert.ok(await second.findFriend(other.did));
  assert.equal(await second.addFriendOnce(other.did), null);
  assert.ok(await second.findMembership(club.uri));
  assert.equal(await second.joinOnce(club.uri), null);
  const library = await second.openLibrary("running");
  assert.equal(library.did, first.did);
  for (const key of ["friends", "memberships", "activities"]) {
    assert.equal(library[key].status, "ok");
    assert.equal(library[key].records.length, 1);
  }
  assert.equal(library.memberships.records[0].value.community, club.uri);
  assert.equal(library.activities.records[0].value.distance, "5000");
  assert.equal(library.friends.records[0].value.subject, other.did);
  for (const draft of [
    { kind: "secondhand", item: "Jacket", condition: "Used", euroCents: 1500 },
    { kind: "photography", theme: "Reflections", prompt: "Look for puddles" },
    { kind: "football", team: "Ruhr FC", competition: "City Cup" },
  ]) {
    await first.save(draft);
    const page = (await second.openLibrary(draft.kind)).activities;
    assert.equal(page.status, "ok");
    assert.equal(page.records.length, 1);
    assert.equal((await second.published(draft.kind)).records.length, 0);
  }
  assert.equal((await second.published("running")).records.length, 0);
  await second.publish(activity);
  assert.equal((await first.published("running")).records.length, 1);
  await checkCollectionRead(pds.ctx.actorStore, first, other.did);
  console.log(
    "Second session recovered club, private run and friend. Public feed changed only on explicit publish.",
  );
} finally {
  plc.close();
  server.close();
  await pds.destroy();
  rmSync(data, { recursive: true, force: true });
}
