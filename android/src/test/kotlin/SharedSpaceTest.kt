package de.pheise.vibemarket

import examples.clubFeed
import examples.friendFeed
import kotlinx.coroutines.*
import java.net.SocketTimeoutException
import kotlin.test.*

class SharedSpaceTest {
    private fun fixture(block: suspend SpaceFixture.() -> Unit) = runBlocking {
        SpaceFixture().use { it.block() }
    }

    @Test fun originSignaturesAndRequestBudget() = fixture {
        val session = session()
        val board = session.openSharedSpace(A, BOARD, "photos")
        assertTrue(calls.isEmpty())
        val page = board.records(setOf(RUN))
        assertEquals(LibraryStatus.OK, page.status)
        assertFalse(page.hasMore)
        assertEquals(listOf(B, C), page.records.map { it.authorDid })
        assertEquals(listOf(B, C).map { "at:space/$A/$BOARD/photos/$it/$RUN/same" }, page.records.map { it.uri })
        assertEquals(8, calls.size)
        assertEquals(3, calls.count { it.startsWith("resolve ") })
        for (call in listOf("delegation", "authorize", "writers", "read $B", "read $C"))
            assertEquals(1, calls.count { it == call })
        calls.clear()
        recordPage = { _, _, _, _ -> rows() }
        val empty = board.records(setOf(RUN))
        assertEquals(LibraryStatus.OK, empty.status)
        assertTrue(empty.visibleRecords.isEmpty())
        assertFalse(empty.hasMore || empty.canRetry)
    }

    @Test fun duplicateOnlyPageNewCursorAndLoop() = fixture {
        recordPage = { did, _, collection, cursor ->
            assertEquals(B, did)
            assertNull(collection)
            when (cursor) {
                null -> rows(row("1"), row("1"), row("1", "org.example.photo"), row("2", LABEL), cursor = "x+%&=")
                "x+%&=" -> rows(row("1"), cursor = "more")
                else -> rows(row("2"), cursor = "x+%&=")
            }
        }
        val first = session().openSharedSpace(A, BOARD).records(setOf(RUN, "org.example.photo"), B)
        assertEquals(2, first.records.size)
        assertEquals(1, calls.count { it == "read $B" })
        val second = first.next()!!
        assertNull(first.next())
        assertTrue(second.records.isEmpty() && second.hasMore)
        val third = second.next()!!
        assertEquals("2", third.records.single().rkey)
        assertEquals(3, third.visibleRecords.size)
        assertEquals(LibraryStatus.PARTIAL, third.status)
        assertNull(third.next())
        assertFalse(calls.contains("resolve $C"))
    }

    @Test fun retryOnlyFailedWriterAndKeepContinuation() = fixture {
        recordPage = { did, _, _, cursor ->
            if (did == C) throw VibeError(503, "Unavailable")
            assertNull(cursor)
            rows(row("same"), cursor = "later")
        }
        val first = session().openSharedSpace(A, BOARD).records(setOf(RUN))
        assertEquals(LibraryStatus.PARTIAL, first.status)
        assertEquals(B, first.records.single().authorDid)
        assertEquals(mapOf(C to LibraryStatus.UNAVAILABLE), first.authorErrors)
        assertTrue(first.canRetry && first.hasMore)
        recordPage = { did, _, _, cursor ->
            if (did == B) assertEquals("later", cursor)
            rows(row("same"))
        }
        val fixed = first.retry()!!
        assertEquals(LibraryStatus.OK, fixed.status)
        assertEquals(C, fixed.records.single().authorDid)
        assertEquals(2, fixed.visibleRecords.size)
        assertEquals(1, calls.count { it == "read $B" })
        assertEquals(2, calls.count { it == "read $C" })
        assertEquals(2, calls.count { it == "authorize" })
        assertTrue(fixed.next()!!.records.isEmpty())
    }

    @Test fun failuresNeverBecomeEmptySuccess() = fixture {
        val board = session().openSharedSpace(A, BOARD)
        for ((failure, status) in listOf(
            VibeError(401, "Auth") to LibraryStatus.DENIED,
            VibeError(403, "Denied") to LibraryStatus.DENIED,
            VibeError(400, "AccountNotAuthorized") to LibraryStatus.DENIED,
            VibeError(400, "SpaceNotFound") to LibraryStatus.MISSING_SPACE,
            VibeError(404, "UnknownMethod") to LibraryStatus.UNAVAILABLE
        )) {
            authorizationError = failure
            val page = board.records(setOf(RUN))
            assertEquals(status, page.status)
            assertEquals(status == LibraryStatus.UNAVAILABLE, page.canRetry)
        }
        authorizationError = null
        beforeSend = { if (it.contains("listRecords")) throw SocketTimeoutException() }
        val timeout = board.records(setOf(RUN))
        assertEquals(LibraryStatus.UNAVAILABLE, timeout.status)
        assertTrue(timeout.canRetry)
        beforeSend = {}
        assertEquals(2, timeout.retry()!!.records.size)
    }

