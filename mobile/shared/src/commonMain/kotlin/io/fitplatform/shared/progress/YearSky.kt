package io.fitplatform.shared.progress

import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.domain.ActivitySummary
import io.fitplatform.shared.activities.ActivityFormat
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.daysUntil
import kotlin.math.hypot
import kotlin.math.sqrt

/** A run on the year's sky: [x] of the year gone, [y] of the day gone, [size] of the year's longest, in [month], 0 for January. */
data class RunStar(val id: String, val x: Float, val y: Float, val size: Float, val month: Int, val meters: Double)

/** A year's runs as stars, over its [months] as a skyline: each one's distance as a share of the furthest. */
data class YearSky(val stars: List<RunStar>, val months: List<Float>, /** Null until there is another to be longer than. */ val longest: RunStar?) {
    /** The star nearest to a finger on a sky [width] and [height] large, no further from it than [reach]. */
    fun at(x: Float, y: Float, width: Float, height: Float, reach: Float): RunStar? {
        fun away(s: RunStar) = hypot(s.x * width - x, s.y * height - y)
        return stars.minByOrNull(::away)?.takeIf { away(it) <= reach }
    }

    companion object {
        val Empty = YearSky(emptyList(), List(12) { 0f }, null)
    }
}

/** The runs of [year], each by the clock where it was run. */
fun yearSky(runs: List<ActivitySummary>, year: Int, zone: TimeZone): YearSky {
    val days = LocalDate(year, 1, 1).daysUntil(LocalDate(year + 1, 1, 1)) - 1
    val there = runs.filter { it.sport == Sport.RUNNING }.map { it to ActivityFormat.localStart(it.startAt, it.utcOffsetS, zone) }.filter { it.second.year == year }
    val furthest = there.maxOfOrNull { it.first.distanceM ?: 0.0 }?.takeIf { it > 0 }
    val stars = there.map { (run, at) ->
        val meters = run.distanceM ?: 0.0
        RunStar(run.id, (at.date.dayOfYear - 1) / days.toFloat(), (at.hour + at.minute / 60f) / 24, if (furthest == null) 0f else sqrt(meters / furthest).toFloat(), at.month.ordinal, meters)
    }
    val months = (0..11).map { m -> stars.filter { it.month == m }.sumOf { it.meters } }
    val most = months.max()
    return YearSky(stars, months.map { if (most > 0) (it / most).toFloat() else 0f }, stars.maxByOrNull { it.meters }?.takeIf { stars.size > 1 && it.meters > 0 })
}
