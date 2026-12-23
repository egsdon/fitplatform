package io.fitplatform.backend.push

import io.fitplatform.contracts.api.push.PushDeviceDto
import io.fitplatform.contracts.api.push.PushPlatform
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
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

/**
 * Firebase Cloud Messaging's HTTP v1 API, for Android. Signs in as the service account with a signed assertion
 * (OAuth 2.0 JWT bearer grant, RFC 7523) and sends data-only messages: the app refreshes, nothing is shown.
 */
@Component
class FcmSender(props: PushProperties, clock: Clock) : PushTransport {
    private val log = LoggerFactory.getLogger(javaClass)
    private val settings = props.fcm
    private val account: ServiceAccount? = if (settings.configured) ServiceAccount.parse(readCredentials()) else null
    private val http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build()

    private val access = account?.let { GoogleAccess(it, SCOPE, clock) }

    override val platform = PushPlatform.ANDROID
    override val enabled = account != null

    override fun send(token: String): SendResult {
        val account = account ?: return SendResult.FAILED
        val body = buildJsonObject {
            putJsonObject("message") {
                put("token", token)
                putJsonObject("data") { put(PushDeviceDto.DATA_KEY, PushDeviceDto.DATA_SYNC) }
                putJsonObject("android") {
                    // Only the newest waits on a phone that's offline, and not for longer than a day.
                    put("collapse_key", PushDeviceDto.DATA_SYNC)
                    put("ttl", "86400s")
                }
            }
        }
        val request = HttpRequest.newBuilder(URI.create("${settings.endpoint.trimEnd('/')}/v1/projects/${account.projectId}/messages:send"))
            .timeout(Duration.ofSeconds(20))
            .header("Authorization", "Bearer ${access!!.token()}")
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(body.toString()))
            .build()
        val response = http.send(request, HttpResponse.BodyHandlers.ofString())
        return when {
            response.statusCode() == 200 -> SendResult.SENT
            response.statusCode() == 404 || errorCode(response.body()) == "UNREGISTERED" -> SendResult.GONE
            else -> {
                if (response.statusCode() == 401) access!!.forget()
                log.warn("Firebase didn't take a push: HTTP {} {}", response.statusCode(), errorCode(response.body()) ?: "")
                SendResult.FAILED
            }
        }
    }

    private fun readCredentials(): String =
        settings.credentialsJson.ifBlank { Files.readString(Path.of(settings.credentialsFile)) }

    /** `error.details[].errorCode`, as FCM's v1 API reports it. */
    private fun errorCode(body: String): String? = runCatching {
        Json.parseToJsonElement(body).jsonObject["error"]?.jsonObject?.get("details")?.jsonArray
            ?.firstNotNullOfOrNull { it.jsonObject["errorCode"]?.jsonPrimitive?.contentOrNull }
    }.getOrNull()

    /** The fields of the service account's JSON key that signing in needs. */
    class ServiceAccount(val projectId: String, val clientEmail: String, val privateKey: PrivateKey, val tokenUri: String) {
        companion object {
            fun parse(json: String): ServiceAccount {
                val o: JsonObject = runCatching { Json.parseToJsonElement(json).jsonObject }
                    .getOrElse { throw IllegalStateException("The Firebase service account key isn't JSON", it) }
                fun field(name: String) = o[name]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                    ?: error("The Firebase service account key has no $name: use the JSON file the Firebase console downloads")
                check(field("type") == "service_account") { "The Firebase key must be a service account's" }
                return ServiceAccount(
                    projectId = field("project_id"),
                    clientEmail = field("client_email"),
                    privateKey = Jwt.privateKey(field("private_key"), "RSA"),
                    tokenUri = o["token_uri"]?.jsonPrimitive?.contentOrNull ?: "https://oauth2.googleapis.com/token",
                )
            }
        }
    }

    companion object {
        const val SCOPE = "https://www.googleapis.com/auth/firebase.messaging"
    }
}
