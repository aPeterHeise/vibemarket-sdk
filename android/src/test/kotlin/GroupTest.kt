package de.pheise.vibemarket

import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.util.Base64
import kotlin.test.*

private const val HOST = "https://group.example.com"
private const val CONFIRM = "org.atgrp.confirmation"
private const val MEMBERS = "at:space/$A/org.atgrp.members/self"
private const val ADDRESS = "$MEMBERS/$USER/$CONFIRM/self"

private fun about() = row("self", "org.atgrp.about").apply {
    getJSONObject("value").put("displayName", "Photo circle").put("description", "Weekend workshops")
}
private fun config() = row("self", "org.atgrp.config").apply {
    getJSONObject("value").put("joinPolicy", "approval")
}
internal fun policy(public: Boolean) = row("self", POLICY_RECORD).apply {
    getJSONObject("value").put("policy", JSONObject().put("\$type", "org.atgrp.policy")
        .put("grants", JSONArray()).put("publicRead", public))
}

private fun jwt(method: String, audience: String = "$A#atgrp", issuer: String = USER): String {
    val claims = JSONObject().put("iss", issuer).put("aud", audience).put("lxm", method)
        .put("exp", Instant.now().epochSecond + 60)
    return "header." + Base64.getUrlEncoder().withoutPadding().encodeToString(claims.toString().toByteArray()) + ".test"
}

class GroupTest {
    private fun fixture(block: suspend SpaceFixture.() -> Unit) = runBlocking {
        SpaceFixture().use { it.block() }
    }

    @Test fun grainGuestSignsEveryPageWithoutOAuth() = fixture {
        transformDocument = {
            it.getJSONArray("service").getJSONObject(0).put("serviceEndpoint", Providers.GRAIN)
            it
        }
        recordPage = { repo, space, collection, cursor ->
            assertEquals(A, repo)
            assertEquals("at:space/$A/org.atgrp.meta/self", space)
            assertNull(collection)
            if (cursor == null) rows(about(), cursor = "x+") else {
                assertEquals("x+", cursor)
                rows(config(), policy(true))
            }
        }
        val result = profile(host = Providers.GRAIN)
        assertEquals(LibraryStatus.OK, result.status)
        assertEquals(GroupProfile(A, "Photo circle", "Weekend workshops", "approval"), result.profile)
        assertEquals(listOf("resolve $A", "authorize", "read $A", "read $A"), calls.toList())
    }

    @Test fun hiddenOrUntrustedNeverReturnsData() = fixture {
        assertFailsWith<IllegalArgumentException> { profile("did:web:group.example.com:other") }
        assertFailsWith<IllegalArgumentException> { profile(host = "https://user@group.example.com") }
        assertTrue(calls.isEmpty())
        assertNull(profile(host = Providers.GRAIN).profile)
        assertEquals(listOf("resolve $A"), calls.toList())
        calls.clear()
        assertEquals(LibraryStatus.DENIED, profile(B).status)
        assertEquals(listOf("resolve $B"), calls.toList())
        authorizationError = VibeError(400, "SpaceNotFound")
        val missing = profile()
        assertEquals(LibraryStatus.MISSING_SPACE, missing.status)
        assertNull(missing.profile)
        authorizationError = null
        badKey = true
        assertNull(profile().profile)
        assertFalse(calls.any { it.startsWith("read") || it == "delegation" })
        badKey = false
        for (page in listOf(
            rows(about(), config(), policy(false)), rows(about(), config()),
            rows(about().put("repo", B), config(), policy(true)),
            rows(about(), about(), config(), policy(true)),
            rows(about(), config(), policy(true), cursor = "loop")
        )) {
            recordPage = { _, _, _, _ -> page }
            assertNull(profile().profile)
        }
        recordPage = { _, _, _, cursor ->
            if (cursor == null) rows(about(), config(), policy(true), cursor = "next")
            else throw VibeError(403, "NotAuthorized")
        }
        assertNull(profile().profile)
        beforeSend = { throw CancellationException() }
        assertFailsWith<CancellationException> { profile() }
    }

