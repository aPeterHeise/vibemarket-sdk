package de.pheise.vibemarket

import java.net.URLEncoder
import java.time.Instant
import org.json.JSONObject

enum class Access { READ, EDIT, PUBLISH }

data class Review(
    val operator: String, val purpose: String, val did: String,
    val destination: String, val collection: String, val action: String, val preview: String
)

private const val prefix = "de.pheise.vibemarket.vault."
private const val policy = "com.atproto.personalspace.policy"
private const val typeKey = "\$type"
private val kinds = Category.entries.associate { it.name.lowercase() to it.collection } +
    ("friend" to "de.pheise.vibemarket.friend")

/** Bind to one signed OAuth session. Close on sign-out or account switch. */
class Vault(
    private val did: String, private val kind: String, private val access: Access,
    private val operator: String, private val purpose: String, grantedScope: String,
    private val transport: Transport, private val review: suspend (Review) -> Boolean
) : AutoCloseable {
    companion object {
        @JvmStatic fun scope(kind: String, access: Access): String {
            val collection = kinds.getValue(kind)
            if (access == Access.PUBLISH) {
                require(kind !in listOf("friend", "dating"))
                return "atproto repo:$collection?action=create"
            }
            return "atproto space:$prefix$kind?skey=self&collection=$collection&action=read_self" +
                if (access == Access.EDIT) "&action=create&action=delete&manage=create" else ""
        }
    }

    init {
        require(operator.isNotBlank() && purpose.isNotBlank())
        require(did.matches(Regex("did:[a-z0-9]+:[A-Za-z0-9._:%-]+")))
        val expected = scope(kind, access)
        val resolved = expected.replace("?skey=", "?authority=$did&skey=")
        require(listOf(expected, resolved).any { it.split(" ").sorted() == grantedScope.split(" ").sorted() }) {
            "Scope mismatch"
        }
    }
    val space = "at:space/$did/$prefix$kind/self"
    private val collection = kinds.getValue(kind)
    @Volatile private var closed = false
    override fun close() { closed = true }

    private suspend fun approve(action: String, preview: String) {
        check(!closed)
        require(when (action) {
            "publish" -> access == Access.PUBLISH
            "read" -> access != Access.PUBLISH
            else -> access == Access.EDIT
        })
        val target = if (action == "publish") "public" else space
        if (!review(Review(operator, purpose, did, target, collection, action, preview)))
            throw VibeError(403, "Declined")
    }
    private suspend fun call(method: String, body: JSONObject? = null): JSONObject {
        check(!closed)
        val result = transport.send("/xrpc/com.atproto.$method", body)
        check(!closed)
        return result
    }
    private fun encode(value: String) = URLEncoder.encode(value, "UTF-8")
    private suspend fun verify() {
        val info = call("space.getSpace?space=" + encode(space))
        check(info.getString("space") == space && info.getJSONObject("policy").getString(typeKey) == policy)
    }
    suspend fun create(): String {
        val body = JSONObject().put("spaceType", prefix + kind).put("skey", "self")
            .put("policy", JSONObject().put(typeKey, policy))
        approve("createSpace", body.toString())
        check(call("space.createSpace", body).getString("space") == space)
        return space
    }
    suspend fun list(cursor: String? = null): JSONObject {
        approve("read", "All own records in this Space")
        verify()
        return call("space.listRecords?space=" + encode(space) + "&repo=" + encode(did) +
            "&collection=" + collection + (cursor?.let { "&cursor=" + encode(it) } ?: ""))
    }
    private fun target() = JSONObject().put("repo", did).put("collection", collection)
    private suspend fun write(record: JSONObject, publish: Boolean): JSONObject {
        require(record.getString(typeKey) == collection)
        val body = target().put("record", record)
        if (!publish) body.put("space", space)
        approve(if (publish) "publish" else "save", body.toString())
        if (!publish) verify()
        return call(if (publish) "repo.createRecord" else "space.createRecord", body)
    }
    suspend fun save(activity: Activity) = write(activity.encode(), false)
    suspend fun publish(activity: Activity) = write(activity.encode(), true)
    suspend fun saveContact(subject: String): JSONObject {
        require(kind == "friend" && subject.matches(Regex("did:[a-z0-9]+:[A-Za-z0-9._:%-]+")))
        return write(JSONObject().put(typeKey, collection).put("subject", subject)
            .put("createdAt", Instant.now().toString()), false)
    }
    suspend fun remove(rkey: String): JSONObject {
        require(rkey.matches(Regex("[a-zA-Z0-9._~:-]{1,512}")) && rkey !in listOf(".", ".."))
        val body = target().put("space", space).put("rkey", rkey)
        approve("remove", body.toString())
        verify()
        return call("space.deleteRecord", body)
    }
}
