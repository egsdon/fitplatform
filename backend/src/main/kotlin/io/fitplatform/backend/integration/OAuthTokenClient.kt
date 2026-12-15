package io.fitplatform.backend.integration

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import org.springframework.http.MediaType
import org.springframework.util.LinkedMultiValueMap
import org.springframework.web.client.RestClient
import org.springframework.web.client.RestClientException
import org.springframework.web.client.RestClientResponseException

/** What a token endpoint returned (RFC 6749 §5.1). */
data class TokenSet(
    val accessToken: String,
    val refreshToken: String?,
    /** Seconds the access token lasts, when the provider says. */
    val expiresInSeconds: Long?,
    val scopes: List<String>,
)

/** A token endpoint refused (RFC 6749 §5.2 [error], e.g. `invalid_grant`) or couldn't be reached (`unreachable`). */
class OAuthException(val error: String, message: String, cause: Throwable? = null) : RuntimeException(message, cause) {
    /** The code or refresh token is no longer good: only signing in again helps. */
    val invalidGrant: Boolean get() = error == "invalid_grant"
}

/**
 * Calls an OAuth 2.0 token endpoint: the authorization code grant with PKCE (RFC 7636 §4.5), and refresh
 * (RFC 6749 §6). The client authenticates in the request body (RFC 6749 §2.3.1).
 */
class OAuthTokenClient(
    private val tokenUrl: String,
    private val clientId: String,
    private val clientSecret: String,
    private val rest: RestClient,
) {
    fun exchangeCode(code: String, codeVerifier: String, redirectUri: String): TokenSet = post(
        "grant_type" to "authorization_code",
        "code" to code,
        "code_verifier" to codeVerifier,
        "redirect_uri" to redirectUri,
    )

    fun refresh(refreshToken: String): TokenSet = post("grant_type" to "refresh_token", "refresh_token" to refreshToken)

    private fun post(vararg fields: Pair<String, String>): TokenSet {
        val form = LinkedMultiValueMap<String, String>()
        fields.forEach { (k, v) -> form.add(k, v) }
        form.add("client_id", clientId)
        if (clientSecret.isNotBlank()) form.add("client_secret", clientSecret)
        val body = try {
            rest.post().uri(tokenUrl)
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .accept(MediaType.APPLICATION_JSON)
                .body(form)
                .retrieve()
                .body(String::class.java)
        } catch (e: RestClientResponseException) {
            val error = runCatching { json.parseToJsonElement(e.responseBodyAsString).jsonObject.string("error") }.getOrNull()
            throw OAuthException(error ?: "http_${e.statusCode.value()}", "The token endpoint answered ${e.statusCode.value()}", e)
        } catch (e: RestClientException) {
            throw OAuthException("unreachable", "The token endpoint couldn't be reached", e)
        }
        val o = runCatching { json.parseToJsonElement(body.orEmpty()).jsonObject }.getOrNull()
            ?: throw OAuthException("invalid_response", "The token endpoint's answer wasn't JSON")
        val access = o.string("access_token") ?: throw OAuthException("invalid_response", "The token endpoint's answer had no access_token")
        return TokenSet(
            accessToken = access,
            refreshToken = o.string("refresh_token"),
            expiresInSeconds = o["expires_in"]?.jsonPrimitive?.let { it.longOrNull ?: it.content.toLongOrNull() },
            scopes = o.string("scope")?.split(' ')?.filter { it.isNotBlank() }.orEmpty(),
        )
    }

    private fun JsonObject.string(key: String): String? = this[key]?.jsonPrimitive?.content?.takeIf { it.isNotEmpty() }

    private companion object {
        val json = Json { ignoreUnknownKeys = true }
    }
}