    @Test fun revokeBetweenPagesAndRemoveWriter() = fixture {
        val board = session().openSharedSpace(A, BOARD)
        recordPage = { _, _, _, cursor -> rows(row("1"), cursor = if (cursor == null) "x" else "y") }
        val first = board.records(setOf(RUN))
        roster = { cursor -> if (cursor == null) writers(B, C, cursor = "+") else writers("-$C") }
        val next = first.next()!!
        assertEquals(B, next.visibleRecords.single().authorDid)
        assertEquals(1, calls.count { it == "read $C" })
        authorizationError = VibeError(403, "Denied")
        val denied = next.next()!!
        assertEquals(LibraryStatus.DENIED, denied.status)
        assertTrue(next.visibleRecords.isEmpty() && denied.visibleRecords.isEmpty())
        assertFalse(denied.canRetry || denied.hasMore)
        assertEquals(2, calls.count { it == "read $B" })
    }

    @Test fun retryAfterRevocationAndNetworkFailure() = fixture {
        val board = session().openSharedSpace(A, BOARD)
        recordPage = { _, _, _, _ -> rows(row("1"), cursor = "x") }
        val first = board.records(setOf(RUN))
        recordPage = { did, _, _, _ ->
            if (did == B) throw VibeError(403, "Denied")
            throw VibeError(503, "Offline")
        }
        val partial = first.next()!!
        assertEquals(LibraryStatus.PARTIAL, partial.status)
        assertEquals(C, partial.visibleRecords.single().authorDid)
        assertEquals(LibraryStatus.DENIED, partial.authorErrors[B])
        recordPage = { did, _, _, cursor ->
            assertEquals(C, did)
            assertEquals("x", cursor)
            rows(row("2"))
        }
        val retry = partial.retry()!!
        assertEquals(listOf("1", "2"), retry.visibleRecords.map { it.rkey })
        assertEquals(LibraryStatus.PARTIAL, retry.status)
        assertFalse(retry.canRetry)
    }

    @Test fun lazyBatchesAndUnknownOrigins() = fixture {
        val others = (1..4).map { "did:web:other$it.example.com" }
        roster = { writers(B, *others.toTypedArray(), C) }
        val first = session().openSharedSpace(A, BOARD).records(setOf(RUN))
        assertEquals(LibraryStatus.PARTIAL, first.status)
        assertEquals(3, first.authorErrors.size)
        assertEquals(B, first.visibleRecords.single().authorDid)
        assertFalse("resolve $C" in calls)
        val next = first.next()!!
        assertEquals(listOf(B, C), next.visibleRecords.map { it.authorDid })
        assertFalse(next.hasMore)
        assertEquals(4, next.authorErrors.size)
    }

    @Test fun malformedResponsesAndUntrustedHosts() = fixture {
        val s = session()
        assertFails { s.openSharedSpace("did:web:example.com:path", BOARD) }
        assertFails { s.openSharedSpace(A, BOARD, "..") }
        val board = s.openSharedSpace(A, BOARD)
        transformDocument = { it.put("id", C) }
        assertEquals(LibraryStatus.UNAVAILABLE, board.records(setOf(RUN)).status)
        transformDocument = { doc ->
            doc.getJSONArray("service").getJSONObject(0).put("serviceEndpoint", "https://evil.example.com")
            doc
        }
        assertEquals(LibraryStatus.UNAVAILABLE, board.records(setOf(RUN)).status)
        assertFalse("delegation" in calls)
        transformDocument = { it }
        badKey = true
        assertEquals(LibraryStatus.UNAVAILABLE, board.records(setOf(RUN)).status)
        assertFalse("writers" in calls)
        badKey = false
        roster = { writers(B, cursor = "again") }
        assertEquals(LibraryStatus.PARTIAL, board.records(setOf(RUN)).status)
        assertFalse("resolve $B" in calls)
        roster = { writers(B) }
        recordPage = { _, _, _, _ -> rows(row("1").put("uri", "at://$C/$RUN/1"), row("..")) }
        val invalid = board.records(setOf(RUN))
        assertEquals(LibraryStatus.PARTIAL, invalid.status)
        assertTrue(invalid.records.isEmpty())
    }

