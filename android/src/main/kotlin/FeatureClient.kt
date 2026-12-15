package de.pheise.vibemarket

import org.json.JSONObject

/** Use one signed Vibe ID transport per identity. Close on sign-out. */
class FeatureClient(private val did: String, grantedScope: String, private val send: Transport) : AutoCloseable {
    companion object {
        const val PRIVACY_CENTER = "https://vibemarket.pheise.de/account#connections"
    }
    init {
        require(grantedScope == "atproto" && did.matches(Regex("did:[a-z0-9]+:[A-Za-z0-9._:%-]+")))
    }
    @Volatile private var closed = false
    override fun close() { closed = true }
    private fun ticket(id: String) = id.also { require(it.matches(Regex("[A-Za-z0-9_-]{43}"))) }
    private suspend fun call(action: String, body: JSONObject = JSONObject()): JSONObject {
        check(!closed)
        val data = send.send("/vibe/features", body.put("action", action).put("v", 1))
        check(!closed && data.get("v") == 1 && data.getString("did") == did)
        return data
    }
    suspend fun request(feature: String, version: Int = 1): JSONObject {
        require(feature.matches(Regex("[a-z][a-z0-9.-]{0,62}")) && version > 0)
        val data = call("request", JSONObject().put("feature", feature).put("version", version))
        check(data.getString("status") == "pending" && data.getLong("expiresAt") > 0)
        ticket(data.getString("id"))
        return data
    }
    suspend fun redeem(id: String): JSONObject {
        val data = call("redeem", JSONObject().put("id", ticket(id)))
        when (data.getString("status")) {
            "pending", "declined" -> return JSONObject().put("status", data.getString("status"))
            "completed" -> check(data.getString("id") == id && data.getJSONArray("items").length() > 0)
            else -> error("Invalid transfer")
        }
        return data
    }
    suspend fun deletions(): List<String> {
        val ids = call("deletions").getJSONArray("ids")
        return List(ids.length()) { ticket(ids.getString(it)) }
    }
    suspend fun confirmDeletion(id: String) {
        check(call("confirmDeletion", JSONObject().put("id", ticket(id))).getString("status") == "confirmed")
    }
}
