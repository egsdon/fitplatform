package io.fitplatform.shared.film

import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.domain.ActivitySummary
import io.fitplatform.shared.activities.RouteGeometry
import io.fitplatform.shared.progress.YearMath
import io.fitplatform.shared.progress.YearRunning
import io.fitplatform.shared.progress.nearby
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.daysUntil

/** One run of the year's film: [day] days after its first day, and its route where the map shows it. */
class YearFilmRun(val day: Int, val meters: Double, val route: RouteGeometry?)

/** Where the year's film is at one moment. */
class YearMoment(val date: LocalDate, val runs: Int, val meters: Double)

/** A year of running in [Film.SECONDS]: its days pass evenly, and each run is drawn when its day comes. */
class YearFilm internal constructor(val running: YearRunning, val first: LocalDate, val days: Int, val runs: List<YearFilmRun>, val trophies: Int) {
    val year: Int get() = first.year

    /** From 0, not begun, to 1, there: how much of [run] is drawn at [u] of the film. */
    fun drawn(run: YearFilmRun, u: Float): Float = ((u * (1 + DRAW) - run.day.toFloat() / days) / DRAW).coerceIn(0f, 1f)

    fun at(u: Float): YearMoment {
        val passed = (u.coerceIn(0f, 1f) * days).toInt().coerceAtMost(days - 1)
        return YearMoment(
            date = LocalDate.fromEpochDays(first.toEpochDays() + passed),
            runs = runs.count { drawn(it, u) > 0f },
            meters = runs.sumOf { it.meters * drawn(it, u) },
        )
    }

    companion object {
        /** How long a run is drawn, as a share of the year. */
        const val DRAW = 0.045f

        /** Fewer runs than this make no film. */
        const val FEWEST = 3

        /** [running]'s year from the month of its first run on; null for every year at once, or without enough runs on one map. */
        fun of(all: List<ActivitySummary>, running: YearRunning, trophies: Int, zone: TimeZone, today: LocalDate): YearFilm? {
            val year = running.year ?: return null
            val dated = all.filter { it.sport == Sport.RUNNING }.map { it to YearMath.dayOf(it, zone) }.filter { it.second.year == year }.sortedBy { it.first.startAt }
            if (dated.size < FEWEST) return null
            val routes = nearby(dated.mapNotNull { (run, _) -> YearMath.route(run)?.let { run.id to it } }) { it.second }.toMap()
            if (routes.isEmpty()) return null
            val first = dated.first().second.let { LocalDate(year, it.month, 1) }
            val last = maxOf(dated.last().second, if (year == today.year) today else LocalDate(year, 12, 31))
            return YearFilm(running, first, first.daysUntil(last) + 1, dated.map { (run, day) -> YearFilmRun(first.daysUntil(day), run.distanceM ?: 0.0, routes[run.id]) }, trophies)
        }
    }
}
