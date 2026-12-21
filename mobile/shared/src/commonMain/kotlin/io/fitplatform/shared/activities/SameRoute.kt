package io.fitplatform.shared.activities

import io.fitplatform.domain.ActivitySummary
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sqrt

/** One run among every run on its route, fastest first: racing your old self. */
data class RouteRace(
    /** Every run on the route, this one included, fastest first. */
    val runs: List<ActivitySummary>,
    /** Where this run is in [runs], from 0. */
    val place: Int,
    /** The last run on the route before this one; null when this was the first. */
    val last: ActivitySummary?,
) {
    val run: ActivitySummary get() = runs[place]

    /** Seconds more than [last] took; below zero when faster. */
    val sinceLast: Double? get() = last?.let { SameRoute.time(run)!! - SameRoute.time(it)!! }

    /** Seconds more than the fastest; zero for the fastest. */
    fun behindBest(a: ActivitySummary): Double = SameRoute.time(a)!! - SameRoute.time(runs.first())!!
}

/**
 * Runs that went the same way: much the same recorded distance, and routes that stay close together from start to
 * finish, in the same direction. Worked out from the simplified line every run keeps, so it needs nothing from the
 * server; runs without GPS never match.
 */
object SameRoute {
    /** Null when no other run of the same sport went the same way. */
    fun race(run: ActivitySummary, all: List<ActivitySummary>): RouteRace? {
        if (time(run) == null) return null
        val shape = shapeOf(run) ?: return null
        val same = all.filter { it.id != run.id && it.sport == run.sport && time(it) != null && near(run.distanceM, it.distanceM) }
            .filter { other -> shapeOf(other)?.let { same(shape, it) } == true }
        if (same.isEmpty()) return null
        val runs = (same + run).sortedWith(compareBy<ActivitySummary> { time(it) }.thenBy { it.startAt })
        val last = same.filter { it.startAt < run.startAt }.maxByOrNull { it.startAt }
        return RouteRace(runs, runs.indexOfFirst { it.id == run.id }, last)
    }

    /** The time the app shows for a run: moving, else from start to finish. */
    fun time(a: ActivitySummary): Double? = (a.movingS ?: a.elapsedS)?.takeIf { it > 0 }

    internal class Shape(val points: List<Pair<Double, Double>>, val length: Double)

    /** [POINTS] points evenly along the run's line; null without GPS or under [SHORTEST_M]. */
    internal fun shapeOf(a: ActivitySummary): Shape? {
        val line = a.polyline?.let { decodePolyline(it) }?.takeIf { it.size >= 2 } ?: return null
        val along = DoubleArray(line.size)
        for (i in 1 until line.size) along[i] = along[i - 1] + metres(line[i - 1], line[i])
        val length = along.last()
        if (length < SHORTEST_M) return null
        var j = 0
        val points = List(POINTS) { k ->
            val at = length * k / (POINTS - 1)
            while (j < line.size - 2 && along[j + 1] < at) j++
            val span = along[j + 1] - along[j]
            val f = if (span > 0) ((at - along[j]) / span).coerceIn(0.0, 1.0) else 0.0
            val (a1, o1) = line[j]
            val (a2, o2) = line[j + 1]
            (a1 + (a2 - a1) * f) to (o1 + (o2 - o1) * f)
        }
        return Shape(points, length)
    }

    /** Point for point (the same share of the way along each), nine in ten within [tolerance] and none far off. */
    internal fun same(a: Shape, b: Shape): Boolean {
        if (abs(a.length - b.length) > LINE_SHARE * max(a.length, b.length)) return false
        val tolerance = NEAR_M + NEAR_SHARE * max(a.length, b.length)
        val gaps = a.points.zip(b.points) { p, q -> metres(p, q) }.sorted()
        return gaps[ceil(gaps.size * 0.9).toInt() - 1] <= tolerance && gaps.last() <= 2 * tolerance
    }

    private fun near(a: Double?, b: Double?): Boolean =
        a == null || b == null || abs(a - b) <= DISTANCE_SHARE * max(a, b)

    /** Close enough over a few km: the earth as flat around the two points. */
    internal fun metres(p: Pair<Double, Double>, q: Pair<Double, Double>): Double {
        val lat = (p.first + q.first) / 2 * PI / 180
        val dy = (q.first - p.first) * PI / 180 * EARTH_M
        val dx = (q.second - p.second) * PI / 180 * EARTH_M * cos(lat)
        return sqrt(dx * dx + dy * dy)
    }

    private const val POINTS = 33
    private const val SHORTEST_M = 1000.0
    /** Recorded distances this close: GPS differs a little from day to day. */
    private const val DISTANCE_SHARE = 0.04
    /** The simplified lines a little looser: simplifying cuts corners. */
    private const val LINE_SHARE = 0.06
    private const val NEAR_M = 100.0
    private const val NEAR_SHARE = 0.015
    private const val EARTH_M = 6_371_000.0
}
