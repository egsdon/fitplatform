package io.fitplatform.backend.integration.garmin

import java.net.URI
import java.net.http.HttpClient
import java.time.Clock
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeParseException
import kotlin.math.roundToInt
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull
import org.slf4j.LoggerFactory
import org.springframework.http.HttpHeaders
import org.springframework.http.client.JdkClientHttpRequestFactory
import org.springframework.stereotype.Component
import org.springframework.web.client.RestClient
import org.springframework.web.client.RestClientException

/** Why Garmin's API gave no answer to use. Messages never contain the key or a token. */
class GarminApiException(
    val reason: Reason,
    message: String,
    /** When Garmin says to come back, with [Reason.RATE_LIMITED]. */
    val retryAfter: Duration? = null,
    cause: Throwable? = null,
) : RuntimeException(message, cause) {
    enum class Reason { KEY_REFUSED, RATE_LIMITED, NOT_FOUND, UNAVAILABLE }
}

/**
 * One activity in Garmin's list. [startedOn] is its local day, which is what the list is filtered by. Its training
 * effect is Garmin's own: aerobic and anaerobic, 0.0 to 5.0, and the label of its main benefit (TEMPO, AEROBIC_BASE...).
 */
data class GarminActivity(
    val id: Long,
    val startedOn: LocalDate?,
    val startedAt: Instant? = null,
    val aerobicEffect: Double? = null,
    val anaerobicEffect: Double? = null,
    val effectLabel: String? = null,
) {
    val hasEffect: Boolean get() = aerobicEffect != null || anaerobicEffect != null || effectLabel != null
}

/** Garmin's own VO2max for running, in ml/kg/min, as of [day]: its whole number, and the same with decimals if it sent them. */
data class GarminVo2max(val day: LocalDate, val value: Int, val precise: Double? = null) {
    val best: Double get() = precise ?: value.toDouble()
}

/**
 * Garmin Connect Personal API 1.0.0: one person's own data, read with a key they made in Garmin Connect
 * (developer.garmin.com/gc-developer-program/personal). The key buys an access token that lasts 24 hours; there are
 * no refresh tokens. Garmin doesn't publish its rate limits, only that an app must accept being told to slow down.
 */
