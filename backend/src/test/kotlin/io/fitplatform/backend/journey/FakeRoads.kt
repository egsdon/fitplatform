package io.fitplatform.backend.journey

import com.sun.net.httpserver.HttpServer
import io.fitplatform.backend.activity.ActivityMetrics
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList

/** An OSRM server whose roads are straight, a fifth longer than the way the crow flies, and never go to Iceland. */
object FakeRoads {
    val asked = CopyOnWriteArrayList<String>()

    @Volatile var down = false

    private val server: HttpServer by lazy {
        HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/route/v1/driving/") { x ->
                asked += x.requestURI.toString()
                val (from, to) = x.requestURI.path.substringAfterLast('/').split(';').map { p -> p.split(',').let { it[1].toDouble() to it[0].toDouble() } }
                val (status, body) = when {
                    down -> 502 to "gone"
                    to.first > 63 -> 400 to """{"code":"NoRoute","message":"Impossible route between points"}"""
                    else -> {
                        val points = (0..400).map { i -> from.first + (to.first - from.first) * i / 400 to from.second + (to.second - from.second) * i / 400 }
                        val meters = 1.2 * metersBetween(from.first, from.second, to.first, to.second)
                        val line = ActivityMetrics.encodePolyline(points).replace("\\", "\\\\")
                        200 to """{"code":"Ok","routes":[{"distance":$meters,"duration":1,"legs":[],"geometry":"$line"}],"waypoints":[]}"""
                    }
                }
                val bytes = body.toByteArray()
                x.sendResponseHeaders(status, bytes.size.toLong())
                x.responseBody.use { it.write(bytes) }
            }
            start()
        }
    }
    val url: String get() = "http://127.0.0.1:${server.address.port}"
}
