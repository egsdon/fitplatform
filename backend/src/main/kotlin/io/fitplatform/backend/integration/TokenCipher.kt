package io.fitplatform.backend.integration

import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Encrypts tokens at rest with AES-256-GCM. Each value is a random 12-byte nonce followed by the ciphertext and
 * its tag. [purpose] is bound in as associated data, so a value can't be moved to another column (an access
 * token read as a refresh token) without failing to decrypt.
 */
class TokenCipher(key: ByteArray) {
    init {
        require(key.size == KEY_BYTES) { "The token encryption key must be $KEY_BYTES bytes (base64 of 32 random bytes)" }
    }

    private val secretKey = SecretKeySpec(key, "AES")
    private val random = SecureRandom()

    fun encrypt(plain: String, purpose: String): ByteArray {
        val nonce = ByteArray(NONCE_BYTES).also(random::nextBytes)
        val cipher = cipher(Cipher.ENCRYPT_MODE, nonce, purpose)
        return nonce + cipher.doFinal(plain.encodeToByteArray())
    }

    /** Throws [javax.crypto.AEADBadTagException] when the value was changed, or encrypted with another key or purpose. */
    fun decrypt(data: ByteArray, purpose: String): String {
        require(data.size > NONCE_BYTES) { "Not an encrypted token" }
        val cipher = cipher(Cipher.DECRYPT_MODE, data.copyOfRange(0, NONCE_BYTES), purpose)
        return cipher.doFinal(data, NONCE_BYTES, data.size - NONCE_BYTES).decodeToString()
    }

    private fun cipher(mode: Int, nonce: ByteArray, purpose: String) = Cipher.getInstance("AES/GCM/NoPadding").apply {
        init(mode, secretKey, GCMParameterSpec(TAG_BITS, nonce))
        updateAAD(purpose.encodeToByteArray())
    }

    companion object {
        const val KEY_BYTES = 32
        private const val NONCE_BYTES = 12
        private const val TAG_BITS = 128
    }
}
