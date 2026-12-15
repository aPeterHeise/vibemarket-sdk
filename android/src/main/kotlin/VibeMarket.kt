package de.pheise.vibemarket

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URLEncoder
import java.time.Instant
import java.time.LocalDate

private const val NS = "de.pheise.vibemarket."
private const val PERSONAL = NS + "personal"
private const val POLICY = "com.atproto.personalspace.policy"
private const val FOLLOW = "app.bsky.graph.follow"
private const val TYPE = "\$type"

private fun text(s: String) = s.trim().also { require(it.isNotBlank() && it.toByteArray().size <= 300) }
private fun positive(n: Int) = n.also { require(it > 0) }
private fun account(s: String) = s.also { require(it.matches(Regex("did:[a-z0-9]+:[A-Za-z0-9._:%-]+"))) }
private fun record(type: String) = JSONObject().put(TYPE, type).put("createdAt", Instant.now().toString())

enum class Category(val collection: String) {
    RUNNING("space.for-my.activity"), DATING(NS+"dating"), MEETUP(NS+"meetup"),
    GAMING(NS+"gaming"), LEARNING(NS+"learning"), MUSIC(NS+"music"),
    SECONDHAND(NS+"secondhand"), PHOTOGRAPHY(NS+"photography"), FOOTBALL(NS+"football")
}
sealed class Activity(val kind: Category) {
    data class Run(val meters: Int, val seconds: Int, val day: LocalDate): Activity(Category.RUNNING)
    data class DateProfile(val introduction: String, val interest: String): Activity(Category.DATING)
    data class Meetup(val title: String, val startsAt: Instant): Activity(Category.MEETUP)
    data class Game(val game: String, val mode: String): Activity(Category.GAMING)
    data class Lesson(val topic: String, val minutes: Int): Activity(Category.LEARNING)
    data class Song(val artist: String, val track: String): Activity(Category.MUSIC)

    data class Listing(val item: String, val condition: String, val euroCents: Int): Activity(Category.SECONDHAND)
    data class PhotoChallenge(val theme: String, val prompt: String): Activity(Category.PHOTOGRAPHY)
    data class TeamFollow(val team: String, val competition: String): Activity(Category.FOOTBALL)

    fun encode(): JSONObject = record(kind.collection).apply {
        when (val item = this@Activity) {
            is Run -> {
                put("sport", "run")
                put("startedAt", item.day.toString()+"T12:00:00.000Z")
                put("startedAtPrecision", "day")
                put("distance", positive(item.meters).toString())
                put("movingTime", positive(item.seconds))
            }
            is DateProfile -> put("introduction", text(item.introduction)).put("interest", text(item.interest))
            is Meetup -> put("title", text(item.title)).put("startsAt", item.startsAt.toString())
            is Game -> put("game", text(item.game)).put("mode", text(item.mode))
            is Lesson -> put("topic", text(item.topic)).put("minutes", positive(item.minutes))
            is Listing -> {
                require(item.euroCents >= 0)
                put("item", text(item.item)).put("condition", text(item.condition)).put("euroCents", item.euroCents)
            }
            is PhotoChallenge -> put("theme", text(item.theme)).put("prompt", text(item.prompt))
            is TeamFollow -> put("team", text(item.team)).put("competition", text(item.competition))
            is Song -> put("artist", text(item.artist)).put("track", text(item.track))
        }
    }
}

class VibeError(val status: Int, val code: String): Exception("VibeMarket: $code ($status)")

/** Bind this to an OAuth client's signed PDS request. A null body means GET, otherwise POST. */
fun interface Transport {
    suspend fun send(path: String, body: JSONObject?): JSONObject
}

private fun http(origin: String, token: String? = null) = Transport { path, body ->
    val headers = if (token == null) emptyMap() else mapOf("Authorization" to "Bearer $token")
    sendJson(origin + path, headers, body, Int.MAX_VALUE)
}

// Shared reads contact several hosts. Bound the decoded JSON before parsing it on mobile.
private fun InputStream.jsonText(limit: Int) = bufferedReader(Charsets.UTF_8).use { input ->
    val result = StringBuilder()
    val buffer = CharArray(8192)
    while (true) {
        val count = input.read(buffer)
        if (count < 0) break
        check(count <= limit - result.length) { "Response too large" }
        result.append(buffer, 0, count)
    }
    result.toString()
}

