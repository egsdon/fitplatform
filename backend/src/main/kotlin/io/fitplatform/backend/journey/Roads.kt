package io.fitplatform.backend.journey

import java.net.http.HttpClient
import java.time.Duration
import java.util.Locale
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.http.HttpHeaders
import org.springframework.http.client.JdkClientHttpRequestFactory
import org.springframework.stereotype.Component
import org.springframework.web.client.RestClient
import org.springframework.web.client.RestClientException
import org.springframework.web.client.RestClientResponseException

/** An OSRM server (project-osrm.org), for the road between two cities. The public one needs no key. */
@ConfigurationProperties("fitplatform.roads")
data class RoadsProperties(val baseUrl: String = "https://router.project-osrm.org")

/** A road: its length, and its points as latitude and longitude. */
class Road(val meters: Int, val points: List<Pair<Double, Double>>)

class RoadsUnavailable(message: String, cause: Throwable? = null) : RuntimeException(message, cause)

/** Asks for the road between two cities' centres: nothing about who asks, or where they run. */
@Component
class Roads(private val props: RoadsProperties) {
    private val rest = RestClient.builder().requestFactory(
        JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build()).apply {
            setReadTimeout(Duration.ofSeconds(25))
            // Its "deflate" answers are raw, which Java can't unpack.
            enableCompression(false)
        },
    ).build()
    private val json = Json { ignoreUnknownKeys = true }

    /** Null when no road goes there. */
    fun between(from: City, to: City): Road? {
        val places = listOf(from, to).joinToString(";") { "%.4f,%.4f".format(Locale.ROOT, it.lng, it.lat) }
        val body = try {
            rest.get().uri("${props.baseUrl.trimEnd('/')}/route/v1/driving/$places?overview=full&geometries=polyline")
                .header(HttpHeaders.USER_AGENT, "fitness-app/1.0").retrieve().body(String::class.java)
        } catch (e: RestClientResponseException) {
            // It says NoRoute or NoSegment with a 400.
            if (e.statusCode.value() == 400) return null
            throw RoadsUnavailable("The road service answered ${e.statusCode.value()}", e)
        } catch (e: RestClientException) {
            throw RoadsUnavailable("The road service couldn't be reached", e)
        }
        val answer = try {
            json.decodeFromString(Answer.serializer(), body.orEmpty())
        } catch (e: IllegalArgumentException) {
            throw RoadsUnavailable("The road service's answer couldn't be read", e)
        }
        val route = answer.routes.firstOrNull()?.takeIf { answer.code == "Ok" } ?: return null
        val points = decodePolyline(route.geometry)
        return if (points.size < 2 || route.distance < 1) null else Road(route.distance.toInt(), points)
    }

    @Serializable
    private class Answer(val code: String, val routes: List<Route> = emptyList())

    @Serializable
    private class Route(val distance: Double, val geometry: String)
}

/** Google's encoded polyline, precision 5. */
internal fun decodePolyline(text: String): List<Pair<Double, Double>> {
    var i = 0
    fun next(): Long {
        var shift = 0
        var value = 0L
        while (i < text.length) {
            val b = text[i++].code - 63
            value = value or ((b and 0x1f).toLong() shl shift)
            shift += 5
            if (b < 0x20) break
        }
        return if (value and 1L != 0L) (value shr 1).inv() else value shr 1
    }
    var lat = 0L
    var lng = 0L
    return buildList {
        while (i < text.length) {
            lat += next()
            lng += next()
            add(lat / 1e5 to lng / 1e5)
        }
    }
}
