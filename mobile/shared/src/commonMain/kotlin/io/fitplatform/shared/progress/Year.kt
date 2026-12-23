package io.fitplatform.shared.progress

import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.domain.ActivitySummary
import io.fitplatform.shared.activities.ActivityFormat
import io.fitplatform.shared.activities.RouteGeometry
import io.fitplatform.shared.activities.decodePolyline
import kotlinx.datetime.LocalDate
import kotlinx.datetime.Month
import kotlinx.datetime.TimeZone

/** One bar of the year: a month of it, or one year of all of them ([month] null). */
data class YearPeriod(val year: Int, val month: Month?, val runs: Int, val meters: Double, val seconds: Double)

/**
 * Your running in one year, or in every year ([year] null), added up on the phone from the runs it keeps. A run counts
 * in the year and month it started in, by the clock where it was run.
 */
data class YearRunning(
    val year: Int?,
    /** The first year with a run. */
    val since: Int,
    val runs: Int,
    val meters: Double,
    /** Time moving where it is known, else the whole time. */
    val seconds: Double,
    /** Null when none of the runs recorded its climb. */
    val climbedM: Double?,
    /** Days with a run. */
    val days: Int,
    /** The furthest run; null when none has a distance. */
    val longest: ActivitySummary?,
    /** The months up to the last with a run or this one; for every year, the years from the first to this one. */
    val periods: List<YearPeriod>,
    /** Which of [periods] is still going on; null in a year that is over. */
    val ongoing: Int?,
)

internal object YearMath {
    /** Runs on a treadmill or indoors: the watch's GPS says nothing about where they were. */
    private val INDOORS = setOf("TREADMILL", "INDOOR_RUNNING", "VIRTUAL_ACTIVITY")

    fun dayOf(a: ActivitySummary, zone: TimeZone): LocalDate = ActivityFormat.localStart(a.startAt, a.utcOffsetS, zone).date

    /** The years with a run, newest first. */
    fun years(runs: List<ActivitySummary>, zone: TimeZone): List<Int> =
        runs.filter { it.sport == Sport.RUNNING }.map { dayOf(it, zone).year }.distinct().sortedDescending()

    /** [year]'s running, or every year's for null; null when there is no run at all. */
    fun running(runs: List<ActivitySummary>, year: Int?, zone: TimeZone, today: LocalDate): YearRunning? {
        val dated = runs.filter { it.sport == Sport.RUNNING }.map { it to dayOf(it, zone) }
        if (dated.isEmpty()) return null
        val since = dated.minOf { it.second.year }
        val shown = if (year == null) dated else dated.filter { it.second.year == year }
        val periods = if (year == null) {
            (since..maxOf(today.year, dated.maxOf { it.second.year })).map { y -> period(y, null, shown.filter { it.second.year == y }) }
        } else {
            val last = maxOf(
                if (year == today.year) today.month.ordinal else if (year < today.year) Month.DECEMBER.ordinal else 0,
                shown.maxOfOrNull { it.second.month.ordinal } ?: 0,
            )
            Month.entries.take(last + 1).map { m -> period(year, m, shown.filter { it.second.month == m }) }
        }
        val ongoing = when (year) {
            null -> periods.indexOfFirst { it.year == today.year }.takeIf { it >= 0 }
            today.year -> periods.indexOfFirst { it.month == today.month }.takeIf { it >= 0 }
            else -> null
        }
        val list = shown.map { it.first }
        return YearRunning(
            year = year,
            since = since,
            runs = list.size,
            meters = list.sumOf { it.distanceM ?: 0.0 },
            seconds = list.sumOf { time(it) },
            climbedM = list.mapNotNull { it.totalAscentM }.takeIf { it.isNotEmpty() }?.sum(),
            days = shown.map { it.second }.distinct().size,
            longest = list.filter { (it.distanceM ?: 0.0) > 0 }.maxByOrNull { it.distanceM!! },
            periods = periods,
            ongoing = ongoing,
        )
    }

    /** The routes run outdoors in [year] (every year for null), newest first, at most [most]. */
    fun routes(runs: List<ActivitySummary>, year: Int?, zone: TimeZone, most: Int = MOST_ROUTES): List<RouteGeometry> = withRoutes(runs, year, zone, most).map { it.second }

    /** The same with their runs. */
    fun withRoutes(runs: List<ActivitySummary>, year: Int?, zone: TimeZone, most: Int = MOST_ROUTES): List<Pair<ActivitySummary, RouteGeometry>> =
        runs.asSequence()
            .filter { it.sport == Sport.RUNNING }
            .filter { year == null || dayOf(it, zone).year == year }
            .sortedByDescending { it.startAt }
            .mapNotNull { run -> route(run)?.let { run to it } }
            .take(most)
            .toList()

    /** Where [run] went; null indoors or without a map. */
    fun route(run: ActivitySummary): RouteGeometry? = run.polyline?.takeIf { run.subSport !in INDOORS }?.let { RouteGeometry.of(decodePolyline(it)) }

    private fun time(a: ActivitySummary): Double = a.movingS ?: a.elapsedS ?: 0.0

    private fun period(year: Int, month: Month?, runs: List<Pair<ActivitySummary, LocalDate>>) = YearPeriod(
        year = year,
        month = month,
        runs = runs.size,
        meters = runs.sumOf { it.first.distanceM ?: 0.0 },
        seconds = runs.sumOf { time(it.first) },
    )

    /** One map of more than this many lines takes long to draw and shows nothing new. */
    const val MOST_ROUTES = 1000
}
