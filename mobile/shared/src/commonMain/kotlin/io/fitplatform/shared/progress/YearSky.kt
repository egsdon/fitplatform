package io.fitplatform.shared.progress

import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.domain.ActivitySummary
import io.fitplatform.shared.activities.ActivityFormat
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.daysUntil
import kotlin.math.hypot
import kotlin.math.sqrt

/** A run on the year's sky: [x] of the year gone, [y] down from the year's longest at the top, [size] beside it, in [month], 0 for January. */
data class RunStar(val id: String, val x: Float, val y: Float, val size: Float, val month: Int, val meters: Double)

/** A year's runs as stars, over its [months] as a skyline: the metres run in each. */
data class YearSky(val stars: List<RunStar>, val months: List<Double>, /** Null until there is another to be longer than. */ val longest: RunStar?) {
    /** The star nearest to a finger on a sky [width] and [height] large, no further from it than [reach]. */
    fun at(x: Float, y: Float, width: Float, height: Float, reach: Float): RunStar? {
        fun away(s: RunStar) = hypot(s.x * width - x, s.y * height - y)
        return stars.minByOrNull(::away)?.takeIf { away(it) <= reach }
    }

    /** A month's house beside the highest. */
    fun high(month: Int): Float = months.max().let { if (it > 0) (months[month] / it).toFloat() else 0f }

    /** The month under a finger on a skyline [width] wide, if it had a run. */
    fun monthAt(x: Float, width: Float): Int? = (x / width * 12).toInt().coerceIn(0, 11).takeIf { months[it] > 0 }

    /** The next month with a run on the way from [from] to [to]. */
    fun monthTowards(from: Int, to: Int): Int? = (if (to > from) to..11 else to downTo 0).firstOrNull { it in 0..11 && months[it] > 0 }

    /** The longest run of each month, through the year; empty until there are enough for a figure. */
    val constellation: List<RunStar> = stars.filter { it.meters > 0 }.groupBy { it.month }.map { (_, runs) -> runs.maxBy { it.meters } }.sortedBy { it.x }.takeIf { it.size >= FIGURE }.orEmpty()

    val lastMonth: Int? get() = months.indexOfLast { it > 0 }.takeIf { it >= 0 }

    companion object {
        /** Two stars are only a line. */
        private const val FIGURE = 3
        val Empty = YearSky(emptyList(), List(12) { 0.0 }, null)
    }
}

/** The runs of [year], each by the clock where it was run. */
fun yearSky(runs: List<ActivitySummary>, year: Int, zone: TimeZone): YearSky {
    val days = LocalDate(year, 1, 1).daysUntil(LocalDate(year + 1, 1, 1)) - 1
    val there = runs.filter { it.sport == Sport.RUNNING }.map { it to ActivityFormat.localStart(it.startAt, it.utcOffsetS, zone) }.filter { it.second.year == year }
    val furthest = there.maxOfOrNull { it.first.distanceM ?: 0.0 }?.takeIf { it > 0 }
    val stars = there.map { (run, at) ->
        val meters = run.distanceM ?: 0.0
        val share = if (furthest == null) 0.0 else meters / furthest
        RunStar(run.id, (at.date.dayOfYear - 1) / days.toFloat(), 1 - share.toFloat(), sqrt(share).toFloat(), at.month.ordinal, meters)
    }
    val months = (0..11).map { m -> stars.filter { it.month == m }.sumOf { it.meters } }
    return YearSky(stars, months, stars.maxByOrNull { it.meters }?.takeIf { stars.size > 1 && it.meters > 0 })
}
