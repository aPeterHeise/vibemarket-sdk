import assert from "node:assert/strict";
import { SpacePermission } from "@atproto/oauth-scopes";
import { collectionReader } from "./collection-read.mjs";
import { collections, vaultScope } from "../../dist/index.js";

export async function checkCollectionRead(store, owner, otherDid) {
  const repo = owner.did;
  const space = owner.privateSpace;
  const collection = collections.running;
  const query = { space, repo, collection };
  const list = "com.atproto.space.listRecords";
  const get = "com.atproto.space.getRecord";
  const stop = new AbortController();
  const policy = {
    spaceType: "de.pheise.vibemarket.personal",
    skey: "self",
    collection,
  };
  const issue = () => collectionReader(store, repo, policy, stop.signal);

  // The actual OAuth matcher checks the Space even if the request changes collection.
  const grant = SpacePermission.fromString(
    vaultScope("running", "read").split(" ")[1],
  ).withResolvedAuthority(repo);
  const target = {
    authority: repo,
    spaceType: "de.pheise.vibemarket.vault.running",
    skey: "self",
    action: "read_self",
  };
  assert.ok(grant.matches(target));
  assert.ok(grant.matches({ ...target, collection: collections.friend }));
  for (const change of [
    { spaceType: "de.pheise.vibemarket.vault.friend" },
    { spaceType: policy.spaceType },
    { skey: "other" },
    { authority: otherDid },
    { action: "create", collection },
  ])
    assert.equal(grant.matches({ ...target, ...change }), false);

  // The mixed legacy Space already holds a 5 km run and a contact. Only the
  // source reads that Space. Its export policy is independent of OAuth.
  await owner.save({
    kind: "running",
    meters: 3000,
    seconds: 900,
    day: "2026-07-01",
  });
  const read = issue();
  const first = await read(list, { ...query, limit: 1 });
  assert.ok(first.cursor);
  const next = await read(list, { ...query, cursor: first.cursor });
  assert.deepEqual(
    [...first.records, ...next.records].map((r) => r.value.distance).sort(),
    ["3000", "5000"],
  );
  const item = await read(get, { ...query, rkey: first.records[0].rkey });
  assert.deepEqual(item.value, first.records[0].value);

  // The demo saved a contact in the same Space. List rows contain an rkey.
  const contact = await owner.findFriend(otherDid);
  assert.ok(contact.rkey);
  const contactUri = `${space}/${repo}/${collections.friend}/${contact.rkey}`;
  const denied = (method, params) =>
    assert.rejects(read(method, params), /Access denied/);
  for (const changed of [
    { repo: otherDid },
    { space: space.replace(/\/self$/, "/other") },
    { collection: undefined },
    { collection: collections.friend },
    { cursor: contactUri },
    { cursor: first.cursor, collection: collections.friend },
  ])
    await denied(list, { ...query, ...changed });
  await denied(get, {
    ...query,
    collection: collections.friend,
    rkey: contact.rkey,
  });
  for (const method of [
    "getRepo",
    "listRepoOps",
    "getBlob",
    "getDelegationToken",
    "createRecord",
  ]) {
    await denied("com.atproto.space." + method, query);
  }
  const secondSession = issue();
  stop.abort();
  await denied(list, { ...query, cursor: first.cursor });
  await assert.rejects(secondSession(list, query), /Access denied/);
  console.log(
    "Running and contact Vaults have separate grants. The local export excluded contacts.",
  );
}
