package io.fitplatform.backend.push

import java.net.URI
import java.net.URLEncoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Clock
import java.time.Duration
import java.time.Instant
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put

/** Signs in to one of Google's APIs as a service account with a signed assertion (OAuth 2.0 JWT bearer grant, RFC 7523). */
class GoogleAccess(private val account: FcmSender.ServiceAccount, private val scope: String, private val clock: Clock) {
    private val http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build()

    @Volatile private var kept: Pair<String, Instant>? = null

    /** An access token for an hour; a new one five minutes before that runs out. */
    fun token(): String {
        fresh()?.let { return it }
        synchronized(this) {
            fresh()?.let { return it }
            val now = clock.instant()
            val assertion = Jwt.sign(
                buildJsonObject { put("alg", "RS256"); put("typ", "JWT") },
                buildJsonObject {
                    put("iss", account.clientEmail)
                    put("scope", scope)
                    put("aud", account.tokenUri)
                    put("iat", now.epochSecond)
                    put("exp", now.epochSecond + 3600)
                },
                "SHA256withRSA",
                account.privateKey,
            )
            val form = "grant_type=${URLEncoder.encode(GRANT_TYPE, Charsets.UTF_8)}&assertion=$assertion"
            val request = HttpRequest.newBuilder(URI.create(account.tokenUri))
                .timeout(Duration.ofSeconds(20))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(form))
                .build()
            val response = http.send(request, HttpResponse.BodyHandlers.ofString())
            check(response.statusCode() == 200) { "Google didn't sign the service account in: HTTP ${response.statusCode()}" }
            val json = Json.parseToJsonElement(response.body()).jsonObject
            val token = json.getValue("access_token").jsonPrimitive.content
            kept = token to now.plusSeconds(json["expires_in"]?.jsonPrimitive?.long ?: 3600)
            return token
        }
    }

    /** It was refused: the next one is new. */
    fun forget() {
        kept = null
    }

    private fun fresh(): String? = kept?.takeIf { it.second.isAfter(clock.instant().plusSeconds(300)) }?.first

    companion object {
        const val GRANT_TYPE = "urn:ietf:params:oauth:grant-type:jwt-bearer"
    }
}
