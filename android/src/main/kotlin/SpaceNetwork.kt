package de.pheise.vibemarket

import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.json.JSONObject
import java.net.URI
import java.net.URLEncoder
import java.time.Instant

private val plc = Regex("did:plc:[a-z2-7]{24}")
private val domain = Regex("([a-zA-Z0-9](?:[a-zA-Z0-9-]{0,61}[a-zA-Z0-9])?\\.)+[a-zA-Z](?:[a-zA-Z0-9-]{0,61}[a-zA-Z0-9])?")
private val segment = Regex("[a-zA-Z0-9](?:[a-zA-Z0-9-]{0,61}[a-zA-Z0-9])?")

internal fun validDid(did: String) = plc.matches(did) || (did.startsWith("did:web:") &&
    did.length <= 261 && domain.matches(did.removePrefix("did:web:")) &&
    did.substringAfterLast('.').lowercase() !in setOf("arpa", "local", "localhost", "internal", "onion", "alt", "invalid"))

internal fun validNsid(id: String): Boolean {
    val parts = id.split('.')
    return id.length <= 317 && parts.size >= 3 && parts.all(segment::matches) &&
        !id.first().isDigit() && parts.last().matches(Regex("[a-zA-Z][a-zA-Z0-9]*"))
}

internal fun validKey(id: String) = id != "." && id != ".." && id.matches(Regex("[a-zA-Z0-9._~:-]{1,512}"))

internal fun origin(value: String): String {
    val url = URI(value)
    require(url.scheme == "https" && url.host != null && url.rawUserInfo == null &&
        url.rawQuery == null && url.rawFragment == null && url.rawPath in listOf("", "/") &&
        url.port in -1..65535 && url.port != 0)
    return "https://" + url.host.lowercase() + if (url.port in listOf(-1, 443)) "" else ":" + url.port
}

internal typealias SpaceRequest = suspend (String, Map<String, String>, JSONObject?) -> JSONObject

internal class SpaceNetwork(trustedOrigins: Set<String>, private val send: SpaceRequest) {
    private val trusted = trustedOrigins.map(::origin).toSet()

    private fun trustedOrigin(value: String) = origin(value).also {
        if (it !in trusted) throw UntrustedOrigin()
    }

    internal suspend fun resolve(did: String): String {
        require(validDid(did))
        val url = if (plc.matches(did)) "https://plc.directory/$did"
            else trustedOrigin("https://" + did.removePrefix("did:web:")) + "/.well-known/did.json"
        val doc = send(url, emptyMap(), null)
        require(doc.opt("id") == did)
        val services = doc.getJSONArray("service")
        val pds = (0 until services.length()).mapNotNull { services.optJSONObject(it) }.single {
            it.opt("id") == "#atproto_pds" || it.opt("id") == "$did#atproto_pds"
        }
        require(pds.opt("type") == "AtprotoPersonalDataServer")
        return trustedOrigin(pds.getString("serviceEndpoint"))
    }

    suspend fun grant(host: String, authority: String, space: String, delegation: String?): SpaceAccess {
        val proof = withContext(Dispatchers.Default) { SpaceProof() }
        val body = JSONObject().put("space", space).put("credentialKey", proof.did)
            .put("delegationToken", delegation)
        val token = send("$host/xrpc/com.atproto.space.authorizeSpaceSync", emptyMap(), body)
            .getString("credential")
        val grant = spaceClaims(token, "credential", authority, space)
        require(grant.getJSONObject("cnf").opt("kid") == proof.did)
        return SpaceAccess(this, authority, space, host, token, proof, grant.getLong("exp"))
    }

    suspend fun get(url: String, headers: Map<String, String>) = send(url, headers, null)
}

internal class UntrustedOrigin : Exception()

/** One instance per signed login. Network requests outside the personal PDS never use Transport. */
class SharedSpaceSession internal constructor(
    internal val sdk: VibeMarket,
    trustedOrigins: Set<String>,
    private val send: SpaceRequest = { url, headers, body -> sendJson(url, headers, body) }
) : AutoCloseable {
    internal val network = SpaceNetwork(trustedOrigins, ::request)
    private val permits = Semaphore(4)
    private val active = mutableSetOf<Job>()
    @Volatile internal var closed = false
        private set

    fun openSharedSpace(authorityDid: String, spaceType: String, key: String = "self"): SharedSpace {
        checkOpen()
        require(validDid(authorityDid) && validNsid(spaceType) && validKey(key))
        return SharedSpace(this, authorityDid, "at:space/$authorityDid/$spaceType/$key")
    }

    override fun close() {
        val tasks = synchronized(active) {
            closed = true
            active.toList()
        }
        tasks.forEach { it.cancel() }
    }

    internal fun checkOpen() {
        if (closed) throw CancellationException("Shared Space session ended")
    }

    internal suspend fun <T> bound(read: suspend () -> T): T = coroutineScope {
        val job = currentCoroutineContext().job
        synchronized(active) {
            checkOpen()
            active.add(job)
        }
        try {
            ensureActive()
            read().also { ensureActive(); checkOpen() }
        } finally {
            synchronized(active) { active.remove(job) }
        }
    }

    internal suspend fun request(url: String, headers: Map<String, String>, body: JSONObject? = null) =
        permits.withPermit {
            currentCoroutineContext().ensureActive()
            checkOpen()
            send(url, headers, body)
        }

    internal suspend fun authorize(space: SharedSpace, pinnedHost: String? = null): SpaceAccess {
        val host = network.resolve(space.authorityDid)
        if (pinnedHost != null && host != pinnedHost) throw UntrustedOrigin()
        val delegation = permits.withPermit {
            currentCoroutineContext().ensureActive()
            checkOpen()
            sdk.delegation(space.uri)
        }
        val claims = spaceClaims(delegation, "delegation", sdk.did, space.uri)
        require(claims.opt("aud") == space.authorityDid + "#atproto_pds")
        return network.grant(host, space.authorityDid, space.uri, delegation)
    }
}

