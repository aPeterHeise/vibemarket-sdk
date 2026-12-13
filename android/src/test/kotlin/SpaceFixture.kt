package de.pheise.vibemarket

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import org.json.JSONArray
import org.json.JSONObject
import java.math.BigInteger
import java.net.InetSocketAddress
import java.net.URI
import java.net.URLDecoder
import java.security.AlgorithmParameters
import java.security.KeyFactory
import java.security.Signature
import java.security.spec.*
import java.time.Instant
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.*

internal const val A = "did:web:group.example.com"
internal const val B = "did:plc:bbbbbbbbbbbbbbbbbbbbbbbb"
internal const val C = "did:plc:cccccccccccccccccccccccc"
internal const val USER = "did:plc:aaaaaaaaaaaaaaaaaaaaaaaa"
internal const val BOARD = "org.example.board"
internal const val RUN = "space.for-my.activity"
internal const val LABEL = "com.atproto.label.record"

internal fun row(key: String, type: String = RUN) = JSONObject().put("collection", type).put("rkey", key)
    .put("value", JSONObject().put("\$type", type).put("distance", "5000"))
internal fun rows(vararg data: JSONObject, cursor: String? = null) =
    JSONObject().put("records", JSONArray(data.toList())).put("cursor", cursor)
internal fun writers(vararg dids: String, cursor: String? = null) = JSONObject()
    .put("repos", JSONArray(dids.map {
        JSONObject().put("repo", it.removePrefix("-")).put("\$type",
            "com.atproto.space.defs#" + if (it.startsWith("-")) "repoRemoved" else "repoWrite")
            .put("repoRev", if (it.startsWith("-")) null else "3abc")
    })).put("cursor", cursor)

private fun token(kind: String, issuer: String, space: String, key: String? = null): String {
    fun encode(json: JSONObject) = Base64.getUrlEncoder().withoutPadding().encodeToString(json.toString().toByteArray())
    val now = Instant.now().epochSecond
    val header = JSONObject().put("typ", "atproto-space-$kind+jwt").put("kid", "#atproto").put("alg", "ES256")
    val claims = JSONObject().put("iss", issuer).put("sub", space).put("iat", now).put("exp", now + 60)
    if (key == null) claims.put("aud", space.split('/')[1] + "#atproto_pds")
    else claims.put("cnf", JSONObject().put("kid", key))
    return encode(header) + "." + encode(claims) + ".fixture"
}

// Decode the advertised compressed key independently and verify the actual RFC 9421 wire signature.
private fun verify(exchange: HttpExchange, didKey: String, audience: String) {
    val h = exchange.requestHeaders
    assertEquals(audience, h.getFirst("Atproto-Space-Audience"))
    val params = """("authorization" "atproto-space-audience");tag="atproto-space-credential""""
    assertEquals("sig=$params", h.getFirst("Signature-Input"))
    val base = listOf("\"authorization\": " + h.getFirst("Authorization"),
        "\"atproto-space-audience\": $audience", "\"@signature-params\": $params").joinToString("\n")
    val raw = Base64.getDecoder().decode(h.getFirst("Signature").removePrefix("sig=:").removeSuffix(":"))
    assertEquals(64, raw.size)
    val alphabet = "123456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz"
    val bytes = didKey.removePrefix("did:key:z").fold(BigInteger.ZERO) { acc, ch ->
        acc * 58.toBigInteger() + alphabet.indexOf(ch).toBigInteger()
    }.toByteArray().takeLast(35).toByteArray()
    assertContentEquals(byteArrayOf(0x80.toByte(), 0x24), bytes.copyOf(2))
    val spec = AlgorithmParameters.getInstance("EC").apply { init(ECGenParameterSpec("secp256r1")) }
        .getParameterSpec(ECParameterSpec::class.java)
    val p = (spec.curve.field as ECFieldFp).p
    val x = BigInteger(1, bytes.copyOfRange(3, 35))
    val root = (x.pow(3) + spec.curve.a * x + spec.curve.b).modPow((p + BigInteger.ONE).shiftRight(2), p)
    val y = if (root.testBit(0) == (bytes[2].toInt() == 3)) root else p - root
    val key = KeyFactory.getInstance("EC").generatePublic(ECPublicKeySpec(ECPoint(x, y), spec))
    assertTrue(Signature.getInstance("SHA256withECDSAinP1363Format").run {
        initVerify(key)
        update(base.toByteArray())
        verify(raw)
    })
}

internal class SpaceFixture : AutoCloseable {
    private val hosts = mapOf(A to "group.example.com", B to "b.example.com", C to "c.example.com")
    private val errors = ConcurrentLinkedQueue<Throwable>()
    private val proofs = ConcurrentHashMap<String, String>()
    val calls = CopyOnWriteArrayList<String>()
    var roster: (String?) -> JSONObject = { writers(B, C) }
    var recordPage: (String, String, String?, String?) -> JSONObject = { _, _, _, _ -> rows(row("same")) }
    var authorizationError: VibeError? = null
    var transformDocument: (JSONObject) -> JSONObject = { it }
    var beforeSend: suspend (String) -> Unit = {}
    var badKey = false
    var guest = false
    var personal: (String, JSONObject?) -> JSONObject = { path, _ -> error("Unexpected $path") }
    var service: (String, String, JSONObject) -> JSONObject = { path, _, _ -> error("Unexpected $path") }
    var serviceDid = A

