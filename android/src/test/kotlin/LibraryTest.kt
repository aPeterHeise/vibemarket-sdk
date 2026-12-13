package de.pheise.vibemarket

import kotlin.test.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.json.JSONObject

class LibraryTest {
    private val did = "did:plc:signed"
    private val space = """{"space":"at:space/$did/de.pheise.vibemarket.personal/self","policy":{"${'$'}type":"com.atproto.personalspace.policy"}}"""

    @Test fun lazyPages() = runBlocking {
        val reads = mutableListOf<String>()
        val sdk = VibeMarket(did) { path, body ->
            assertNull(body)
            if (path.contains("getSpace")) return@VibeMarket JSONObject(space)
            reads.add(path)
            val second = path.contains("cursor=")
            if (second) assertTrue(path.contains("cursor=a%2Bb%26%3D%25"))
            val rows = when {
                path.contains("membership") -> """{"value":{"community":"at://club"}}"""
                path.contains("friend") -> """{"value":{"subject":"did:plc:mira"}}"""
                second -> """{"uri":"at://$did/space.for-my.activity/a","value":{"distance":"5000"}},{"rkey":"b","value":{"distance":"5000"}}"""
                else -> """{"rkey":"a","value":{"distance":"5000"}}"""
            }
            JSONObject("""{"records":[$rows],"cursor":"a+b&=%"}""")
        }
        val library = sdk.openLibrary(Category.RUNNING)
        assertEquals(did, library.did)
        assertEquals(3, reads.size)
        assertEquals("a", library.activities.records.single().identity)
        val more = library.activities.next()!!
        assertEquals(4, reads.size)
        assertEquals("b", more.records.single().identity)
        assertEquals(LibraryStatus.PARTIAL, more.status)
        assertNull(more.next())
        for (page in listOf(library.memberships, library.friends)) {
            assertEquals(LibraryStatus.OK, page.status)
            assertTrue(page.hasMore)
            assertTrue(page.next()!!.records.isEmpty())
        }
        assertEquals(6, reads.size)
    }

    @Test fun statusAndCancellation() = runBlocking {
        for ((failure, status) in listOf(
            VibeError(401, "Auth") to LibraryStatus.DENIED,
            VibeError(403, "Denied") to LibraryStatus.DENIED,
            VibeError(400, "SpaceNotFound") to LibraryStatus.MISSING_SPACE,
            VibeError(404, "UnknownMethod") to LibraryStatus.UNAVAILABLE
        )) {
            val library = VibeMarket(did) { path, body ->
                assertNull(body)
                if (path.contains("getSpace")) throw failure
                JSONObject("""{"records":[]}""")
            }.openLibrary(Category.RUNNING)
            assertEquals(LibraryStatus.OK, library.memberships.status)
            assertEquals(status, library.friends.status)
            assertEquals(status, library.activities.status)
        }
        assertFailsWith<CancellationException> {
            VibeMarket(did) { _, _ -> throw CancellationException() }.openLibrary(Category.RUNNING)
        }
        Unit
    }
}
