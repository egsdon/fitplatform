package io.fitplatform.backend.integration.intervals

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.http.client.JdkClientHttpRequestFactory
import org.springframework.web.client.RestClient
import org.springframework.web.client.RestClientException
import org.springframework.web.client.RestClientResponseException
import java.net.http.HttpClient
import java.time.Duration

/** Why intervals.icu gave no answer to use. Messages never contain the key. */
sealed class IntervalsException(message: String, cause: Throwable? = null) : RuntimeException(message, cause) {
    /** 401 or 403: the key is wrong, was cleared, or was made again. */
    class KeyRefused(status: Int) : IntervalsException("intervals.icu refused the key ($status)")

    /** 429: too many calls; [retryAfterSeconds] as its Retry-After header says, when it does. */
    class RateLimited(val retryAfterSeconds: Long?) : IntervalsException("intervals.icu asked to wait")

    /** Couldn't be reached, or answered with an error or something unreadable. */
    class Unavailable(message: String, cause: Throwable? = null) : IntervalsException(message, cause)
}

/** The account a key belongs to. */
data class IntervalsAthlete(val id: String, val name: String?, /** Planned workouts go on to Garmin; null when it doesn't say. */ val garminUpload: Boolean?)

/** A planned workout for the calendar, as the bulk endpoint takes it; [externalId] is our workout's id. */
@Serializable
data class IntervalsEvent(
    val category: String = "WORKOUT",
    @SerialName("start_date_local") val startDateLocal: String,
    val name: String,
    /** intervals.icu's activity type (Run, Ride, ...); left out, it reads the sport from the file. */
    val type: String? = null,
    val filename: String,
    @SerialName("file_contents_base64") val fileContentsBase64: String,
    @SerialName("external_id") val externalId: String,
)

/** What the calendar holds for an event it saved. */
data class SavedEvent(val id: Long, val externalId: String?)

/** One event to take off: by intervals.icu's id when known, otherwise by our [externalId]. */
@Serializable
data class DoomedEvent(val id: Long? = null, @SerialName("external_id") val externalId: String? = null)

/**
 * intervals.icu's public API (intervals.icu/api-docs.html), with a person's personal API key: basic authentication,
 * user `API_KEY`, and athlete `0` for the key's own account. Planned workouts go on the calendar as FIT files, with our
 * workout's id as their `external_id`, so sending one again updates it ("Uploading planned workouts to Intervals.icu"
 * on forum.intervals.icu).
 */
class IntervalsClient(baseUrl: String) {
    private val base = baseUrl.trimEnd('/')
    private val rest = RestClient.builder().requestFactory(
        // Redirects aren't followed, so the key never goes to another host.
        JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build())
            .apply { setReadTimeout(Duration.ofSeconds(30)) },
    ).build()

    fun athlete(key: String): IntervalsAthlete {
        val body = call { rest.get().uri("$base/api/v1/athlete/0").headers { it.auth(key) }.accept(MediaType.APPLICATION_JSON).retrieve().body(String::class.java) }
        val a = parse(body, AthleteJson.serializer())
        return IntervalsAthlete(a.id, a.name?.takeIf { it.isNotBlank() }, a.garminUpload)
    }

    /** Creates the events, or updates those it already has with the same external id. */
    fun upsert(key: String, events: List<IntervalsEvent>): List<SavedEvent> {
        if (events.isEmpty()) return emptyList()
        val body = call {
            rest.post().uri("$base/api/v1/athlete/0/events/bulk?upsert=true")
                .headers { it.auth(key) }
                .contentType(MediaType.APPLICATION_JSON).accept(MediaType.APPLICATION_JSON)
                .body(json.encodeToString(ListSerializer(IntervalsEvent.serializer()), events))
                .retrieve().body(String::class.java)
        }
        return parse(body, ListSerializer(SavedJson.serializer())).map { SavedEvent(it.id, it.externalId) }
    }

    /** Takes the events off the calendar. Ones that aren't there are skipped by intervals.icu. */
    fun delete(key: String, events: List<DoomedEvent>) {
        if (events.isEmpty()) return
        call {
            rest.put().uri("$base/api/v1/athlete/0/events/bulk-delete")
                .headers { it.auth(key) }
                .contentType(MediaType.APPLICATION_JSON).accept(MediaType.APPLICATION_JSON)
                .body(json.encodeToString(ListSerializer(DoomedEvent.serializer()), events))
                .retrieve().body(String::class.java)
        }
    }

    private fun HttpHeaders.auth(key: String) = setBasicAuth("API_KEY", key, Charsets.UTF_8)

    private fun <T> call(block: () -> T): T = try {
        block()
    } catch (e: RestClientResponseException) {
        val status = e.statusCode.value()
        throw when (status) {
            401, 403 -> IntervalsException.KeyRefused(status)
            429 -> IntervalsException.RateLimited(e.responseHeaders?.getFirst(HttpHeaders.RETRY_AFTER)?.trim()?.toLongOrNull())
            else -> IntervalsException.Unavailable("intervals.icu answered $status", e)
        }
    } catch (e: RestClientException) {
        throw IntervalsException.Unavailable("intervals.icu couldn't be reached", e)
    }

    private fun <T> parse(body: String?, serializer: kotlinx.serialization.KSerializer<T>): T = try {
        json.decodeFromString(serializer, body.orEmpty())
    } catch (e: IllegalArgumentException) {
        throw IntervalsException.Unavailable("intervals.icu's answer couldn't be read", e)
    }

    @Serializable
    private class AthleteJson(val id: String, val name: String? = null, @SerialName("icu_garmin_upload_workouts") val garminUpload: Boolean? = null)

    @Serializable
    private class SavedJson(val id: Long, @SerialName("external_id") val externalId: String? = null)

    private companion object {
        val json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true // "category": "WORKOUT" is a default, and intervals.icu needs it
            explicitNulls = false
        }
    }
}
