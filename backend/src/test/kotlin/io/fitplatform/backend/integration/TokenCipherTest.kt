package io.fitplatform.backend.integration

import org.junit.jupiter.api.Test
import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse

class TokenCipherTest {
    private val key = ByteArray(32).also(SecureRandom()::nextBytes)
    private val cipher = TokenCipher(key)

    @Test
    fun `a token comes back as it went in, and isn't readable stored`() {
        val token = "access-token-with-ünïcode-and-symbols/+="
        val stored = cipher.encrypt(token, "garmin/access/1")
        assertEquals(token, cipher.decrypt(stored, "garmin/access/1"))
        assertFalse(String(stored, Charsets.ISO_8859_1).contains("access-token"))
    }

    @Test
    fun `the same token encrypts differently each time`() {
        val a = cipher.encrypt("same", "p")
        val b = cipher.encrypt("same", "p")
        assertFalse(a.contentEquals(b))
    }

    @Test
    fun `a changed value, another purpose or another key fails`() {
        val stored = cipher.encrypt("secret", "garmin/access/1")
        val changed = stored.copyOf().also { it[it.size - 1] = (it[it.size - 1].toInt() xor 1).toByte() }
        assertFailsWith<AEADBadTagException> { cipher.decrypt(changed, "garmin/access/1") }
        assertFailsWith<AEADBadTagException> { cipher.decrypt(stored, "garmin/refresh/1") }
        assertFailsWith<AEADBadTagException> { cipher.decrypt(stored, "garmin/access/2") }
        val other = TokenCipher(ByteArray(32).also(SecureRandom()::nextBytes))
        assertFailsWith<AEADBadTagException> { other.decrypt(stored, "garmin/access/1") }
    }

    @Test
    fun `the key must be 32 bytes`() {
        assertFailsWith<IllegalArgumentException> { TokenCipher(ByteArray(16)) }
    }
}