@Component
class GarminPersonalClient(props: GarminProperties, private val keys: GarminKeys, private val clock: Clock) {
    private val log = LoggerFactory.getLogger(javaClass)
    private val base = props.personalBaseUrl.trimEnd('/')
    private val rest = RestClient.builder().requestFactory(
        // Redirects aren't followed, so the token never goes to another host.
        JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build())
            .apply { setReadTimeout(Duration.ofSeconds(30)) },
    ).build()

    private class Token(val value: String, val goodUntil: Instant)

    /** A person's token, bought with their own key and never used for anyone else. */
    private class Person {
        @Volatile
        var token: Token? = null
    }

    private val people = ConcurrentHashMap<UUID, Person>()
    private fun person(userId: UUID) = people.computeIfAbsent(userId) { Person() }

    /** The newest [limit] activities after the first [start], started on [until] or earlier (null: up to today). */
    fun activities(userId: UUID, start: Int, limit: Int, until: LocalDate?): List<GarminActivity> {
        val query = "start=$start&limit=$limit" + (until?.let { "&endDate=$it" } ?: "")
        val list = parse(get(userId, "/activitylist-service/activities/search/activities?$query")) as? JsonArray
            ?: throw GarminApiException(UNAVAILABLE, "Garmin's activity list wasn't a list")
        return list.filterIsInstance<JsonObject>().mapNotNull { a ->
            val id = (a["activityId"] as? JsonPrimitive)?.longOrNull ?: return@mapNotNull null
            GarminActivity(
                id, a.text("startTimeLocal")?.take(10)?.let(::day),
                startedAt = a.text("startTimeGMT")?.let(::gmt),
                aerobicEffect = a.effect("aerobicTrainingEffect"),
                anaerobicEffect = a.effect("anaerobicTrainingEffect"),
                effectLabel = a.text("trainingEffectLabel")?.takeIf { it.length <= 40 && it != "UNKNOWN" },
            )
        }
    }

    /** The activity's original file, as Garmin sends it: a ZIP. [NOT_FOUND] when it has none. */
    fun download(userId: UUID, activityId: Long): ByteArray = get(userId, "/download-service/files/activity/$activityId")

    /**
     * Garmin's VO2max on each day from [from] to [to] that has one. Its "generic" one, which comes from running and
     * walking; cycling and rowing have their own.
     */
    fun vo2max(userId: UUID, from: LocalDate, to: LocalDate): List<GarminVo2max> {
        val body = try {
            get(userId, "/metrics-service/metrics/maxmet/daily/$from/$to")
        } catch (e: GarminApiException) {
            if (e.reason != NOT_FOUND) throw e
            return emptyList() // nothing for these days
        }
        if (body.decodeToString().isBlank()) return emptyList()
        val days = (parse(body) as? JsonArray ?: throw GarminApiException(UNAVAILABLE, "Garmin's VO2max wasn't a list")).filterIsInstance<JsonObject>()
        val found = days.mapNotNull { d ->
            val generic = d["generic"] as? JsonObject ?: return@mapNotNull null
            val day = generic.text("calendarDate")?.take(10)?.let(::day) ?: return@mapNotNull null
            val precise = generic.number("vo2MaxPreciseValue")
            val value = generic.number("vo2MaxValue") ?: precise ?: return@mapNotNull null
            GarminVo2max(day, value.roundToInt(), precise?.let { (it * 100).roundToInt() / 100.0 })
        }
        // Not as documented: says what came instead, by its field names and never its values.
        if (found.isEmpty() && days.any { it["generic"] is JsonObject }) {
            log.warn("Garmin's VO2max had no usable value (fields: {})", (days.first { it["generic"] is JsonObject }["generic"] as JsonObject).keys.sorted())
        }
        return found
    }

    /** Garmin's answer to [path] as JSON, or null when it has nothing there (not found, or an empty answer). */
    fun json(userId: UUID, path: String): JsonElement? {
        val body = try {
            get(userId, path)
        } catch (e: GarminApiException) {
            if (e.reason != NOT_FOUND) throw e
            return null
        }
        return if (body.decodeToString().isBlank()) null else parse(body)
    }

    /** Buys a new token with [userId]'s key, which also checks that Garmin still accepts it. With two keys, the first one it takes. */
    fun renewToken(userId: UUID): String = person(userId).let { p ->
        synchronized(p) {
            p.token = null
            var refused: GarminApiException? = null
            for (key in keys.all(userId)) {
                try {
                    return buy(key).also { p.token = it }.value
                } catch (e: GarminApiException) {
                    if (e.reason != KEY_REFUSED) throw e
                    refused = e
                }
            }
            throw refused ?: GarminApiException(KEY_REFUSED, "There is no Garmin key")
        }
    }

    /** Checks a [key] with Garmin, keeps it with [save] once accepted, and uses it for [userId] from then on. */
    fun switchTo(userId: UUID, key: String, save: () -> Unit) = person(userId).let { p ->
        synchronized(p) {
            val bought = buy(key)
            save()
            p.token = bought
        }
    }

    /** Whether Garmin takes [key]; throws why not. */
    fun check(key: String) {
        buy(key)
    }

    /** Disconnected: the token goes too. */
    fun forget(userId: UUID) {
        people.remove(userId)
    }

    private fun buy(key: String): Token {
        val answer = send("$base/personalapitoken-service/personal-api/personal-api-key/token", post = true, "ApiKey $key")
        if (answer.status in listOf(400, 401, 403)) throw GarminApiException(KEY_REFUSED, "Garmin refused the key (${answer.status})")
        // Not "not found", which would say the activity being downloaded has no file.
        if (answer.status == 404) throw GarminApiException(UNAVAILABLE, "Garmin's token address answered 404")
        val body = answer.orThrow().decodeToString().trim()
        // Garmin documents the request but not the answer's shape, so the usual ones are accepted.
        val json = runCatching { JSON.parseToJsonElement(body) }.getOrNull()
        val value = when (json) {
            is JsonObject -> TOKEN_FIELDS.firstNotNullOfOrNull { json.text(it) }?.takeIf { PRINTABLE.matches(it) }
            is JsonPrimitive -> json.contentOrNull?.takeIf { BARE_TOKEN.matches(it) }
            else -> body.takeIf { BARE_TOKEN.matches(it) }
        } ?: throw GarminApiException(
            UNAVAILABLE,
            "Garmin's answer to the key had no usable access token" + ((json as? JsonObject)?.let { " (fields: ${it.keys.sorted()})" } ?: ""),
        )
        val seconds = (json as? JsonObject)?.let { o -> LIFETIME_FIELDS.firstNotNullOfOrNull { (o[it] as? JsonPrimitive)?.longOrNull } }
        val lifetime = seconds?.let(Duration::ofSeconds)?.coerceAtMost(TOKEN_LIFETIME) ?: TOKEN_LIFETIME
        log.info("Got a Garmin access token, good for {} minutes", lifetime.toMinutes())
        return Token(value, clock.instant() + lifetime - TOKEN_MARGIN)
    }

    private fun get(userId: UUID, path: String): ByteArray {
        val saved = people[userId]?.token?.takeIf { it.goodUntil > clock.instant() }?.value
        val first = send(base + path, post = false, "Bearer ${saved ?: renewToken(userId)}")
        // A saved token can end early, when its key is deleted or replaced: once more with a new one.
        val answer = if (first.status == 401 && saved != null) send(base + path, post = false, "Bearer ${renewToken(userId)}") else first
        return answer.orThrow()
    }

    private class Answer(val status: Int, val headers: HttpHeaders, val body: ByteArray)

    private fun send(url: String, post: Boolean, authorization: String): Answer = try {
        (if (post) rest.post() else rest.get()).uri(URI.create(url)).header(HttpHeaders.AUTHORIZATION, authorization)
            .exchange { _, res -> Answer(res.statusCode.value(), res.headers, res.body.readNBytes(MAX_BYTES + 1)) }!!
    } catch (e: RestClientException) {
        throw GarminApiException(UNAVAILABLE, "Garmin couldn't be reached", cause = e)
    }

    private fun Answer.orThrow(): ByteArray = when {
        status in 200..299 && body.size > MAX_BYTES -> throw GarminApiException(NOT_FOUND, "The file is larger than ${MAX_BYTES / 1024 / 1024} MB")
        status in 200..299 -> body
        status == 404 -> throw GarminApiException(NOT_FOUND, "Garmin has nothing there (404)")
        status == 429 -> throw GarminApiException(
            RATE_LIMITED, "Garmin asked to slow down (429)",
            headers.getFirst(HttpHeaders.RETRY_AFTER)?.trim()?.toLongOrNull()?.let(Duration::ofSeconds),
        )
        else -> throw GarminApiException(UNAVAILABLE, "Garmin answered $status")
    }

    private fun parse(body: ByteArray): JsonElement = try {
        JSON.parseToJsonElement(body.decodeToString())
    } catch (e: IllegalArgumentException) {
        throw GarminApiException(UNAVAILABLE, "Garmin's answer wasn't JSON", cause = e)
    }

    /** A value above zero: Garmin's documentation shows 0 for "none". */
    private fun JsonObject.number(key: String): Double? = (this[key] as? JsonPrimitive)?.doubleOrNull?.takeIf { it > 0 && it < 100 }

    /** One decimal, as Garmin shows it; out of 0 to 5 is not a training effect. */
    private fun JsonObject.effect(key: String): Double? =
        (this[key] as? JsonPrimitive)?.doubleOrNull?.takeIf { it in 0.0..5.0 }?.let { (it * 10).roundToInt() / 10.0 }

    /** Garmin's "2026-08-31 22:01:18", in UTC. */
    private fun gmt(text: String): Instant? = try {
        java.time.LocalDateTime.parse(text.trim().replace(' ', 'T')).toInstant(java.time.ZoneOffset.UTC)
    } catch (_: DateTimeParseException) {
        null
    }

    private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }

    private fun day(text: String): LocalDate? = try {
        LocalDate.parse(text)
    } catch (_: DateTimeParseException) {
        null
    }

    private companion object {
        val KEY_REFUSED = GarminApiException.Reason.KEY_REFUSED
        val RATE_LIMITED = GarminApiException.Reason.RATE_LIMITED
        val NOT_FOUND = GarminApiException.Reason.NOT_FOUND
        val UNAVAILABLE = GarminApiException.Reason.UNAVAILABLE
        val JSON = Json { ignoreUnknownKeys = true }

        /** In a field that says what it is, anything a header can carry. Without one, only what looks like a token. */
        val PRINTABLE = Regex("[\\x21-\\x7e]+")
        val BARE_TOKEN = Regex("[A-Za-z0-9._~+/=-]{4,}")
        val TOKEN_FIELDS = listOf("access_token", "accessToken", "token")
        val LIFETIME_FIELDS = listOf("expires_in", "expiresIn")
        val TOKEN_LIFETIME: Duration = Duration.ofHours(24)
        val TOKEN_MARGIN: Duration = Duration.ofMinutes(5)
        const val MAX_BYTES = 25 * 1024 * 1024
    }
}