internal class SpaceAccess(
    private val network: SpaceNetwork,
    private val authority: String,
    private val space: String,
    private val authorityHost: String,
    private val credential: String,
    private val proof: SpaceProof,
    private val expires: Long
) {
    private suspend fun read(host: String, audience: String, method: String, cursor: String?, repo: String? = null,
                             collection: String? = null): JSONObject {
        val params = mapOf("space" to space, "limit" to "100", "repo" to repo,
            "collection" to collection, "cursor" to cursor)
        val query = params.filterValues { it != null }.entries.joinToString("&") {
            it.key + "=" + URLEncoder.encode(it.value, "UTF-8")
        }
        check(Instant.now().epochSecond < expires)
        return network.get("$host/xrpc/com.atproto.space.$method?$query", proof.headers(credential, audience))
    }

    suspend fun records(did: String, collection: String?, cursor: String?): JSONObject {
        val host = if (did == authority) authorityHost else network.resolve(did)
        return read(host, did, "listRecords", cursor, did, collection)
    }

    // Keep only requested keys, even when a host returns the entire group roster.
    // A conflicting duplicate or incomplete lookup cannot establish access or privacy.
    suspend fun authorityValues(keys: Map<String, String>): Map<String, JSONObject> {
        val fields = mutableMapOf<String, JSONObject>()
        val seen = mutableSetOf<String>()
        var cursor: String? = null
        do {
            currentCoroutineContext().ensureActive()
            val page = records(authority, keys.keys.singleOrNull(), cursor)
            val rows = page.getJSONArray("records")
            require(rows.length() <= 100)
            for (i in 0 until rows.length()) {
                val row = rows.getJSONObject(i)
                val type = row.get("collection") as String
                val rkey = keys[type] ?: continue
                require(row.opt("rkey") is String)
                if (row.opt("rkey") != rkey) continue
                require(type !in fields)
                require(!row.has("repo") || row.opt("repo") == authority)
                require(!row.has("space") || row.opt("space") == space)
                require(!row.has("uri") || row.opt("uri") == "$space/$authority/$type/$rkey")
                val value = row.getJSONObject("value")
                require(value.opt("\$type") == type)
                fields[type] = value
            }
            cursor = page.cursor()
            if (cursor != null && (!seen.add(cursor) || seen.size >= 100))
                throw IncompleteSource(LibraryStatus.PARTIAL)
        } while (cursor != null)

        return fields
    }

    // Consume metadata through the last page before contacting writers. A later removal wins.
    suspend fun writers(): Set<String> {
        val writers = linkedSetOf<String>()
        val seen = mutableSetOf<String>()
        var cursor: String? = null
        repeat(100) {
            val response = read(authorityHost, authority, "listWriters", cursor)
            val rows = response.getJSONArray("repos")
            require(rows.length() <= 100)
            for (i in 0 until rows.length()) {
                val row = rows.getJSONObject(i)
                val did = row.get("repo") as String
                // Leave unsupported DID methods to fail independently during resolution.
                if (!did.startsWith("did:") || did.length > 2048) throw IncompleteWriters()
                when (row.opt("\$type")) {
                    "com.atproto.space.defs#repoWrite" -> {
                        require(row.getString("repoRev").isNotBlank())
                        writers.add(did)
                    }
                    "com.atproto.space.defs#repoRemoved" -> writers.remove(did)
                    else -> throw IncompleteWriters()
                }
            }
            cursor = response.cursor() ?: return writers
            if (!seen.add(cursor)) throw IncompleteWriters()
        }
        throw IncompleteWriters()
    }
}

internal class IncompleteWriters : Exception()

internal fun JSONObject.cursor(): String? {
    if (!has("cursor") || isNull("cursor")) return null
    return (get("cursor") as String).takeIf { it.isNotEmpty() }
}
