package de.pheise.vibemarket

import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import kotlin.test.*
import org.json.JSONObject

class VaultTest {
    @Test fun approvals() = runBlocking {
        var count = 0
        val grant = Vault.scope("running", Access.EDIT)
        val did = "did:plc:a"
        val send = Transport { path, body ->
            count++
            if (body != null) body else JSONObject().put("space","at:space/$did/de.pheise.vibemarket.vault.running/self")
                .put("policy",JSONObject().put("\$type","com.atproto.personalspace.policy"))
        }
        fun client(scope: String, allow: Boolean) = Vault(did,"running",Access.EDIT,"Test","Training log",scope,send) { allow }
        assertFails { client(grant+" repo:other",true) }
        assertFails { Vault.scope("dating",Access.PUBLISH) }
        assertFails { client(grant,false).list() }
        assertFails { client(grant.replace("?skey=", "?authority=did:plc:b&skey="),true) }
        val vault = client(grant.replace("?skey=", "?authority=$did&skey="),true)
        val run = Activity.Run(5000, 1500, LocalDate.parse("2026-06-30"))
        assertFails { vault.publish(run) }
        assertEquals(0,count)
        assertEquals(vault.space,vault.save(run).getString("space"))
        vault.close()
        assertFails { vault.list() }
        assertEquals(2,count)
    }
}
