import test from "node:test";
import assert from "node:assert/strict";
import { readFileSync, readdirSync } from "node:fs";
import { Lexicons } from "@atproto/lexicon";
import {
  VibeMarket,
  privateScope,
  encodeActivity,
  collections,
  describe,
} from "../dist/index.js";

const docs = readdirSync("lexicons", { recursive: true })
  .filter((x) => x.endsWith(".json"))
  .map((x) => JSON.parse(readFileSync("lexicons/" + x)));
const lex = new Lexicons(docs);
const run = { kind: "running", meters: 5000, seconds: 1500, day: "2026-06-30" };
const listing = {
  kind: "secondhand",
  item: "Denim jacket",
  condition: "Used",
  euroCents: 1500,
};
test("All example apps agree with the community, library, board and OAuth scopes", async () => {
  const examples = [
    run,
    { kind: "gaming", game: "Chess", mode: "rapid" },
    { kind: "learning", topic: "Spanish", minutes: 25 },
    { kind: "dating", introduction: "Hi", interest: "Hiking" },
    { kind: "meetup", title: "Book club", startsAt: new Date().toISOString() },
    listing,
    { kind: "photography", theme: "Reflections", prompt: "Shoot a puddle" },
    { kind: "football", team: "Ruhr FC", competition: "City Cup" },
  ];
  // Keep compatibility coverage for SDK categories outside the example catalog.
  const activities = [...examples, { kind: "music", artist: "a", track: "b" }];
  const schema = (name) =>
    docs.find((d) => d.id === "de.pheise.vibemarket." + name).defs.main;
  assert.deepEqual(
    new Set(schema("community").record.properties.category.enum),
    new Set(activities.map((a) => a.kind)),
  );
  const library = schema("personal").collections;
  assert.deepEqual(
    new Set(library),
    new Set([collections.friend, ...activities.map((a) => collections[a.kind])]),
  );
  assert.deepEqual(
    new Set(
      new URLSearchParams(privateScope.split("?")[1]).getAll("collection"),
    ),
    new Set(library),
  );
  assert.deepEqual(
    new Set(schema("board").collections),
    new Set(
      library.filter(
        (c) => ![collections.friend, collections.dating].includes(c),
      ),
    ),
  );
  const sdk = new VibeMarket("did:plc:test", async (path, init) =>
    Response.json(JSON.parse(init.body)),
  );
  for (const a of activities) {
    const data = encodeActivity(a);
    lex.assertValidRecord(data.$type, data);
    const club = await sdk.publishSpace("Club", a.kind);
    lex.assertValidRecord(collections.community, club.record);
    if (a.kind !== "dating") {
      const row = await sdk.publishToBoard("did:plc:club", a);
      assert.equal(row.collection, collections[a.kind]);
    }
  }
  assert.throws(() => sdk.publishSpace("Club", "friend"));
  assert.throws(() => sdk.publishSpace("Club", "__proto__"));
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

test("Listings allow giveaways and never copy pickup or contact fields", () => {
  const row = encodeActivity({
    ...listing,
    euroCents: 0,
    address: "private",
    phone: "private",
  });
  assert.equal(row.euroCents, 0);
  assert.deepEqual(Object.keys(row).sort(), [
    "$type",
    "condition",
    "createdAt",
    "euroCents",
    "item",
  ]);
  for (const euroCents of [-1, 0.1, 2147483648, "0", null])
    assert.throws(() => encodeActivity({ ...listing, euroCents }));
  assert.throws(() =>
    encodeActivity({ kind: "photography", theme: " ", prompt: "Trees" }),
  );
  assert.throws(() =>
    encodeActivity({ kind: "football", team: "FC", competition: "" }),
  );
});

test("Library pages are independent, lazy and deduplicated by identity", async () => {
  const calls = [];
  const token = " a+b&=%/ ";
  const sdk = new VibeMarket("did:plc:signed", async (path, init) => {
    assert.equal(init.body, undefined);
    const q = new URL(path, "https://local.test").searchParams;
    if (path.includes("getSpace"))
      return Response.json({
        space: sdk.privateSpace,
        policy: { $type: "com.atproto.personalspace.policy" },
      });
    const kind = q.get("collection");
    calls.push(kind);
    assert.equal(q.get("repo"), sdk.did);
    const more = q.has("cursor");
    if (more) assert.equal(q.get("cursor"), token);
    const value = { distance: "5000" };
    const records =
      kind === collections.membership
        ? [{ value: { community: "at://club" } }]
        : kind === collections.friend
          ? [{ value: { subject: "did:plc:mira" } }]
          : more
            ? [
                { uri: "at://did:plc:signed/space.for-my.activity/a", value },
                { rkey: "b", value },
              ]
            : [{ rkey: "a", value }];
    return Response.json({ records, cursor: token });
  });
  const result = await sdk.openLibrary("running");
  assert.equal(result.did, sdk.did);
  assert.deepEqual(calls, [
    collections.membership,
    collections.friend,
    collections.running,
  ]);
  const second = await result.activities.next();
  assert.equal(calls.length, 4);
  assert.deepEqual(
    second.records.map((r) => r.rkey),
    ["b"],
  );
  assert.equal(second.status, "partial");
  assert.equal(second.next, undefined);
  for (const list of [result.memberships, result.friends]) {
    assert.equal(list.status, "ok");
    assert.equal(list.records.length, 1);
    assert.deepEqual((await list.next()).records, []);
  }
});

test("Library never creates a Space or confuses errors with empty data", async () => {
  for (const [status, error, expected] of [
    [401, "Auth", "denied"],
    [403, "Forbidden", "denied"],
    [400, "SpaceNotFound", "missingSpace"],
    [404, "UnknownMethod", "unavailable"],
    [503, "Overloaded", "unavailable"],
  ]) {
    const sdk = new VibeMarket("did:plc:test", async (path, init) => {
      assert.equal(init.body, undefined);
      if (path.includes("getSpace"))
        return Response.json({ error }, { status });
      return Response.json({ records: [] });
    });
    const library = await sdk.openLibrary("running");
    assert.deepEqual(library.memberships, { status: "ok", records: [] });
    assert.equal(library.friends.status, expected);
    assert.equal(library.activities.status, expected);
  }
  const denied = new VibeMarket("did:plc:test", async () => {
    throw new DOMException("cancelled", "AbortError");
  });
  await assert.rejects(denied.openLibrary("running"), { name: "AbortError" });
});