    @Test fun moderationRefreshCanHideRowsOrStopAContinuation() = fixture {
        val board = session().openSharedSpace(A, BOARD)
        recordPage = { _, _, _, cursor -> rows(row("visible"), cursor = if (cursor == null) "x" else "y") }
        var check = 0
        val initial = board.records(setOf(RUN)) {
            when (++check) {
                1 -> SpaceFilter()
                2 -> SpaceFilter(setOf(B), setOf("${board.uri}/$C/$RUN/visible"))
                else -> error("Labels unavailable")
            }
        }
        assertEquals(2, initial.visibleRecords.size)
        val filtered = initial.next()!!
        assertTrue(filtered.visibleRecords.isEmpty())
        assertEquals(1, calls.count { it == "resolve $B" })
        val before = calls.size
        val failed = filtered.next()!!
        assertEquals(LibraryStatus.UNAVAILABLE, failed.status)
        assertTrue(failed.visibleRecords.isEmpty())
        assertEquals(before, calls.size)
    }

    @Test fun aCancelledPageCanBeLoadedAgainWithoutSkippingRows() = fixture {
        recordPage = { _, _, _, cursor ->
            if (cursor == null) rows(row("one"), cursor = "x") else rows(row("two"))
        }
        val first = session().openSharedSpace(A, BOARD).records(setOf(RUN), B)
        beforeSend = { if (it.contains("listRecords")) throw CancellationException() }
        assertFailsWith<CancellationException> { first.next() }
        beforeSend = {}
        assertEquals(listOf("one", "two"), first.next()!!.visibleRecords.map { it.rkey })
    }

    @Test fun closeInvalidatesPendingAndCompletedReads() = fixture {
        recordPage = { _, _, _, _ -> rows(row("1"), cursor = "again") }
        for (newDid in listOf(USER, C)) coroutineScope {
            val old = session()
            val board = old.openSharedSpace(A, BOARD)
            val page = board.records(setOf(RUN))
            val started = CompletableDeferred<Unit>()
            beforeSend = {
                if (it.contains("listRecords")) {
                    started.complete(Unit)
                    awaitCancellation()
                }
            }
            val waiting = async { page.next() }
            withTimeout(5000) { started.await() }
            old.close()
            beforeSend = {}
            val fresh = session(newDid).openSharedSpace(A, BOARD).records(setOf(RUN))
            assertFailsWith<CancellationException> { waiting.await() }
            assertFailsWith<CancellationException> { board.records(setOf(RUN)) }
            assertTrue(page.records.isEmpty() && page.visibleRecords.isEmpty())
            assertNull(page.next())
            assertEquals(2, fresh.records.size)
        }
        beforeSend = { throw CancellationException() }
        assertFailsWith<CancellationException> { session().openSharedSpace(A, BOARD).records(setOf(RUN)) }
        Unit
    }

    @Test fun friendAndModeratedGroupExamples() = fixture {
        val s = session()
        val friend = friendFeed(s, A, BOARD)
        assertEquals(A, friend.records.single().authorDid)
        assertEquals(4, calls.size)
        calls.clear()
        recordPage = { _, _, collection, _ -> if (collection == LABEL) rows() else rows(row("same")) }
        assertEquals(2, clubFeed(s, A, BOARD).visibleRecords.size)
        assertEquals(16, calls.size)
        calls.clear()
        fun label(uri: String) = row("label", LABEL).apply {
            getJSONObject("value").put("val", "!takedown").put("uri", uri)
        }
        recordPage = { did, space, collection, _ ->
            when {
                collection != LABEL -> rows(row("hide"), row("show"))
                did != A -> error("Wrong label source")
                "org.atgrp.members" in space -> rows(label("at://$C"))
                else -> rows(label("$space/$B/$RUN/hide"))
            }
        }
        val page = clubFeed(s, A, BOARD)
        assertEquals("show", page.visibleRecords.single().rkey)
        assertFalse("resolve $C" in calls)
        assertEquals(14, calls.size)
        calls.clear()
        recordPage = { _, _, _, _ -> throw VibeError(403, "Denied") }
        val unavailable = clubFeed(s, A, BOARD)
        assertEquals(LibraryStatus.UNAVAILABLE, unavailable.status)
        assertTrue(unavailable.visibleRecords.isEmpty())
        assertFalse("writers" in calls)
    }
}
