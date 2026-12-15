package io.fitplatform.backend.integration.garmin

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

/** OAuth 2.0 PKCE (RFC 7636) with the S256 method, and the `state` that ties a callback to its sign-in. */
object Pkce {
    private val random = SecureRandom()
    private val base64Url = Base64.getUrlEncoder().withoutPadding()

    /** 32 random bytes as base64url: 43 characters, within RFC 7636's 43–128. */
    fun codeVerifier(): String = randomToken()

    fun state(): String = randomToken()

    /** BASE64URL(SHA-256(ASCII(verifier))), RFC 7636 §4.2. */
    fun challenge(verifier: String): String =
        base64Url.encodeToString(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII)))

    private fun randomToken(): String = base64Url.encodeToString(ByteArray(32).also(random::nextBytes))
}