internal suspend fun sendJson(url: String, headers: Map<String, String>, body: JSONObject?, limit: Int = 4_194_304) =
    withContext(Dispatchers.IO) {
        val conn = URI(url).toURL().openConnection() as HttpURLConnection
        try {
            conn.instanceFollowRedirects = false
            conn.connectTimeout = 15000
            conn.readTimeout = 20000
            conn.useCaches = false
            headers.forEach { (name, value) -> conn.setRequestProperty(name, value) }
            if (body != null) {
                conn.requestMethod = "POST"
                conn.doOutput = true
                conn.setRequestProperty("Content-Type","application/json")
                conn.outputStream.use { it.write(body.toString().toByteArray()) }
            }
            val status = conn.responseCode
            if (status !in 200..299) {
                val error = runCatching { conn.errorStream?.jsonText(minOf(limit, 65536)) }.getOrNull()
                throw VibeError(status, runCatching { JSONObject(error ?: "{}").getString("error") }.getOrDefault("RequestFailed"))
            }
            val json = conn.inputStream.jsonText(limit)
            val emptyAllowed = url.endsWith("/org.atgrp.cancelJoinRequest") || url.endsWith("/org.atgrp.leaveGroup")
            if (emptyAllowed && body != null && json.isBlank()) JSONObject() else JSONObject(json)
        } finally { conn.disconnect() }
    }

class VibeMarket(val did: String, private val transport: Transport) {
    init { account(did) }
    companion object {
        /** App passwords are for development and public data only. */
        suspend fun login(pds: String, identifier: String, appPassword: String): VibeMarket {
            val url = URI(pds)
            require(url.scheme == "https" && url.host != null && url.userInfo == null &&
                url.path in listOf("", "/") && url.query == null && url.fragment == null)
            val origin = pds.trimEnd('/')
            val result = http(origin).send("/xrpc/com.atproto.server.createSession",
                JSONObject().put("identifier",identifier).put("password",appPassword))
            return VibeMarket(result.getString("did"), http(origin, result.getString("accessJwt")))
        }
    }

    val privateSpace get() = "at:space/$did/$PERSONAL/self"
    internal suspend fun post(method: String, data: JSONObject) = transport.send("/xrpc/com.atproto.$method",data)
    internal suspend fun get(method: String, data: JSONObject): JSONObject {
        val query = data.keys().asSequence().joinToString("&") { it+"="+URLEncoder.encode(data.getString(it),"UTF-8") }
        return transport.send("/xrpc/com.atproto.$method?$query",null)
    }

    suspend fun createPrivateSpace(): String {
        val reply = post("space.createSpace", JSONObject().put("spaceType",PERSONAL).put("skey","self")
            .put("policy",JSONObject().put(TYPE,POLICY)))
        check(reply.getString("space") == privateSpace)
        return privateSpace
    }

    private suspend fun target(personal: Boolean): JSONObject {
        val data = JSONObject()
        if (personal) {
            data.put("space",privateSpace)
            val info = get("space.getSpace",data)
            check(info.getString("space")==privateSpace && info.getJSONObject("policy").getString(TYPE)==POLICY) {
                "Expected a personal space"
            }
        }
        return data.put("repo",did)
    }

    private suspend fun create(value: JSONObject, personal: Boolean = false) =
        post(if (personal) "space.createRecord" else "repo.createRecord",
            target(personal).put("collection",value.getString(TYPE)).put("record",value))

    private suspend fun list(collection: String, cursor: String?, personal: Boolean = false) =
        get(if (personal) "space.listRecords" else "repo.listRecords",
            target(personal).put("collection",collection).put("cursor",cursor))

    private suspend fun delete(collection: String, key: String, personal: Boolean = false): JSONObject {
        require(key.matches(Regex("[a-zA-Z0-9._~:-]{1,512}")) && key != "." && key != "..")
        return post(if (personal) "space.deleteRecord" else "repo.deleteRecord",
            target(personal).put("collection",collection).put("rkey",key))
    }

