package io.fitplatform.backend.streets

import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.net.URLDecoder
import java.util.concurrent.CopyOnWriteArrayList

/** An Overpass server that knows one place: straight streets around where the test runs are, one of them under their feet. */
object FakeStreets {
    val asked = CopyOnWriteArrayList<String>()

    @Volatile var busy = false

    private val server: HttpServer by lazy {
        HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/api/interpreter") { x ->
                // The real one takes a form and nothing else.
                val form = x.requestHeaders.getFirst("Content-Type").orEmpty().startsWith("application/x-www-form-urlencoded")
                asked += URLDecoder.decode(x.requestBody.readBytes().decodeToString(), Charsets.UTF_8)
                val north = (0..8).map { i -> way((0..12).map { k -> 44.79 + k * 0.005 to 20.44 + i * 0.0025 }) }
                val across = (0..12).map { k -> way(listOf(44.79 + k * 0.005 to 20.44, 44.79 + k * 0.005 to 20.46)) }
                val bytes = (if (busy) "all busy" else """{"elements":[${(north + across).joinToString(",")}]}""").toByteArray()
                x.sendResponseHeaders(if (busy) 502 else if (!form) 400 else 200, bytes.size.toLong())
                x.responseBody.use { it.write(bytes) }
            }
            start()
        }
    }
    val url: String get() = "http://127.0.0.1:${server.address.port}"

    private fun way(points: List<Pair<Double, Double>>) =
        """{"type":"way","id":1,"tags":{"highway":"residential","name":"Street ${points.first()} ${points.last()}"},"geometry":[${points.joinToString(",") { """{"lat":${it.first},"lon":${it.second}}""" }}]}"""
}
