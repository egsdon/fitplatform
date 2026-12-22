package io.fitplatform.backend.streets

import io.fitplatform.backend.journey.City
import java.net.http.HttpClient
import java.time.Duration
import java.util.Locale
import kotlin.math.sqrt
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.http.client.JdkClientHttpRequestFactory
import org.springframework.stereotype.Component
import org.springframework.util.LinkedMultiValueMap
import org.springframework.web.client.RestClient
import org.springframework.web.client.RestClientException

/** An Overpass server, which answers questions about OpenStreetMap. The public one needs no key, is often
 * busy, and is there for people, not for programs: a town is asked for once, when someone opens its page, never on a schedule. */
@ConfigurationProperties("fitplatform.streets")
data class StreetsProperties(
    val baseUrl: String = "https://overpass-api.de",
    /** Look a town up when someone opens its page. Off in the tests, which do it themselves. */
    val whenOpened: Boolean = true,
)

class StreetsUnavailable(message: String, cause: Throwable? = null) : RuntimeException(message, cause)

/** A street, or a part of one: its points as latitude and longitude. */
class Street(val name: String?, val points: List<Pair<Double, Double>>)

/** Asks for the streets around a town's centre: nothing about who asks, or where they run. */
@Component
class StreetSource(private val props: StreetsProperties) {
    private val rest = RestClient.builder().requestFactory(
        JdkClientHttpRequestFactory(HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).connectTimeout(Duration.ofSeconds(10)).build()).apply { setReadTimeout(Duration.ofSeconds(90)) },
    ).build()
    private val json = Json { ignoreUnknownKeys = true }

    fun around(city: City): List<Street> {
        val question = "[out:json][timeout:60];way(around:%d,%.4f,%.4f)[highway~\"^($KINDS)$\"][area!=yes];out tags geom qt;"
            .format(Locale.ROOT, radius(city), city.lat, city.lng)
        val body = try {
            rest.post().uri("${props.baseUrl.trimEnd('/')}/api/interpreter").header(HttpHeaders.USER_AGENT, "fitness-app/1.0")
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(LinkedMultiValueMap(mapOf("data" to listOf(question)))).retrieve().body(String::class.java)
        } catch (e: RestClientException) {
            throw StreetsUnavailable("The street service couldn't answer", e)
        }
        val answer = try {
            json.decodeFromString(Answer.serializer(), body.orEmpty())
        } catch (e: IllegalArgumentException) {
            throw StreetsUnavailable("The street service's answer couldn't be read", e)
        }
        // Out of time or memory it still says 200, with what it had so far and a remark.
        if (answer.remark != null) throw StreetsUnavailable("The street service gave up: ${answer.remark}")
        return answer.elements.map { way -> Street(way.tags["name"]?.trim()?.ifEmpty { null }, way.geometry.map { it.lat to it.lon }) }.filter { it.points.size > 1 }
    }

    /** Larger towns reach further: 1.5 km for a small one, 5 km for a city. */
    private fun radius(city: City): Int = (1000 * sqrt(city.people / 5000.0)).toInt().coerceIn(1500, 5000)

    @Serializable
    private class Answer(val elements: List<Way> = emptyList(), val remark: String? = null)

    @Serializable
    private class Way(val tags: Map<String, String> = emptyMap(), val geometry: List<Place> = emptyList())

    @Serializable
    private class Place(val lat: Double, val lon: Double)

    private companion object {
        /** Streets one can run along: no motorways, no driveways, no paths. */
        const val KINDS = "primary|secondary|tertiary|unclassified|residential|living_street|pedestrian"
    }
}