    suspend fun declareGroup(): JSONObject {
        val collection = "org.atgrp.declaration"
        return post("repo.putRecord",JSONObject().put("repo",did).put("collection",collection)
            .put("rkey","self").put("record",JSONObject().put(TYPE,collection)))
    }
    suspend fun createPublicBoard(): String {
        val grants = org.json.JSONArray()
        for (role in listOf("admin","member")) {
            grants.put(JSONObject().put("role",role).put("read",true).put("write",true))
        }
        val policy = JSONObject().put(TYPE,"org.atgrp.policy").put("publicRead",true).put("grants",grants)
        return post("space.createSpace",JSONObject().put("spaceType",NS+"board")
            .put("skey","self").put("policy",policy)).getString("space")
    }
    suspend fun publishToBoard(group: String, activity: Activity): JSONObject {
        require(activity.kind != Category.DATING)
        val space = "at:space/"+account(group)+"/"+NS+"board/self"
        return post("space.createRecord",JSONObject().put("repo",did).put("space",space)
            .put("collection",activity.kind.collection).put("record",activity.encode()))
    }
    suspend fun publishSpace(name: String, category: Category) =
        create(record(NS+"community").put("name",text(name)).put("category",category.name.lowercase()))
    suspend fun join(community: String): JSONObject {
        require(community.matches(Regex("at://did:[a-zA-Z0-9._:%-]+/de[.]pheise[.]vibemarket[.]community/[a-zA-Z0-9._~:-]+")))
        return create(record(NS+"membership").put("community",community))
    }
    suspend fun leave(key: String) = delete(NS+"membership",key)
    suspend fun spaces(cursor: String? = null) = list(NS+"community",cursor)
    suspend fun memberships(cursor: String? = null) = list(NS+"membership",cursor)
    suspend fun follow(subject: String) = create(record(FOLLOW).put("subject",account(subject)))
    suspend fun follows(cursor: String? = null) = list(FOLLOW,cursor)
    suspend fun unfollow(key: String) = delete(FOLLOW,key)
    suspend fun addFriend(subject: String) = create(record(NS+"friend").put("subject",account(subject)),true)
    suspend fun friends(cursor: String? = null) = list(NS+"friend",cursor,true)
    suspend fun removeFriend(key: String) = delete(NS+"friend",key,true)
    suspend fun save(activity: Activity) = create(activity.encode(),true)
    suspend fun publish(activity: Activity): JSONObject {
        require(activity.kind != Category.DATING) { "Dating records are private" }
        return create(activity.encode())
    }
    suspend fun activities(category: Category, cursor: String? = null) = list(category.collection,cursor,true)
    suspend fun published(category: Category, cursor: String? = null) = list(category.collection,cursor)
    private suspend fun directory(index: String, method: String, params: Map<String,String>): JSONObject {
        val url = URI(index)
        require(url.scheme == "https" && url.host != null && url.userInfo == null &&
            url.path in listOf("", "/") && url.query == null && url.fragment == null)
        val query = params.entries.joinToString("&") { it.key + "=" + URLEncoder.encode(it.value, "UTF-8") }
        return http(index.trimEnd('/')).send("/xrpc/$method?$query", null)
    }

    suspend fun searchPeople(query: String, cursor: String? = null, index: String = Providers.PUBLIC_INDEX): JSONObject {
        val params = mutableMapOf("q" to text(query), "limit" to "25")
        if (!cursor.isNullOrEmpty()) params["cursor"] = cursor
        val page = directory(index, "app.bsky.actor.searchActors", params)
        val actors = page.getJSONArray("actors")
        for (i in 0 until actors.length()) account(actors.getJSONObject(i).getString("did"))
        return page
    }

    suspend fun resolveHandle(handle: String, index: String = Providers.PUBLIC_INDEX): String {
        val clean = text(handle).removePrefix("@").lowercase()
        require(clean.matches(Regex("([a-z0-9-]+[.])+[a-z][a-z0-9-]*")))
        return account(directory(index, "com.atproto.identity.resolveHandle", mapOf("handle" to clean)).getString("did"))
    }