    private val servers = (hosts.values + "plc.directory" + "personal").associateWith { host ->
        HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/") { exchange ->
                try {
                    exchange.respond(200, handle(host, exchange))
                } catch (e: VibeError) {
                    exchange.respond(e.status, JSONObject().put("error", e.code))
                } catch (e: Throwable) {
                    errors.add(e)
                    exchange.respond(500, JSONObject())
                } finally {
                    exchange.close()
                }
            }
            start()
        }
    }

    private fun HttpExchange.respond(status: Int, json: JSONObject) {
        if (status == 200 && requestURI.path in setOf("/xrpc/org.atgrp.cancelJoinRequest", "/xrpc/org.atgrp.leaveGroup")) {
            sendResponseHeaders(204, -1)
            return
        }
        val bytes = json.toString().toByteArray()
        sendResponseHeaders(status, bytes.size.toLong())
        responseBody.use { it.write(bytes) }
    }

    private fun handle(host: String, exchange: HttpExchange): JSONObject {
        val path = exchange.requestURI.path
        val auth = exchange.requestHeaders.getFirst("Authorization")
        val params = exchange.requestURI.rawQuery?.split('&')?.associate {
            it.substringBefore('=') to URLDecoder.decode(it.substringAfter('='), "UTF-8")
        }.orEmpty()
        if (host == "personal") {
            assertEquals("/xrpc/com.atproto.space.getDelegationToken", path)
            assertEquals("GET", exchange.requestMethod)
            assertTrue(auth.startsWith("DPoP fixture-"))
            calls.add("delegation")
            return JSONObject().put("token", token("delegation", auth.removePrefix("DPoP fixture-"), params.getValue("space")))
        }
        assertFalse(auth.orEmpty().contains("fixture-"))
        assertNull(exchange.requestHeaders.getFirst("DPoP"))
        if (!path.startsWith("/xrpc/")) {
            assertNull(auth)
            assertEquals("GET", exchange.requestMethod)
            val did = if (host == "plc.directory") path.drop(1) else A
            calls.add("resolve $did")
            val service = JSONObject().put("id", "$did#atproto_pds").put("type", "AtprotoPersonalDataServer")
                .put("serviceEndpoint", "https://" + hosts.getValue(did))
            return transformDocument(JSONObject().put("id", did).put("service", JSONArray().put(service)))
        }
        if (path.endsWith(".describeServer")) {
            assertNull(auth)
            return JSONObject().put("did", serviceDid)
        }
        if (path.startsWith("/xrpc/org.atgrp.")) {
            assertEquals(hosts[A], host)
            assertEquals("POST", exchange.requestMethod)
            return service(path, auth, JSONObject(exchange.requestBody.bufferedReader().readText()))
        }
        if (path == "/xrpc/com.atproto.space.authorizeSpaceSync") {
            calls.add("authorize")
            assertEquals(hosts[A], host)
            assertNull(auth)
            assertEquals("POST", exchange.requestMethod)
            val body = JSONObject(exchange.requestBody.bufferedReader().readText())
            if (guest) {
                assertEquals(setOf("space", "credentialKey"), body.keySet())
                assertEquals("at:space/$A/org.atgrp.meta/self", body.get("space"))
            } else assertEquals(setOf("space", "credentialKey", "delegationToken"), body.keySet())
            val key = body.getString("credentialKey")
            assertTrue(key.startsWith("did:key:zDna"))
            authorizationError?.let { throw it }
            val grant = token("credential", A, body.getString("space"), if (badKey) "wrong" else key)
            proofs["Atproto-Space-Credential $grant"] = key
            return JSONObject().put("credential", grant)
        }
        assertEquals("GET", exchange.requestMethod)
        val did = params["repo"] ?: A
        assertEquals(hosts.getValue(did), host)
        verify(exchange, proofs.getValue(auth), did)
        if (path.endsWith(".listWriters")) {
            calls.add("writers")
            return roster(params["cursor"])
        }
        assertEquals("/xrpc/com.atproto.space.listRecords", path)
        calls.add("read $did")
        return recordPage(did, params.getValue("space"), params["collection"], params["cursor"])
    }

    private fun local(host: String) = "http://127.0.0.1:" + servers.getValue(host).address.port

    private suspend fun send(url: String, headers: Map<String, String>, body: JSONObject?): JSONObject {
        beforeSend(url)
        val uri = URI(url)
        return sendJson(local(uri.host) + url.removePrefix("https://" + uri.host), headers, body)
    }

    suspend fun profile(did: String = A, host: String = "https://group.example.com"): GroupProfileResult {
        guest = true
        return readGroupProfile(did, host, setOf("https://group.example.com")) { url, headers, body ->
            val route = if (host == Providers.GRAIN) url.replace(Providers.GRAIN, "https://group.example.com") else url
            send(route, headers, body)
        }
    }

    fun session(did: String = USER): SharedSpaceSession {
        val client = VibeMarket(did) { path, body ->
            if (!path.contains("getDelegationToken")) personal(path, body)
            else {
                assertNull(body)
                sendJson(local("personal") + path, mapOf("Authorization" to "DPoP fixture-$did"), null)
            }
        }
        return SharedSpaceSession(client, hosts.values.map { "https://$it" }.toSet(), ::send)
    }

    override fun close() {
        servers.values.forEach { it.stop(0) }
        errors.peek()?.let { throw it }
    }
}