    @Test fun requestsAreBoundToMethodHostAndPersonalSession() = fixture {
        val group = session().group(A, HOST)
        var pending = true
        var token = ""
        val writes = mutableListOf<String>()
        personal = { path, body ->
            assertNull(body)
            assertTrue(path.startsWith("/xrpc/com.atproto.server.getServiceAuth?"))
            assertTrue("aud=did%3Aweb%3Agroup.example.com%23atgrp" in path)
            token = jwt(path.substringAfter("lxm=").substringBefore("&"))
            JSONObject().put("token", token)
        }
        service = { path, auth, body ->
            assertEquals("Bearer $token", auth)
            assertEquals(A, body.get("group"))
            writes.add(path)
            if (path.endsWith("requestJoin")) {
                assertEquals("Hello", body.get("message"))
                JSONObject().put("status", if (pending) "pending" else "admitted")
            } else JSONObject()
        }
        assertEquals(MembershipState.REQUEST_PENDING, group.requestJoin("Hello").state)
        assertEquals(MembershipState.REQUEST_CANCELLED, group.cancelJoinRequest().state)
        pending = false
        assertEquals(MembershipState.NEEDS_CONFIRMATION, group.requestJoin("Hello").state)
        assertEquals(listOf("requestJoin", "cancelJoinRequest", "requestJoin"), writes.map { it.substringAfterLast('.') })
        serviceDid = B
        assertEquals(LibraryStatus.UNAVAILABLE, group.requestJoin().status)
        serviceDid = A
        for (wrong in listOf(jwt("org.atgrp.leaveGroup"), jwt("org.atgrp.requestJoin", B),
            jwt("org.atgrp.requestJoin", issuer = C))) {
            personal = { _, _ -> JSONObject().put("token", wrong) }
            assertEquals(LibraryStatus.UNAVAILABLE, group.requestJoin().status)
        }
        assertEquals(3, writes.size)
        personal = { _, _ -> throw VibeError(403, "ScopeMissing") }
        assertEquals(LibraryStatus.DENIED, group.requestJoin().status)
        personal = { _, _ -> throw VibeError(503, "Offline") }
        assertEquals(LibraryStatus.UNAVAILABLE, group.requestJoin().status)
        assertFailsWith<IllegalArgumentException> { session(A).group(A, HOST) }
    }

    @Test fun membershipNeedsBothSidesAndLeaveSeparatesCleanup() = fixture {
        val session = session()
        val group = session.group(A, HOST)
        var member = false
        var confirmed = false
        var confirmations = 0
        var denied = true
        var leaves = 0
        recordPage = { repo, space, col, cursor ->
            assertEquals(A, repo)
            assertEquals(MEMBERS, space)
            assertEquals("org.atgrp.membership", col)
            if (cursor == null) rows(cursor = "next")
            else if (!member) rows() else rows(row(USER, col!!).apply {
                getJSONObject("value").put("roles", JSONArray().put("member"))
            })
        }
        personal = { path, body ->
            if (body != null) {
                assertEquals(USER, body.get("repo"))
                assertEquals(MEMBERS, body.get("space"))
                assertEquals(CONFIRM, body.get("collection"))
                assertEquals("self", body.get("rkey"))
            }
            when {
                path.contains("getRecord") -> {
                    if (!confirmed) throw VibeError(400, "RecordNotFound")
                    JSONObject().put("uri", ADDRESS).put("value", JSONObject().put("\$type", CONFIRM))
                }
                path.endsWith("putRecord") -> {
                    assertEquals(CONFIRM, body!!.getJSONObject("record").get("\$type"))
                    confirmed = true
                    confirmations++
                    JSONObject().put("uri", ADDRESS)
                }
                path.contains("getServiceAuth") -> JSONObject().put("token", jwt("org.atgrp.leaveGroup"))
                path.endsWith("deleteRecord") -> {
                    if (denied) throw VibeError(403, "ScopeMissing")
                    confirmed = false
                    JSONObject()
                }
                else -> error(path)
            }
        }
        service = { path, _, _ ->
            assertEquals("/xrpc/org.atgrp.leaveGroup", path)
            leaves++
            member = false
            JSONObject()
        }
        assertEquals(MembershipState.NOT_MEMBER, group.status().state)
        assertEquals(MembershipState.NOT_MEMBER, group.confirm().state)
        member = true
        assertEquals(MembershipState.NEEDS_CONFIRMATION, group.status().state)
        assertEquals(MembershipState.CONFIRMED, group.confirm().state)
        assertEquals(MembershipState.CONFIRMED, group.status().state)
        assertEquals(MembershipState.CONFIRMED, group.confirm().state)
        assertEquals(1, confirmations)
        val left = group.leave()
        assertEquals(MembershipState.CLEANUP_REQUIRED, left.state)
        assertEquals(LibraryStatus.DENIED, left.status)
        assertEquals(MembershipState.NOT_MEMBER, group.status().state)
        denied = false
        assertEquals(MembershipState.LEFT, group.removeConfirmation().state)
        assertEquals(1, leaves)
        assertFalse(confirmed)
        session.close()
        assertFailsWith<CancellationException> { group.confirm() }
    }
}
