package io.fitplatform.backend.push

import io.fitplatform.contracts.api.push.PushDeviceDto
import io.fitplatform.contracts.api.push.PushPlatform
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.nio.file.Path
import java.security.PrivateKey
import java.time.Clock
import java.time.Duration
import java.time.Instant

/**
 * Apple Push Notification service, for iOS: HTTP/2 with a provider token signed by the team's .p8 key (ES256).
 * Sends background notifications: the app wakes and refreshes, nothing is shown, and no permission is asked.
 */
@Component
class ApnsSender(props: PushProperties, private val clock: Clock) : PushTransport {
    private val log = LoggerFactory.getLogger(javaClass)
    private val settings = props.apns
    private val key: PrivateKey?
    private val http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_2).connectTimeout(Duration.ofSeconds(10)).build()

    @Volatile private var providerToken: ProviderToken? = null

    init {
        check(!settings.anySet || settings.configured) {
            "Apple push is partly set up: set APNS_KEY_ID, APNS_TEAM_ID and the key (APNS_KEY_FILE or APNS_KEY), or none of them"
        }
        key = if (settings.configured) Jwt.privateKey(settings.key.ifBlank { Files.readString(Path.of(settings.keyFile)) }, "EC") else null
    }

    override val platform = PushPlatform.IOS
    override val enabled = key != null

    override fun send(token: String): SendResult {
        if (key == null) return SendResult.FAILED
        val body = buildJsonObject {
            putJsonObject("aps") { put("content-available", 1) }
            put(PushDeviceDto.DATA_KEY, PushDeviceDto.DATA_SYNC)
        }
        val request = HttpRequest.newBuilder(URI.create("${settings.host.trimEnd('/')}/3/device/$token"))
            .timeout(Duration.ofSeconds(20))
            .header("authorization", "bearer ${providerToken()}")
            .header("apns-topic", settings.topic)
            // Background notifications must say so, at priority 5 (Apple's "Pushing background updates to your App").
            .header("apns-push-type", "background")
            .header("apns-priority", "5")
            // A phone that's off gets it within a day, or not at all.
            .header("apns-expiration", (clock.instant().epochSecond + 86_400).toString())
            .header("content-type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(body.toString()))
            .build()
        val response = http.send(request, HttpResponse.BodyHandlers.ofString())
        val reason = reason(response.body())
        return when {
            response.statusCode() == 200 -> SendResult.SENT
            // 410 Unregistered or ExpiredToken: the app was removed or the address replaced.
            response.statusCode() == 410 -> SendResult.GONE
            reason == "BadDeviceToken" || reason == "DeviceTokenNotForTopic" -> {
                // Also what a SANDBOX address gets from PRODUCTION, and the other way round.
                log.warn("Apple rejected a push address ({}); APNS_ENVIRONMENT is {}", reason, settings.environment)
                SendResult.GONE
            }
            else -> {
                if (reason == "ExpiredProviderToken" || reason == "InvalidProviderToken") providerToken = null
                log.warn("Apple didn't take a push: HTTP {} {}", response.statusCode(), reason ?: "")
                SendResult.FAILED
            }
        }
    }

    /**
     * Apple wants a new token at least hourly, and refuses one replaced more often than every 20 minutes:
     * a token lasts 50 minutes here, or until Apple calls it stale.
     */
    private fun providerToken(): String {
        val now = clock.instant()
        providerToken?.takeIf { Duration.between(it.issuedAt, now) < TOKEN_LIFETIME }?.let { return it.value }
        synchronized(this) {
            providerToken?.takeIf { Duration.between(it.issuedAt, now) < TOKEN_LIFETIME }?.let { return it.value }
            val value = Jwt.sign(
                buildJsonObject { put("alg", "ES256"); put("kid", settings.keyId) },
                buildJsonObject { put("iss", settings.teamId); put("iat", now.epochSecond) },
                "SHA256withECDSAinP1363Format",
                key!!,
            )
            providerToken = ProviderToken(value, now)
            return value
        }
    }

    private fun reason(body: String): String? =
        runCatching { Json.parseToJsonElement(body).jsonObject["reason"]?.jsonPrimitive?.contentOrNull }.getOrNull()

    private class ProviderToken(val value: String, val issuedAt: Instant)

    companion object {
        val TOKEN_LIFETIME: Duration = Duration.ofMinutes(50)
    }
}
