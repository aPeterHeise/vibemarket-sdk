package de.pheise.vibemarket

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.json.JSONObject

/** Exact, immutable payload for app-owned preview and confirmation. */
data class SpaceWriteReview(
    val did: String, val space: String, val uri: String, val method: String, val payload: String
)

/** Put a caller-keyed record into this explicitly selected, currently private Space. */
suspend fun SharedSpace.put(
    collection: String, rkey: String, record: JSONObject, review: suspend (SpaceWriteReview) -> Boolean
): String = writePrivate(collection, rkey, JSONObject(record.toString()), review)

suspend fun SharedSpace.delete(
    collection: String, rkey: String, review: suspend (SpaceWriteReview) -> Boolean
): String = writePrivate(collection, rkey, null, review)

private suspend fun SharedSpace.writePrivate(
    collection: String, rkey: String, record: JSONObject?, review: suspend (SpaceWriteReview) -> Boolean
): String = session.bound {
    val sdk = session.sdk
    require(validDid(sdk.did) && validNsid(collection) && validKey(rkey))
    require(record == null || record.opt("\$type") == collection)
    val address = "$uri/" + sdk.did + "/$collection/$rkey"
    val body = JSONObject().put("space", uri).put("repo", sdk.did).put("collection", collection)
        .put("rkey", rkey).put("record", record)
    val method = if (record == null) "space.deleteRecord" else "space.putRecord"
    if (!review(SpaceWriteReview(sdk.did, uri, address, "com.atproto.$method", body.toString())))
        throw VibeError(403, "Declined")
    session.checkOpen()
    currentCoroutineContext().ensureActive()

    // getSpace requires the authority's session. Other writers read its published policy.
    val policy = if (authorityDid == sdk.did) {
        val info = sdk.get("space.getSpace", JSONObject().put("space", uri))
        check(info.opt("space") == uri)
        info.getJSONObject("policy")
    } else {
        val fields = session.authorize(this@writePrivate).authorityValues(mapOf(POLICY_RECORD to "self"))
        fields[POLICY_RECORD]?.optJSONObject("policy") ?: throw VibeError(403, "MissingSpacePolicy")
    }
    val allowed = when (policy.opt("\$type")) {
        "com.atproto.personalspace.policy" -> authorityDid == sdk.did
        "org.atgrp.policy" -> policy.optJSONArray("grants") != null
        "com.atproto.memberspace.policy" -> true
        else -> false
    }
    if (!allowed || (policy.has("publicRead") && policy.opt("publicRead") != false))
        throw VibeError(403, "PrivateSpaceRequired")
    currentCoroutineContext().ensureActive()
    session.checkOpen()
    val result = sdk.post(method, body)
    if (record != null) check(result.opt("uri") == address)
    address
}
