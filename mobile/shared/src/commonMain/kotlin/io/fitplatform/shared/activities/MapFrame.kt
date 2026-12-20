package io.fitplatform.shared.activities

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.log2
import kotlin.math.pow
import kotlin.math.sinh
import kotlin.math.tan

/** A piece of the world, in degrees. */
data class MapBounds(val south: Double, val west: Double, val north: Double, val east: Double) {
    companion object {
        fun around(routes: List<RouteGeometry>): MapBounds? = if (routes.isEmpty()) null else MapBounds(
            south = routes.minOf { it.south },
            west = routes.minOf { it.west },
            north = routes.maxOf { it.north },
            east = routes.maxOf { it.east },
        )
    }
}

/**
 * Which part of the world a picture of the map shows, and where a point on earth lands on it: the Web Mercator projection
 * the map is drawn in, where the whole world is 512 dp wide at zoom 0 and doubles with each zoom level.
 * A route drawn with [at] therefore lies exactly on its streets.
 */
data class MapFrame(val size: DpSize, val centerX: Double, val centerY: Double, val zoom: Double) {
    private val scale get() = TILE * 2.0.pow(zoom)

    val latitude: Double get() = atan(sinh(PI * (1 - 2 * centerY))) * 180 / PI
    val longitude: Double get() = centerX * 360 - 180

    /** Where (latitude, longitude) [point] is on the picture, in pixels. */
    fun at(point: Pair<Double, Double>, density: Density): Offset = with(density) {
        Offset(
            (((x(point.second) - centerX) * scale).dp + size.width / 2).toPx(),
            (((y(point.first) - centerY) * scale).dp + size.height / 2).toPx(),
        )
    }

    companion object {
        private const val TILE = 512.0

        /** Closer than this shows a courtyard, not a run. */
        private const val MAX_ZOOM = 16.5

        private fun x(longitude: Double) = (longitude + 180) / 360

        private fun y(latitude: Double): Double {
            val r = latitude * PI / 180
            return (1 - ln(tan(r) + 1 / cos(r)) / PI) / 2
        }

        /** The frame of [size] that shows all of [bounds], as large as fits inside the edges given. */
        fun fit(bounds: MapBounds, size: DpSize, left: Dp, top: Dp, right: Dp, bottom: Dp): MapFrame {
            val w = (size.width - left - right).value.coerceAtLeast(1f)
            val h = (size.height - top - bottom).value.coerceAtLeast(1f)
            val x0 = x(bounds.west)
            val x1 = x(bounds.east)
            val y0 = y(bounds.north)
            val y1 = y(bounds.south)
            val scale = minOf(
                w / abs(x1 - x0).coerceAtLeast(1e-12),
                h / abs(y1 - y0).coerceAtLeast(1e-12),
                TILE * 2.0.pow(MAX_ZOOM),
            )
            // The bounds' middle goes to the middle of what the edges leave free.
            val aside = (size.width.value / 2) - (left.value + w / 2)
            val down = (size.height.value / 2) - (top.value + h / 2)
            return MapFrame(size, (x0 + x1) / 2 + aside / scale, (y0 + y1) / 2 + down / scale, log2(scale / TILE))
        }
    }
}
