package de.pheise.vibemarket

import kotlinx.coroutines.*
import org.json.JSONObject
import kotlin.test.*

private const val PHOTO = "org.example.photo"

class SpaceActionsTest {
    private fun fixture(block: suspend SpaceFixture.() -> Unit) = runBlocking {
        SpaceFixture().use { it.block() }
    }

    private fun label(target: String) = row("moderation", LABEL).apply {
        getJSONObject("value").put("val", "!takedown").put("uri", target)
    }

    @Test fun moderatedSnapshotRechecksAllSourcesBetweenBatches() = fixture {
        val session = session()
        val board = session.openSharedSpace(A, BOARD, "photos")
        val members = session.openSharedSpace(A, "org.atgrp.members")
        var refresh = 0
        recordPage = { did, space, collection, cursor ->
            when {
                collection != LABEL -> {
                    assertNull(collection)
                    if (cursor == null) rows(row("first", PHOTO), cursor = "x")
                    else rows(row("first", PHOTO), row("last", PHOTO), row("unrelated"))
                }
                space == members.uri -> {
                    assertEquals(A, did)
                    if (cursor == null) rows(cursor = "second")
                    else if (++refresh == 2) rows(label("at://$B")) else rows()
                }
                refresh == 2 -> rows(label("$space/$C/$PHOTO/first"))
                else -> rows()
            }
        }
        val page = board.moderatedRecords(setOf(PHOTO, "org.example.song"), setOf(members, board))
        assertEquals(2, refresh)
        assertFalse(page.hasMore)
        assertEquals(LibraryStatus.OK, page.status)
        assertEquals("$C/last", page.visibleRecords.single().let { it.authorDid + "/" + it.rkey })
        assertEquals(1, calls.count { it == "read $B" })
        session.close()
        assertTrue(page.visibleRecords.isEmpty())
    }

    @Test fun failedModerationDropsEarlierDataAndPreservesDenial() = fixture {
        val s = session()
        val board = s.openSharedSpace(A, BOARD)
        var refresh = 0
        recordPage = { _, _, col, _ ->
            when {
                col != LABEL -> rows(row("first", PHOTO), cursor = "next")
                ++refresh == 1 -> rows()
                else -> throw VibeError(403, "Denied")
            }
        }
        val denied = board.moderatedRecords(setOf(PHOTO), setOf(board))
        assertTrue(denied.visibleRecords.isEmpty())
        assertEquals(LibraryStatus.DENIED, denied.status)
        recordPage = { _, _, _, _ -> rows(cursor = "loop") }
        val partial = board.moderatedRecords(setOf(PHOTO), setOf(board))
        assertTrue(partial.visibleRecords.isEmpty())
        assertEquals(LibraryStatus.PARTIAL, partial.status)
        val other = session().openSharedSpace(A, BOARD)
        assertFailsWith<IllegalArgumentException> { board.moderatedRecords(setOf(PHOTO), setOf(other)) }
    }

    @Test fun reviewedPrivateWritesKeepStableKeysAndIsolateSessions() = fixture {
        val first = session()
        val other = session()
        val secondUser = session(C)
        val record = JSONObject().put("\$type", PHOTO).put("caption", "Before review")
        val writes = mutableListOf<String>()
        val destination = "at:space/$A/$BOARD/photos"
        var reviewed = ""
        recordPage = { did, space, col, _ ->
            assertEquals(A, did)
            assertEquals(destination, space)
            assertEquals(POLICY_RECORD, col)
            rows(policy(false))
        }
        personal = { path, input ->
            val body = checkNotNull(input)
            assertEquals(JSONObject(reviewed).toString(), body.toString())
            assertEquals(destination, body.get("space"))
            val address = "$destination/" + body.get("repo") + "/$PHOTO/key"
            writes.add(path)
            JSONObject().put("uri", address)
        }
        val review: suspend (SpaceWriteReview) -> Boolean = {
            reviewed = it.payload
            record.put("caption", "After review")
            true
        }
        val board = first.openSharedSpace(A, BOARD, "photos")
        val address = board.put(PHOTO, "key", record, review)
        assertTrue("Before review" in reviewed)
        assertEquals("$destination/$USER/$PHOTO/key", address)
        first.close()
        assertFailsWith<CancellationException> { board.delete(PHOTO, "key", review) }
        val resumed = other.openSharedSpace(A, BOARD, "photos")
        assertEquals(address, resumed.put(PHOTO, "key", record, review))
        assertEquals(address, resumed.delete(PHOTO, "key", review))
        assertFalse(JSONObject(reviewed).has("record"))
        val different = secondUser.openSharedSpace(A, BOARD, "photos")
        assertEquals("$destination/$C/$PHOTO/key", different.put(PHOTO, "key", record, review))
        assertEquals(listOf("putRecord", "putRecord", "deleteRecord", "putRecord"),
            writes.map { it.removePrefix("/xrpc/com.atproto.space.") })
    }

    @Test fun noWritesWhenDeclinedInvalidOrPublic() = fixture {
        val board = session().openSharedSpace(A, BOARD)
        val record = JSONObject().put("\$type", PHOTO)
        personal = { _, _ -> fail("No write expected") }
        assertFailsWith<IllegalArgumentException> { board.delete(PHOTO, "..") { true } }
        assertFailsWith<IllegalArgumentException> { board.put(RUN, "item", record) { true } }
        assertEquals("Declined", assertFailsWith<VibeError> { board.put(PHOTO, "item", record) { false } }.code)
        assertTrue(calls.isEmpty())
        for (page in listOf(rows(), rows(policy(true)), rows(policy(false).apply {
            getJSONObject("value").getJSONObject("policy").put("publicRead", "false")
        }))) {
            recordPage = { _, _, _, _ -> page }
            assertFailsWith<VibeError> { board.put(PHOTO, "item", record) { true } }
            assertFailsWith<VibeError> { board.delete(PHOTO, "item") { true } }
        }
    }

    @Test fun personalPolicyCheckedOnEachPut() = fixture {
        val own = session().openSharedSpace(USER, BOARD)
        val address = own.uri + "/$USER/$PHOTO/self"
        var writes = 0
        personal = { path, _ ->
            if (path.contains("getSpace")) {
                JSONObject().put("space", own.uri).put("policy", JSONObject()
                    .put("\$type", if (writes == 0) "com.atproto.personalspace.policy" else "unknown"))
            } else {
                assertEquals("/xrpc/com.atproto.space.putRecord", path)
                writes++
                JSONObject().put("uri", address)
            }
        }
        val photo = JSONObject().put("\$type", PHOTO)
        assertEquals(address, own.put(PHOTO, "self", photo) { true })
        assertFailsWith<VibeError> { own.put(PHOTO, "self", photo) { true } }
        assertEquals(1, writes)
    }
}
