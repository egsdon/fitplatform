package io.fitplatform.backend.push

import io.fitplatform.contracts.api.push.PushPlatform
import kotlinx.serialization.json.JsonObject
import java.security.KeyFactory
import java.security.PrivateKey
import java.security.Signature
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Base64

/** What sending to one phone came to. */
enum class SendResult {
    SENT,
    /** Firebase or Apple say this address will never work again: forget it. */
    GONE,
    /** Didn't go out this time; logged. */
    FAILED,
}

/** Sends the silent "refresh" message to one phone of [platform]. */
interface PushTransport {
    val platform: PushPlatform
    /** False until this server has the platform's keys. */
    val enabled: Boolean
    fun send(token: String): SendResult
}

/** The signed tokens both services ask for (RFC 7519): Google's in RS256, Apple's in ES256. */
internal object Jwt {
    private val base64Url = Base64.getUrlEncoder().withoutPadding()

    /** [algorithm] is a JCA signature name; for ES256 it must give R and S side by side, as JWS needs. */
    fun sign(header: JsonObject, claims: JsonObject, algorithm: String, key: PrivateKey): String {
        val input = encode(header.toString().toByteArray()) + "." + encode(claims.toString().toByteArray())
        val signature = Signature.getInstance(algorithm).run {
            initSign(key)
            update(input.toByteArray())
            sign()
        }
        return input + "." + encode(signature)
    }

    /** A PKCS #8 key in PEM, as in Google's service-account JSON and Apple's .p8 file. */
    fun privateKey(pem: String, keyAlgorithm: String): PrivateKey {
        val body = pem.lineSequence().filterNot { it.startsWith("-----") }.joinToString("") { it.trim() }
        require(body.isNotEmpty()) { "The key is empty" }
        return KeyFactory.getInstance(keyAlgorithm).generatePrivate(PKCS8EncodedKeySpec(Base64.getMimeDecoder().decode(body)))
    }

    private fun encode(bytes: ByteArray) = base64Url.encodeToString(bytes)
}
