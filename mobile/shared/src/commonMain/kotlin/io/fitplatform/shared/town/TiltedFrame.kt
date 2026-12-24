package io.fitplatform.shared.town

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sinh
import kotlin.math.tan

/**
 * The town from above, looking over it: which part of the world a tilted picture of the map shows, and where a point on
 * earth lands on it. It is the map's own camera (a view of 36.87 degrees, so half as far again from the ground as the
 * picture is high), so what is drawn with [at] lies on its streets. Places on the picture are in dp from its top left.
 */
internal data class TiltedFrame(val size: DpSize, val latitude: Double, val longitude: Double, val zoom: Double, val bearing: Double) {
    private val scale = TILE * 2.0.pow(zoom)
    private val far = size.height.value * 1.5
    private val sinB = sin(bearing * PI / 180)
    private val cosB = cos(bearing * PI / 180)
    private val centerX = x(longitude)
    private val centerY = y(latitude)

    /** Null for what is behind the camera. */
    fun at(point: Pair<Double, Double>): Offset? {
        val east = (x(point.second) - centerX) * scale
        val south = (y(point.first) - centerY) * scale
        val across = east * cosB + south * sinB
        val near = -east * sinB + south * cosB
        val depth = far - near * SIN
        if (depth < far * 0.05) return null
        return Offset((size.width.value / 2 + across * far / depth).toFloat(), (size.height.value / 2 + near * COS * far / depth).toFloat())
    }

    /** The place on the ground under [spot]. */
    fun under(spot: Offset): Pair<Double, Double> {
        val down = spot.y - size.height.value / 2.0
        val near = down * far / (far * COS + down * SIN)
        val across = (spot.x - size.width.value / 2.0) * (far - near * SIN) / far
        return latitude(centerY + (across * sinB + near * cosB) / scale) to longitude(centerX + (across * cosB - near * sinB) / scale)
    }

    /** So that the ground now under [from] comes to lie under [to]. */
    private fun moved(from: Offset, to: Offset): TiltedFrame {
        val a = under(from)
        val b = under(to)
        return copy(latitude = latitude(centerY + y(a.first) - y(b.first)), longitude = longitude + a.second - b.second)
    }

    /** What stays free at the picture's edges. */
    data class Room(val left: Dp, val top: Dp, val right: Dp, val bottom: Dp)

    companion object {
        const val PITCH = 60.0
        const val ZOOM = 15.6
        private const val FARTHEST = 14.0
        private const val HIGHEST = 9.0
        private const val TILE = 512.0
        private val SIN = sin(PITCH * PI / 180)
        private val COS = cos(PITCH * PI / 180)

        /** The first is how the town is seen unless another way shows more. */
        private val TURNS = listOf(-20.0, 20.0, -65.0, 65.0, 110.0, -110.0, 155.0, -155.0)

        private fun x(longitude: Double) = (longitude + 180) / 360
        private fun y(latitude: Double): Double = (latitude * PI / 180).let { r -> (1 - ln(tan(r) + 1 / cos(r)) / PI) / 2 }
        private fun longitude(x: Double) = x * 360 - 180
        private fun latitude(y: Double) = atan(sinh(PI * (1 - 2 * y))) * 180 / PI

        /** The nearest look at a whole [way] inside [room], from as high as it takes. */
        fun around(way: List<Pair<Double, Double>>, size: DpSize, room: Room): TiltedFrame {
            val east = cos(way[0].first * PI / 180)
            // Its outermost points in every direction stand for all of it.
            val edge = (0 until 16).map { i -> (i * PI / 8).let { a -> way.maxBy { (lat, lng) -> lat * sin(a) + lng * east * cos(a) } } }.distinct()
            return over(edge, size, room, HIGHEST)
        }

        /** The nearest look at all of [points] inside [room]; where that would be [farthest] away, the last of them is left out. */
        fun over(points: List<Pair<Double, Double>>, size: DpSize, room: Room, farthest: Double = FARTHEST): TiltedFrame {
            val left = room.left.value
            val top = room.top.value
            val right = size.width.value - room.right.value
            val bottom = size.height.value - room.bottom.value
            val middle = Offset((left + right) / 2, (top + bottom) / 2)
            var zoom = ZOOM
            while (zoom >= farthest) {
                for (turn in TURNS) {
                    var frame = TiltedFrame(size, points.sumOf { it.first } / points.size, points.sumOf { it.second } / points.size, zoom, turn)
                    repeat(SETTLE) {
                        val spots = points.mapNotNull(frame::at)
                        if (spots.isNotEmpty()) frame = frame.moved(Offset((spots.minOf { it.x } + spots.maxOf { it.x }) / 2, (spots.minOf { it.y } + spots.maxOf { it.y }) / 2), middle)
                    }
                    val spots = points.map(frame::at)
                    if (spots.all { it != null && it.x in left - 1..right + 1 && it.y in top - 1..bottom + 1 }) return frame
                }
                zoom -= 0.2
            }
            return if (points.size > 1) over(points.dropLast(1), size, room, farthest) else TiltedFrame(size, points[0].first, points[0].second, ZOOM, TURNS[0])
        }

        /** Moving the middle changes how far apart things look: a few times is enough. */
        private const val SETTLE = 4
    }
}