    private suspend fun scan(read: suspend (String?) -> JSONObject, match: ((JSONObject)->Boolean)? = null): JSONObject? {
        var cursor: String? = null
        var count = 0
        val seen = mutableSetOf<String>()
        for (i in 1..100) {
            val page = read(cursor)
            val rows = page.getJSONArray("records")
            if (match != null) for (j in 0 until rows.length()) {
                val row = rows.getJSONObject(j)
                if (match(row.getJSONObject("value"))) return row
            }
            count += rows.length()
            cursor = if (page.isNull("cursor")) null else page.getString("cursor")
            if (cursor.isNullOrEmpty()) return if (match == null) JSONObject().put("status","ok").put("count",count) else null
            if (!seen.add(cursor)) break
        }
        check(match == null) { "Incomplete lookup" }
        return JSONObject().put("status","partial").put("count",count)
    }

    suspend fun findFriend(subject: String): JSONObject? {
        account(subject)
        return scan(::friends) { it.getString("subject") == subject }
    }
    suspend fun findMembership(uri: String) = scan(::memberships) { it.getString("community") == uri }
    suspend fun addFriendOnce(subject: String): JSONObject? {
        require(subject != did)
        return if (findFriend(subject) == null) addFriend(subject) else null
    }
    suspend fun joinOnce(uri: String) = if (findMembership(uri) == null) join(uri) else null

    private suspend fun report(read: suspend (String?) -> JSONObject): JSONObject = try {
        requireNotNull(scan(read))
    } catch (e: Exception) {
        if (e is kotlinx.coroutines.CancellationException) throw e
        val denied = e is VibeError && e.status in listOf(401,403)
        JSONObject().put("count",0).put("status", if (denied) "denied" else "unavailable")
    }
    /** Create once per OAuth session. Close before changing accounts, even for the same DID. */
    fun sharedSpaces(trustedOrigins: Set<String>) = SharedSpaceSession(this, trustedOrigins)

    internal suspend fun delegation(space: String) =
        get("space.getDelegationToken", JSONObject().put("space", space)).getString("token")

    @Deprecated("Mixed library. Use dedicated Vaults and request memberships separately.")
    suspend fun openLibrary(category: Category) = PersonalLibrary(
        did,
        libraryPage(::memberships, "community"),
        libraryPage(::friends, "subject"),
        libraryPage({ activities(category, it) })
    )

    suspend fun portability(category: Category) = JSONObject().put("did",did)
        .put("friends", report(::friends)).put("memberships", report(::memberships))
        .put("activities", report { activities(category,it) })
}

object Providers {
    const val PUBLIC_INDEX = "https://public.api.bsky.app"
    const val EUROSKY = "https://eurosky.social"
    const val VIBE = "https://id.vibemarket.pheise.de"
    const val BLUESKY = "https://bsky.social"
    const val GRAIN = "https://groups.grain.social"
    const val ATMOSYNTH = "https://groups.atmosynth.at"
    @Deprecated("Grants the entire mixed library. Use Vault.scope.")
    const val PRIVATE_SCOPE = "space:de.pheise.vibemarket.personal?manage=create&collection=space.for-my.activity&collection=de.pheise.vibemarket.friend&collection=de.pheise.vibemarket.dating&collection=de.pheise.vibemarket.meetup&collection=de.pheise.vibemarket.music&collection=de.pheise.vibemarket.gaming&collection=de.pheise.vibemarket.learning&collection=de.pheise.vibemarket.secondhand&collection=de.pheise.vibemarket.photography&collection=de.pheise.vibemarket.football"
    const val GROUP_SCOPE = "atproto repo:org.atgrp.declaration space:de.pheise.vibemarket.board?manage=create&action=read"

    /** The OAuth callback returns a signed session for the newly created group. */
    suspend fun createGroup(host: String, authorize: suspend (issuer: String, scope: String, prompt: String) -> VibeMarket): VibeMarket {
        return createAccount(host, GROUP_SCOPE, authorize)
    }

    suspend fun createAccount(host: String, scope: String = "atproto", authorize: suspend (issuer: String, scope: String, prompt: String) -> VibeMarket): VibeMarket {
        val url = URI(host)
        require(url.scheme=="https" && url.host!=null && url.userInfo==null && url.query==null &&
            url.fragment==null && url.path in listOf("", "/"))
        return authorize(host, scope, "create")
    }
}
