package io.fitplatform.backend.map

import com.sun.net.httpserver.HttpServer
import io.fitplatform.backend.common.ApiException
import java.net.InetSocketAddress
import java.nio.file.Files
import java.nio.file.Path
import java.time.Clock
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import org.junit.jupiter.api.io.TempDir
import org.springframework.http.HttpHeaders

class MapTilesTest {
    @Test
    fun `its own tiles come from the server, the rest from OpenFreeMap's current version`(@TempDir dir: Path) {
        Files.createDirectories(dir.resolve("14/9000"))
        Files.write(dir.resolve("14/9000/6000.pbf"), byteArrayOf(1, 2))
        var asked = 0
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/planet") { x ->
                asked++
                val body = """{"tilejson":"3.0.0","tiles":["https://example.org/v7/{z}/{x}/{y}.pbf"]}""".toByteArray()
                x.sendResponseHeaders(200, body.size.toLong())
                x.responseBody.use { it.write(body) }
            }
            start()
        }
        try {
            val url = "http://127.0.0.1:${server.address.port}"
            val map = MapController(MapTiles(MapProperties(dir.toString(), url), Clock.systemUTC()))
            val own = map.tile(14, 9000, 6000)
            assertEquals(200 to "gzip", own.statusCode.value() to own.headers.getFirst(HttpHeaders.CONTENT_ENCODING))
            assertContentEquals(byteArrayOf(1, 2), own.body)
            assertEquals("https://example.org/v7/14/9001/6000.pbf", map.tile(14, 9001, 6000).headers.location.toString())
            map.tile(3, 1, 1)
            assertEquals(1, asked, "asked once for all of them")
            assertEquals("$url/fonts/Noto%20Sans%20Regular/0-255.pbf", map.letters("Noto Sans Regular", "0-255").headers.location.toString())
            Files.createDirectories(dir.resolve("streets/14/9000"))
            Files.write(dir.resolve("streets/14/9000/6000.pbf"), byteArrayOf(3))
            assertContentEquals(byteArrayOf(3), map.streets(14, 9000, 6000).body)
            assertEquals("https://tiles.versatiles.org/tiles/osm-vector/14/9001/6000", map.streets(14, 9001, 6000).headers.location.toString())
            for (wrong in listOf({ map.streets(15, 0, 0) }, { map.tile(15, 0, 0) }, { map.tile(2, 4, 0) }, { map.letters("..", "0-255") })) assertFailsWith<ApiException> { wrong() }
        } finally {
            server.stop(0)
        }
        val alone = MapTiles(MapProperties("", "http://127.0.0.1:9"), Clock.systemUTC())
        assertNull(alone.tileElsewhere(1, 0, 0))
    }
}
