package io.fitplatform.backend.journey

import io.fitplatform.contracts.api.journey.JourneyStopDto
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt

/** The towns a road goes by, to have something to arrive at along the way. */
internal object Stops {
    /** A town counts as on the road when its centre is this close to it. */
    private const val NEAR_M = 5_000.0

    /** About how many a long road gets; never closer together than [APART_M]. */
    private const val ABOUT = 16
    private const val APART_M = 10_000.0

    /** A square of 0.1°, 11 km from north to south. */
    private const val CELL = 0.1

    /** The largest towns, evenly enough spread, in the order they come; the last is [to] itself, at the road's end. */
    fun along(road: Road, to: City, cities: Cities): List<JourneyStopDto> {
        val points = road.points
        val along = DoubleArray(points.size)
        for (i in 1 until points.size) along[i] = along[i - 1] + metersBetween(points[i - 1].first, points[i - 1].second, points[i].first, points[i].second)
        // The road's own length is the one that counts; the points only say how far along it a town is.
        val scale = if (along.last() > 0) road.meters / along.last() else 1.0
        val cells = points.indices.groupBy { cell(points[it].first) to cell(points[it].second) }

        val apart = max(APART_M, road.meters.toDouble() / ABOUT)
        val end = JourneyStopDto(to.name, countryName(to.country), to.lat, to.lng, road.meters)
        val taken = mutableListOf(end)
        cities.within(points.minOf { it.first } - CELL, points.minOf { it.second } - CELL, points.maxOf { it.first } + CELL, points.maxOf { it.second } + CELL)
            .filter { it.id != to.id }
            .mapNotNull { c ->
                val y = cell(c.lat)
                val x = cell(c.lng)
                val near = (-1..1).flatMap { dy -> (-1..1).flatMap { dx -> cells[(y + dy) to (x + dx)].orEmpty() } }
                    .map { it to metersBetween(c.lat, c.lng, points[it].first, points[it].second) }.minByOrNull { it.second }
                near?.takeIf { it.second <= NEAR_M }?.let { c to along[it.first] * scale }
            }
            .sortedByDescending { it.first.people }
            .forEach { (c, at) ->
                if (at >= apart / 2 && taken.none { abs(it.meters - at) < apart }) taken += JourneyStopDto(c.name, countryName(c.country), c.lat, c.lng, at.roundToInt())
            }
        return taken.sortedBy { it.meters }
    }

    private fun cell(degrees: Double) = floor(degrees / CELL).toInt()
}
