import test from "node:test";
import assert from "node:assert/strict";
import { readFileSync, readdirSync } from "node:fs";
import { Lexicons } from "@atproto/lexicon";
import {
  VibeMarket,
  encodeActivity,
  collections,
  describe,
} from "../dist/index.js";

const docs = readdirSync("lexicons", { recursive: true })
  .filter((x) => x.endsWith(".json"))
  .map((x) => JSON.parse(readFileSync("lexicons/" + x)));
const lex = new Lexicons(docs);
const run = { kind: "running", meters: 5000, seconds: 1500, day: "2026-06-30" };
test("All six example apps write valid records", () => {
  for (const a of [
    run,
    { kind: "music", artist: "Mina", track: "All" },
    { kind: "gaming", game: "Chess", mode: "rapid" },
    { kind: "learning", topic: "Spanish", minutes: 25 },
    { kind: "dating", introduction: "Hi", interest: "Music" },
    { kind: "meetup", title: "Book club", startsAt: new Date().toISOString() },
  ]) {
    const data = encodeActivity(a);
    lex.assertValidRecord(data.$type, data);
  }
  assert.equal(encodeActivity({ ...run, gps: "secret" }).gps, undefined);
  assert.throws(() => encodeActivity({ ...run, day: "2026-02-31" }));
});
test("Reject private content on public paths, including untyped calls", async () => {
  const sdk = new VibeMarket("did:plc:test", async () =>
    Response.json({ error: "NotAuthorized" }, { status: 403 }),
  );
  assert.throws(() => sdk.publish({ kind: "dating" }));
  assert.throws(() => sdk.publishToBoard("did:plc:abc", { kind: "dating" }));
  await assert.rejects(sdk.save(run), { code: "NotAuthorized" });
  await assert.rejects(describe("http://insecure.example"));
});
test("Check policy before writes and preserve opaque cursors", async () => {
  const paths = [];
  const sdk = new VibeMarket("did:plc:test", async (path) => {
    paths.push(path);
    return Response.json({
      space: sdk.privateSpace,
      policy: { $type: "org.atgrp.policy" },
    });
  });
  await assert.rejects(sdk.addFriend("did:plc:friend"), /personal/);
  assert.equal(paths.length, 1);
  await sdk.memberships("a&b+c");
  assert.match(paths[1], /cursor=a%26b%2Bc/);
});
test("Group and personal repositories stay separate", async () => {
  const sdk = new VibeMarket("did:plc:test", async (path, init) =>
    Response.json(JSON.parse(init.body)),
  );
  const board = await sdk.createPublicBoard();
  assert.equal(board.policy.publicRead, true);
  assert.equal(board.policy.$type, "org.atgrp.policy");
  const groupRun = await sdk.publishToBoard("did:plc:club", run);
  assert.equal(groupRun.repo, sdk.did);
  assert.match(groupRun.space, /did:plc:club/);
  const pub = await sdk.publishSpace("Isar Run Club", "running");
  lex.assertValidRecord(collections.community, pub.record);
});
test("Directory requests stay outside the signed transport", async (t) => {
  const sdk = new VibeMarket("did:plc:test", async () => assert.fail());
  const person = { did: "did:plc:other", handle: "other.example" };
  t.mock.method(globalThis, "fetch", async (url, init) => {
    const u = new URL(url);
    assert.equal(u.origin, "https://index.example");
    assert.equal(init.credentials, "omit");
    assert.equal(init.headers, undefined);
    assert.equal(init.redirect, "error");
    if (u.pathname.endsWith("resolveHandle")) {
      assert.equal(u.searchParams.get("handle"), person.handle);
      return Response.json({ did: person.did });
    }
    assert.equal(u.searchParams.get("q"), "A & B");
    assert.equal(u.searchParams.get("cursor"), "x+y");
    return Response.json({ actors: [person] });
  });
  assert.equal(
    await sdk.resolveHandle("@Other.example", "https://index.example"),
    person.did,
  );
  assert.deepEqual(
    (await sdk.searchPeople("A & B", "x+y", "https://index.example")).actors,
    [person],
  );
  await assert.rejects(
    sdk.searchPeople("test", undefined, "http://index.example"),
  );
});
test("A missing permission or cursor loop never counts as an empty list", async () => {
  const sdk = new VibeMarket("did:plc:test", async (path, init) => {
    assert.equal(init.body, undefined);
    if (path.includes("getSpace"))
      return Response.json({ error: "Forbidden" }, { status: 403 });
    return Response.json({ records: [], cursor: "again" });
  });
  const result = await sdk.portability("running");
  assert.equal(result.friends.status, "denied");
  assert.equal(result.activities.status, "denied");
  assert.equal(result.memberships.status, "partial");
  await assert.rejects(sdk.joinOnce("at://club"), /Incomplete/);
  await assert.rejects(sdk.addFriendOnce(sdk.did), /yourself/);
});
