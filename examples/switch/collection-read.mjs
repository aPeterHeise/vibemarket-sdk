// Local source-side export policy. Only the trusted source holds the store.
import {
  SpaceRef,
  isValidDid,
  isValidNsid,
  isValidRecordKey,
} from "@atproto/syntax";

function requireAccess(ok) {
  if (!ok) throw new Error("Access denied");
}

// The local service chooses this policy. The recipient can supply only query parameters.
export function collectionReader(actorStore, holder, policy, revoked) {
  const { spaceType, skey, collection } = policy;
  requireAccess(
    isValidDid(holder) &&
      isValidNsid(spaceType) &&
      isValidRecordKey(skey) &&
      isValidNsid(collection),
  );
  const space = `at:space/${holder}/${spaceType}/${skey}`;
  const ref = SpaceRef.parse(space);
  const recordUri = (key) => ref.recordUri(holder, collection, key).toString();

  return async (method, params) => {
    const { repo, rkey, cursor, limit = 50 } = params;
    requireAccess(
      !revoked.aborted &&
        repo === holder &&
        params.space === space &&
        params.collection === collection,
    );
    const single = method === "com.atproto.space.getRecord";
    if (single) {
      requireAccess(typeof rkey === "string" && isValidRecordKey(rkey));
    } else {
      requireAccess(method === "com.atproto.space.listRecords");
      requireAccess(Number.isInteger(limit) && limit >= 1 && limit <= 100);
      if (cursor !== undefined) {
        requireAccess(typeof cursor === "string");
        const last = cursor.split("/").at(-1);
        requireAccess(isValidRecordKey(last) && cursor === recordUri(last));
      }
    }

    const result = await actorStore.read(holder, async (store) => {
      await store.space.getActiveSpacePolicy(space);
      if (single) {
        const uri = recordUri(rkey);
        const row = await store.space.getRecord(uri);
        if (!row) throw new Error("Record not found");
        return { uri, cid: row.cid, value: row.value };
      }
      const rows = await store.space.listRecords(space, {
        collection,
        cursor,
        limit,
      });
      return {
        records: rows.map(({ collection, rkey, cid, value }) => ({
          collection,
          rkey,
          cid,
          value,
        })),
        cursor: rows.length === limit ? rows.at(-1).uri : undefined,
      };
    });
    requireAccess(!revoked.aborted);
    return result;
  };
}
