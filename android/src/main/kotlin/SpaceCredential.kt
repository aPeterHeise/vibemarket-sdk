package de.pheise.vibemarket

import org.json.JSONObject
import java.math.BigInteger
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.time.Instant
import java.util.Base64

// Issuers are reached through the signed session or the authority's verified HTTPS origin.
// Check the bindings before forwarding. The receiving PDS verifies the issuer's JWT signature.
internal fun spaceClaims(jwt: String, kind: String, issuer: String, space: String): JSONObject {
    val parts = jwt.split('.')
    require(parts.size == 3 && parts.all { it.matches(Regex("[A-Za-z0-9_-]+")) })
    fun decode(part: String) = JSONObject(String(Base64.getUrlDecoder().decode(part), Charsets.UTF_8))
    val header = decode(parts[0])
    require(header.opt("typ") == "atproto-space-$kind+jwt" && header.opt("kid") == "#atproto")
    val claims = decode(parts[1])
    require(claims.opt("iss") == issuer && claims.opt("sub") == space)
    val now = Instant.now().epochSecond
    val issued = claims.getLong("iat")
    val expires = claims.getLong("exp")
    require(issued in (now - 3600)..(now + 5) && expires > now && expires - issued in 1..3600)
    return claims
}

private const val BASE58 = "123456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz"
private const val INPUT = """("authorization" "atproto-space-audience");tag="atproto-space-credential""""

private fun BigInteger.fixed32(): ByteArray {
    val bytes = toByteArray()
    require(signum() >= 0 && bitLength() <= 256)
    val count = minOf(32, bytes.size)
    return ByteArray(32).also { bytes.copyInto(it, 32 - count, bytes.size - count) }
}

/** A fresh P-256 proof key for one authorizeSpaceSync exchange. */
internal class SpaceProof {
    private val pair = KeyPairGenerator.getInstance("EC").apply {
        initialize(ECGenParameterSpec("secp256r1"))
    }.generateKeyPair()
    private val publicKey = pair.public as ECPublicKey

    val did: String = run {
        val point = publicKey.w
        val prefix = byteArrayOf(0x80.toByte(), 0x24, if (point.affineY.testBit(0)) 3 else 2)
        var number = BigInteger(1, prefix + point.affineX.fixed32())
        val result = StringBuilder()
        while (number.signum() > 0) {
            val (quotient, digit) = number.divideAndRemainder(BigInteger.valueOf(58))
            result.append(BASE58[digit.toInt()])
            number = quotient
        }
        "did:key:z" + result.reverse()
    }

    fun headers(credential: String, audience: String): Map<String, String> {
        val auth = "Atproto-Space-Credential $credential"
        val base = "\"authorization\": $auth\n\"atproto-space-audience\": $audience\n\"@signature-params\": $INPUT"
        val der = Signature.getInstance("SHA256withECDSA").run {
            initSign(pair.private)
            update(base.toByteArray())
            sign()
        }
        // Android API 26 providers return DER. RFC 9421 requires two 32-byte integers.
        val split = 4 + der[3].toInt()
        val r = BigInteger(der.copyOfRange(4, split))
        val s = BigInteger(der.copyOfRange(split + 2, der.size))
        val raw = r.fixed32() + minOf(s, publicKey.params.order - s).fixed32()
        return mapOf(
            "Authorization" to auth, "Atproto-Space-Audience" to audience,
            "Signature-Input" to "sig=$INPUT", "Signature" to "sig=:${Base64.getEncoder().encodeToString(raw)}:"
        )
    }
}
