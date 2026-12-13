package de.pheise.vibemarket

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal const val POLICY_RECORD = "com.atproto.space.policy"
private const val ABOUT = "org.atgrp.about"
private const val CONFIG = "org.atgrp.config"

data class GroupProfile(
    val did: String, val displayName: String, val description: String?, val joinPolicy: String
)

class GroupProfileResult internal constructor(val status: LibraryStatus, val profile: GroupProfile?)

/** Only anonymous access to the authority's meta/self repo. No signed session or fallback. */
suspend fun publicGroupProfile(
    groupDid: String,
    host: String = Providers.GRAIN,
    identityOrigins: Set<String> = emptySet()
): GroupProfileResult = readGroupProfile(groupDid, host, identityOrigins) { url, headers, body ->
    sendJson(url, headers, body)
}

internal suspend fun readGroupProfile(
    did: String, host: String, identityOrigins: Set<String>, send: SpaceRequest
): GroupProfileResult {
    require(validDid(did))
    val pinned = origin(host)
    val network = SpaceNetwork(identityOrigins + pinned, send)
    return try {
        if (network.resolve(did) != pinned) throw UntrustedOrigin()
        val space = "at:space/$did/org.atgrp.meta/self"
        val access = network.grant(pinned, did, space, null)
        val fields = access.authorityValues(mapOf(ABOUT to "self", CONFIG to "self", POLICY_RECORD to "self"))
        val policy = fields[POLICY_RECORD]?.optJSONObject("policy")
        if (policy?.opt("\$type") != "org.atgrp.policy" || policy.opt("publicRead") != true)
            return GroupProfileResult(LibraryStatus.DENIED, null)
        val about = fields.getValue(ABOUT)
        val name = about.get("displayName") as String
        val description = about.opt("description")?.let { it as String }
        val join = fields.getValue(CONFIG).get("joinPolicy") as String
        require(name.isNotBlank() && join.isNotBlank())
        GroupProfileResult(LibraryStatus.OK, GroupProfile(did, name, description, join))
    } catch (e: Exception) {
        currentCoroutineContext().ensureActive()
        GroupProfileResult(if (e is UntrustedOrigin) LibraryStatus.DENIED else e.status(), null)
    }
}
