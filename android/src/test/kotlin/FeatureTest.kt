package de.pheise.vibemarket

import kotlinx.coroutines.runBlocking
import kotlin.test.*
import org.json.JSONObject

class FeatureTest {
    @Test fun managed() = runBlocking {
        val id = "a".repeat(43)
        val send = Transport { path, body ->
            assertEquals("/vibe/features", path)
            assertEquals(1, body!!.getInt("v"))
            JSONObject().put("v",1).put("did","did:plc:a").put("id",id)
                .put("expiresAt",123L).put("status",if (body.getString("action")=="request") "pending" else "declined")
        }
        assertFails { FeatureClient("did:plc:a","atproto space:*",send) }
        val client = FeatureClient("did:plc:a","atproto",send)
        assertEquals(id,client.request("runs.import").getString("id"))
        assertEquals("declined",client.redeem(id).getString("status"))
        client.close()
        assertFails { client.deletions() }
        Unit
    }
}
