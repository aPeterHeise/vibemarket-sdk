package de.pheise.vibemarket

import org.json.JSONObject
import java.net.URI
import java.time.Instant
import java.util.Base64

private const val MEMBERSHIP = "org.atgrp.membership"
private const val CONFIRMATION = "org.atgrp.confirmation"

enum class MembershipState {
    NOT_MEMBER, REQUEST_PENDING, NEEDS_CONFIRMATION, CONFIRMED, REQUEST_CANCELLED, LEFT, CLEANUP_REQUIRED
}

/** A failed request never implies non-membership. CLEANUP_REQUIRED means leaveGroup succeeded. */
class MembershipResult internal constructor(
    val status: LibraryStatus,
    val state: MembershipState? = null,
    val errorCode: String? = null
)

/** Bind a personal session to one group and its configured host. */
fun SharedSpaceSession.group(
    groupDid: String, host: String = Providers.GRAIN,
    serviceDid: String = "did:web:" + URI(origin(host)).host
): GroupParticipation {
    require(validDid(sdk.did) && sdk.did != groupDid && validDid(serviceDid))
    val members = openSharedSpace(groupDid, "org.atgrp.members")
    return GroupParticipation(members, origin(host), serviceDid)
}

class GroupParticipation internal constructor(
    private val members: SharedSpace, private val host: String, private val serviceDid: String
) {
    private val session = members.session
    private val sdk = session.sdk
    private val group = members.authorityDid
    private val confirmation = members.uri + "/" + sdk.did + "/$CONFIRMATION/self"

    private suspend fun action(resolve: Boolean = true, block: suspend () -> MembershipState): MembershipResult = session.bound {
        try {
            if (resolve && session.network.resolve(group) != host) throw UntrustedOrigin()
            MembershipResult(LibraryStatus.OK, block())
        } catch (e: Exception) {
            failure(e)
        }
    }

    private fun failure(e: Exception, state: MembershipState? = null) =
        MembershipResult(if (e is UntrustedOrigin) LibraryStatus.DENIED else e.status(), state, (e as? VibeError)?.code)

    private fun target() = JSONObject().put("space", members.uri).put("repo", sdk.did)
        .put("collection", CONFIRMATION).put("rkey", "self")

    /** Read both sides. A host may conceal a private members Space even from a pending applicant. */
    suspend fun status(): MembershipResult = action(resolve = false) { readMembership() }

    private suspend fun readMembership(): MembershipState {
        val access = session.authorize(members, host)
        val membership = access.authorityValues(mapOf(MEMBERSHIP to sdk.did))[MEMBERSHIP]
            ?: return MembershipState.NOT_MEMBER
        membership.getJSONArray("roles")
        session.checkOpen()
        val own = try {
            sdk.get("space.getRecord", target())
        } catch (e: VibeError) {
            if (e.code == "RecordNotFound" && e.status in listOf(400, 404)) return MembershipState.NEEDS_CONFIRMATION
            throw e
        }
        check(own.opt("uri") == confirmation && own.getJSONObject("value").opt("\$type") == CONFIRMATION)
        return MembershipState.CONFIRMED
    }

    private suspend fun service(method: String, message: String? = null): JSONObject {
        val lxm = "org.atgrp.$method"
        val aud = "$serviceDid#atgrp"
        val server = session.request("$host/xrpc/com.atproto.server.describeServer", emptyMap())
        check(server.opt("did") == serviceDid)
        session.checkOpen()
        val token = sdk.get("server.getServiceAuth", JSONObject().put("aud", aud).put("lxm", lxm)).getString("token")
        // The receiving host verifies the JWT. Never forward a token meant for a different action.
        val parts = token.split('.')
        require(parts.size == 3 && parts.all { it.matches(Regex("[A-Za-z0-9_-]+")) })
        val claims = JSONObject(String(Base64.getUrlDecoder().decode(parts[1]), Charsets.UTF_8))
        check(claims.opt("iss") == sdk.did && claims.opt("aud") == aud && claims.opt("lxm") == lxm)
        val now = Instant.now().epochSecond
        check(claims.getLong("exp") in (now + 1)..(now + 3605))
        return session.request("$host/xrpc/$lxm", mapOf("Authorization" to "Bearer $token"),
            JSONObject().put("group", group).put("message", message))
    }

    suspend fun requestJoin(message: String? = null): MembershipResult = action {
        when (service("requestJoin", message).opt("status")) {
            "pending" -> MembershipState.REQUEST_PENDING
            "admitted" -> MembershipState.NEEDS_CONFIRMATION
            else -> error("Unknown join result")
        }
    }

    suspend fun cancelJoinRequest(): MembershipResult = action {
        service("cancelJoinRequest")
        MembershipState.REQUEST_CANCELLED
    }

    /** Explicitly accept admission. Already confirmed or absent memberships need no write. */
    suspend fun confirm(): MembershipResult = action(resolve = false) {
        val current = readMembership()
        if (current != MembershipState.NEEDS_CONFIRMATION) return@action current
        session.checkOpen()
        val record = JSONObject().put("\$type", CONFIRMATION).put("createdAt", Instant.now().toString())
        val result = sdk.post("space.putRecord", target().put("record", record))
        check(result.opt("uri") == confirmation)
        MembershipState.CONFIRMED
    }

    suspend fun leave(): MembershipResult {
        val result = action {
            service("leaveGroup")
            MembershipState.LEFT
        }
        return if (result.state == MembershipState.LEFT) removeConfirmation() else result
    }

    /** Retry only the personal deletion after a successful leave. */
    suspend fun removeConfirmation(): MembershipResult = session.bound {
        try {
            sdk.post("space.deleteRecord", target())
            MembershipResult(LibraryStatus.OK, MembershipState.LEFT)
        } catch (e: Exception) {
            failure(e, MembershipState.CLEANUP_REQUIRED)
        }
    }
}
