package io.fitplatform.backend.map

import io.fitplatform.backend.common.ApiException
import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.error.ErrorCodes
import java.io.IOException
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.nio.file.Path
import java.time.Clock
import java.time.Duration
import java.time.Instant
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.slf4j.LoggerFactory
import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.http.CacheControl
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.stereotype.Service
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RestController

/**
 * [dir]: the folder infra/map/build.py made. [elsewhereUrl]: OpenFreeMap, for the letters and for apps from before the map's
 * new layout. [streetsUrl]: VersaTiles, for everywhere the folder doesn't cover.
 */
@ConfigurationProperties("fitplatform.map")
data class MapProperties(val dir: String = "", val elsewhereUrl: String = "https://tiles.openfreemap.org", val streetsUrl: String = "https://tiles.versatiles.org/tiles/osm-vector")

/** The app's map: its own tiles where there are some, and the way to someone else's for the rest of the world. */
@Service
class MapTiles(private val props: MapProperties, private val clock: Clock) {
    private val log = LoggerFactory.getLogger(javaClass)
    private val dir: Path? = props.dir.takeIf { it.isNotBlank() }?.let(Path::of)
    private val http by lazy { HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build() }
    private val elsewhere = props.elsewhereUrl.trimEnd('/')

    /** OpenFreeMap's tiles move with each new version of its map: where they are now, and when to ask again. */
    @Volatile private var template: Pair<String, Instant>? = null

    fun streets(z: Int, x: Int, y: Int): ByteArray? = file("streets/$z/$x/$y.pbf")
    fun streetsElsewhere(z: Int, x: Int, y: Int): URI = URI.create("${props.streetsUrl.trimEnd('/')}/$z/$x/$y")

    fun tile(z: Int, x: Int, y: Int): ByteArray? = file("$z/$x/$y.pbf")
    fun letters(font: String, range: String): ByteArray? = file("fonts/$font/$range.pbf")

    /** Null while OpenFreeMap can't be asked. */
    fun tileElsewhere(z: Int, x: Int, y: Int): URI? =
        where()?.replace("{z}", "$z")?.replace("{x}", "$x")?.replace("{y}", "$y")?.let(URI::create)

    fun lettersElsewhere(font: String, range: String): URI = URI.create("$elsewhere/fonts/${font.replace(" ", "%20")}/$range.pbf")

    private fun file(name: String): ByteArray? = dir?.resolve(name)?.takeIf(Files::isRegularFile)?.let(Files::readAllBytes)

    private fun where(): String? {
        template?.takeIf { it.second > clock.instant() }?.let { return it.first }
        return synchronized(this) {
            template?.takeIf { it.second > clock.instant() }?.let { return it.first }
            val now = ask()
            // Without an answer the last one goes on, and it is asked again soon.
            (now ?: template?.first)?.also { template = it to clock.instant() + if (now != null) KEPT else SOON }
        }
    }

    private fun ask(): String? = try {
        val request = HttpRequest.newBuilder(URI.create("$elsewhere/planet")).timeout(Duration.ofSeconds(5)).header(HttpHeaders.USER_AGENT, "fitness-app/1.0").build()
        val body = http.send(request, HttpResponse.BodyHandlers.ofString()).takeIf { it.statusCode() == 200 }?.body()
        body?.let { Json.parseToJsonElement(it).jsonObject["tiles"]?.jsonArray?.firstOrNull()?.jsonPrimitive?.content }?.takeIf { it.startsWith("http") }
    } catch (e: IOException) {
        log.warn("OpenFreeMap didn't answer: {}", e.toString())
        null
    } catch (e: SerializationException) {
        log.warn("OpenFreeMap answered something else")
        null
    } catch (e: IllegalArgumentException) {
        log.warn("OpenFreeMap answered something else")
        null
    }

    private companion object {
        val KEPT: Duration = Duration.ofHours(6)
        val SOON: Duration = Duration.ofMinutes(1)
    }
}

/** Open to anyone: it is a map, and says nothing about who asks. */
@RestController
class MapController(private val map: MapTiles) {
    @GetMapping("${ApiPaths.MAP_STREETS}/{z}/{x}/{y}.pbf")
    fun streets(@PathVariable z: Int, @PathVariable x: Int, @PathVariable y: Int): ResponseEntity<ByteArray> {
        if (!there(z, x, y)) throw notFound()
        return map.streets(z, x, y)?.let(::own) ?: sendTo(map.streetsElsewhere(z, x, y))
    }

    /** The map's old layout, for apps from before 24 December 2026. */
    @GetMapping("${ApiPaths.MAP}/{z}/{x}/{y}.pbf")
    fun tile(@PathVariable z: Int, @PathVariable x: Int, @PathVariable y: Int): ResponseEntity<ByteArray> {
        if (!there(z, x, y)) throw notFound()
        map.tile(z, x, y)?.let { return own(it) }
        return map.tileElsewhere(z, x, y)?.let(::sendTo) ?: throw ApiException(HttpStatus.SERVICE_UNAVAILABLE, ErrorCodes.MAP_UNAVAILABLE, "The map can't be reached")
    }

    @GetMapping("${ApiPaths.MAP}/fonts/{font}/{range}.pbf")
    fun letters(@PathVariable font: String, @PathVariable range: String): ResponseEntity<ByteArray> {
        if (!FONT.matches(font) || !RANGE.matches(range)) throw notFound()
        map.letters(font, range)?.let { return kept(OWN_DAYS).contentType(TILE).body(it) }
        return sendTo(map.lettersElsewhere(font, range))
    }

    private fun there(z: Int, x: Int, y: Int) = z in 0..DEEPEST && x in 0 until (1 shl z) && y in 0 until (1 shl z)

    /** The files are gzipped as they are. */
    private fun own(tile: ByteArray) = kept(OWN_DAYS).header(HttpHeaders.CONTENT_ENCODING, "gzip").contentType(TILE).body(tile)
    private fun notFound() = ApiException(HttpStatus.NOT_FOUND, ErrorCodes.NOT_FOUND, "No such part of the map")

    private fun sendTo(uri: URI): ResponseEntity<ByteArray> = ResponseEntity.status(HttpStatus.FOUND).location(uri).cacheControl(CacheControl.maxAge(Duration.ofHours(6)).cachePublic()).build()
    private fun kept(days: Long) = ResponseEntity.ok().cacheControl(CacheControl.maxAge(Duration.ofDays(days)).cachePublic())

    private companion object {
        const val DEEPEST = 14
        const val OWN_DAYS = 7L
        val TILE = MediaType("application", "x-protobuf")
        val FONT = Regex("[A-Za-z][A-Za-z ,]*")
        val RANGE = Regex("[0-9]{1,5}-[0-9]{1,5}")
    }
}
