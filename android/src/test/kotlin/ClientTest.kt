package de.pheise.vibemarket

import kotlin.test.*
import kotlinx.coroutines.runBlocking
import java.time.LocalDate
import org.json.JSONObject

class ClientTest {
    @Test fun privacyAndWireFormat() = runBlocking {
        val calls = mutableListOf<String>()
        val did = "did:plc:abc"
        val sdk = VibeMarket(did) { path, body ->
            calls.add(path)
            if (path.contains("getSpace")) JSONObject().put("space","at:space/$did/de.pheise.vibemarket.personal/self")
                .put("policy",JSONObject().put("\$type","com.atproto.personalspace.policy"))
            else body ?: JSONObject()
        }
        val run = Activity.Run(5000,1500,LocalDate.parse("2026-06-30"))
        assertEquals("5000", sdk.save(run).getJSONObject("record").getString("distance"))
        assertTrue(calls.last().endsWith("space.createRecord"))
        sdk.friends("a&b")
        assertTrue(calls.last().contains("cursor=a%26b"))
        assertFails { sdk.publish(Activity.DateProfile("hi","music")) }
        assertTrue(calls.none { it.contains("repo.") })
        assertEquals("space.for-my.activity",sdk.publish(run).getString("collection"))
        assertEquals("running",sdk.publishSpace("Isar", Category.RUNNING).getJSONObject("record").getString("category"))
    }
}
