package io.fitplatform.backend.identity

import org.springframework.stereotype.Component
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.UUID
import javax.crypto.Mac
import javax.crypto.SecretKey

/**
 * What a phone gets when it signs in and shows the next time: that this account was here before. It opens nothing by
 * itself; its wrong passwords are counted apart from everyone else's, so a stranger who guesses keeps no owner out.
 * Signed rather than stored: a random part, and the signature of that part for one account.
 */
@Component
class DeviceKeys(private val key: SecretKey) {
    private val random = SecureRandom()

    fun make(userId: UUID): String {
        val id = ENCODER.encodeToString(ByteArray(16).also(random::nextBytes))
        return "$id.${ENCODER.encodeToString(sign(userId, id))}"
    }

    /** Which phone of [userId]'s [deviceKey] is from; null when it is none of theirs. */
    fun phone(userId: UUID, deviceKey: String?): String? {
        val (id, signature) = deviceKey?.split('.')?.takeIf { it.size == 2 } ?: return null
        val given = runCatching { Base64.getUrlDecoder().decode(signature) }.getOrNull() ?: return null
        return id.takeIf { MessageDigest.isEqual(given, sign(userId, id)) }
    }

    /** With its own name in front, so that it can't stand for anything else this secret signs. */
    private fun sign(userId: UUID, id: String): ByteArray = Mac.getInstance("HmacSHA256").run { init(key); doFinal("device|$userId|$id".toByteArray()) }

    private companion object {
        val ENCODER: Base64.Encoder = Base64.getUrlEncoder().withoutPadding()
    }
}
