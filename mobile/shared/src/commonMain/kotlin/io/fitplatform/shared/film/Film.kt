package io.fitplatform.shared.film

import io.fitplatform.domain.ActivitySummary
import io.fitplatform.shared.activities.ChartData
import io.fitplatform.shared.activities.ChartMetric
import io.fitplatform.shared.record.Tracker

/** Where the run was at one moment of its film. [speedMps] and [heart] are over the stretch just run. */
data class FilmMoment(val index: Int, val at: Pair<Double, Double>, val meters: Double?, val seconds: Double, val speedMps: Double?, val heart: Int?)

/**
 * A run told in [SECONDS]: its route drawn as fast as it was run, stops left out. Everything it counts comes from the
 * recording, and it ends on the run's own totals.
 */
class Film private constructor(
    /** Where it was, sample by sample; a gap in the GPS stays where it began. */
    val points: List<Pair<Double, Double>>,
    /** Seconds spent moving until each sample. */
    private val moved: DoubleArray,
    private val meters: DoubleArray?,
    private val heart: List<Double?>?,
    /** Its climbs from 0 to 1, over the film's length; null on the flat or without heights. */
    val hills: List<Float>?,
    private val movingS: Double,
) {
    val hasHeart: Boolean get() = heart != null

    /** The same run, its way drawn without where it starts and ends; null when nothing of it is left. */
    fun withoutEnds(): Film? {
        val shown = WayEnds.shown(points) ?: return null
        return Film(points.indices.map { points[it.coerceIn(shown)] }, moved, meters, heart, hills, movingS)
    }

    /** Time moving. */
    val seconds: Double get() = movingS

    /** How far it was, 0 to 1, after [seconds] of moving; null without distances. */
    fun shareAt(seconds: Double): Double? = meters?.let { metersAt((seconds / movingS).coerceIn(0.0, 1.0) * moved.last()) / it.last() }

    /** Seconds of moving until [share], 0 to 1, of the way; null without distances. */
    fun secondsAt(share: Double): Double? {
        val m = meters ?: return null
        val to = m.last() * share.coerceIn(0.0, 1.0)
        var lo = 0
        var hi = m.lastIndex
        while (lo < hi) {
            val mid = (lo + hi) / 2
            if (m[mid] < to) lo = mid + 1 else hi = mid
        }
        if (lo == 0) return 0.0
        val part = (to - m[lo - 1]) / (m[lo] - m[lo - 1])
        return (moved[lo - 1] + (moved[lo] - moved[lo - 1]) * part) / moved.last() * movingS
    }

    /** [u] from the start, 0, to the finish, 1. */
    fun at(u: Float): FilmMoment {
        val now = moved.last() * u.coerceIn(0f, 1f)
        val i = before(now)
        val part = part(i, now)
        val (a, b) = points[i] to points[minOf(i + 1, points.lastIndex)]
        val stretch = maxOf(STRETCH_S, moved.last() / 25)
        val from = (now - stretch).coerceAtLeast(0.0)
        val until = if (now < stretch) minOf(stretch, moved.last()) else now
        val speed = if (meters == null || until <= from) null else (metersAt(until) - metersAt(from)) / ((until - from) * movingS / moved.last())
        val beats = heart?.subList(before(from), minOf(before(until) + 2, heart.size))?.filterNotNull()?.takeIf { it.isNotEmpty() }
        return FilmMoment(
            index = i,
            at = a.first + (b.first - a.first) * part to a.second + (b.second - a.second) * part,
            meters = meters?.let { metersAt(now) },
            seconds = now / moved.last() * movingS,
            speedMps = speed?.takeIf { it > 0 },
            heart = beats?.average()?.toInt(),
        )
    }

    /** The last sample not after [now]. */
    private fun before(now: Double): Int {
        var lo = 0
        var hi = moved.lastIndex
        while (lo < hi) {
            val mid = (lo + hi + 1) / 2
            if (moved[mid] <= now) lo = mid else hi = mid - 1
        }
        return lo
    }

    private fun part(i: Int, now: Double): Double {
        val next = moved.getOrNull(i + 1) ?: return 0.0
        return if (next <= moved[i]) 0.0 else (now - moved[i]) / (next - moved[i])
    }

    private fun metersAt(now: Double): Double {
        val m = meters!!
        val i = before(now)
        return m[i] + (m[minOf(i + 1, m.lastIndex)] - m[i]) * part(i, now)
    }

    companion object {
        const val SECONDS = 15
        const val PER_SECOND = 30
        const val FRAMES = SECONDS * PER_SECOND

        /** Slower than this is standing still. */
        private const val STANDING_MPS = 0.4
        private const val STRETCH_S = 60.0
        private const val HILLS = 90

        /** Only where someone was, and after how many seconds; null for a way that goes nowhere. */
        fun of(points: List<Pair<Double, Double>>, seconds: List<Int>): Film? {
            if (points.size < 2 || points.size != seconds.size || seconds.last() <= 0) return null
            val meters = DoubleArray(points.size)
            for (i in 1..points.lastIndex) meters[i] = meters[i - 1] + Tracker.meters(points[i - 1].first, points[i - 1].second, points[i].first, points[i].second)
            return if (meters.last() <= 0) null else Film(points, DoubleArray(seconds.size) { seconds[it].toDouble() }, meters, null, null, seconds.last().toDouble())
        }

        /** Null without a recorded route, or for a run that went nowhere. */
        fun of(charts: ChartData, run: ActivitySummary): Film? {
            val first = charts.route.firstOrNull { it != null } ?: return null
            var last: Pair<Double, Double> = first
            val points = charts.route.map { p -> (p ?: last).also { last = it } }
            var far = 0.0
            val along = charts.distance?.map { d -> (d ?: far).coerceAtLeast(far).also { far = it } }?.takeIf { far > 0 }
            val moved = DoubleArray(points.size)
            for (i in 1..moved.lastIndex) {
                val s = ((charts.time[i] ?: 0.0) - (charts.time[i - 1] ?: 0.0)).coerceAtLeast(0.0)
                val standing = along != null && along[i] - along[i - 1] < s * STANDING_MPS
                moved[i] = moved[i - 1] + if (standing) 0.0 else s
            }
            val total = moved.lastOrNull()?.takeIf { it > 0 } ?: return null
            // The samples end a few metres off the run's own total: the count ends on the total.
            val scale = (run.distanceM ?: far).takeIf { it > 0 }?.div(far) ?: 1.0
            val film = Film(
                points, moved, along?.let { a -> DoubleArray(a.size) { a[it] * scale } },
                charts.series.firstOrNull { it.metric == ChartMetric.HEART_RATE }?.ys, null, run.movingS ?: total,
            )
            val heights = charts.series.firstOrNull { it.metric == ChartMetric.ELEVATION } ?: return film
            var height = heights.ys.firstNotNullOf { it }
            val filled = heights.ys.map { h -> (h ?: height).also { height = it } }
            val hills = List(HILLS) { k -> ((filled[film.before(total * k / (HILLS - 1))] - heights.yMin) / (heights.yMax - heights.yMin)).toFloat().coerceIn(0f, 1f) }
            return Film(film.points, film.moved, film.meters, film.heart, hills, film.movingS)
        }
    }
}
