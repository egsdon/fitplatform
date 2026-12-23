package io.fitplatform.shared.trophies

import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.streets.StreetRunDto
import io.fitplatform.contracts.api.streets.TownStreetsDto
import io.fitplatform.domain.ActivitySummary
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.domain.Place
import io.fitplatform.shared.activities.ActivityFormat
import io.fitplatform.shared.calendar.TrainingFormat
import io.fitplatform.shared.sky.startPlace
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.daysUntil
import kotlinx.datetime.number
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime

/** What can be earned, from runs alone. The order is the order on the page among those not earned yet. */
enum class TrophyKind {
    FIVE_K, TEN_K, HALF, THIRTY_K, MARATHON, TWO_HOURS, CLIMB, EVEREST,
    EARLY_BIRD, LUNCH, NIGHT_OWL,
    NEW_YEAR, VALENTINE, LONGEST_DAY, HALLOWEEN, CHRISTMAS, FRIDAY_13,
    WEEKEND, DOUBLE, DAYS_7, WEEKS_12, WEEKS_52, MONTHS_12,
    RUNS_10, RUNS_100, RUNS_500, MONTH_100, MONTH_200, YEAR_1000, TOTAL_5000,
    COMEBACK, PLACES_5,
    NEW_5K, STREETS_50, TOWN_10, TOWN_50, TOWN_95;

    /** For a part of the town: how much of it, 0 to 1. */
    val ofTown: Double? get() = when (this) {
        TOWN_10 -> 0.10
        TOWN_50 -> 0.50
        TOWN_95 -> 0.95
        else -> null
    }
}

/**
 * A trophy: earned on [on] by the run [runId] (the one that made it, such as the seventh day), or not yet, with the
 * [best] so far out of [goal] where there is a way to get closer. Distances in metres, times in seconds.
 */
data class Trophy(val kind: TrophyKind, val on: LocalDate? = null, val runId: String? = null, val best: Double = 0.0, val goal: Double = 0.0) {
    val earned: Boolean get() = on != null

    /** How far along, 0 to 1; 0 for one that is earned in one go or not at all, such as a run on 25 December. */
    val share: Float get() = when {
        earned -> 1f
        goal <= 0.0 -> 0f
        else -> (best / goal).coerceIn(0.0, 1.0).toFloat()
    }
}

/** Trophies worked out on the phone from the runs saved on it: facts about those runs, nothing estimated. */
object TrophyMath {
    /** [town]: its streets as last fetched, for the trophies about them; null when never. */
    fun all(runs: List<ActivitySummary>, zone: TimeZone, units: UnitSystem, town: TownStreetsDto? = null): List<Trophy> {
        val sorted = runs.filter { it.sport == Sport.RUNNING }.sortedBy { it.startAt }
            .map { Run(it, ActivityFormat.localStart(it.startAt, it.utcOffsetS, zone)) }
        val unit = if (units == UnitSystem.IMPERIAL) METERS_PER_MILE else 1000.0
        return listOf(
            atLeast(TrophyKind.FIVE_K, sorted, 5_000.0) { it.distanceM },
            atLeast(TrophyKind.TEN_K, sorted, 10_000.0) { it.distanceM },
            atLeast(TrophyKind.HALF, sorted, HALF_M) { it.distanceM },
            atLeast(TrophyKind.THIRTY_K, sorted, 30_000.0) { it.distanceM },
            atLeast(TrophyKind.MARATHON, sorted, MARATHON_M) { it.distanceM },
            atLeast(TrophyKind.TWO_HOURS, sorted, 2 * 3600.0, slack = 1.0) { it.movingS ?: it.elapsedS },
            atLeast(TrophyKind.CLIMB, sorted, 500.0, slack = 1.0) { it.totalAscentM },
            total(TrophyKind.EVEREST, sorted, EVEREST_M) { it.totalAscentM },
            first(TrophyKind.EARLY_BIRD, sorted) { it.hour in 3..5 },
            first(TrophyKind.NIGHT_OWL, sorted) { it.hour >= 21 || it.hour < 3 },
            first(TrophyKind.LUNCH, sorted) { it.hour in 12..13 },
            first(TrophyKind.NEW_YEAR, sorted) { it.month.number == 1 && it.day == 1 },
            first(TrophyKind.VALENTINE, sorted) { it.month.number == 2 && it.day == 14 },
            first(TrophyKind.LONGEST_DAY, sorted) { it.month.number == 6 && it.day == 21 },
            first(TrophyKind.HALLOWEEN, sorted) { it.month.number == 10 && it.day == 31 },
            first(TrophyKind.CHRISTMAS, sorted) { it.month.number == 12 && it.day == 25 },
            first(TrophyKind.FRIDAY_13, sorted) { it.day == 13 && it.dayOfWeek == DayOfWeek.FRIDAY },
            // The Saturday before a Sunday's run had one too.
            after(TrophyKind.WEEKEND, sorted) { last, now -> now.dayOfWeek == DayOfWeek.SUNDAY && last.daysUntil(now) == 1 },
            after(TrophyKind.DOUBLE, sorted, sameDay = true) { last, now -> last == now },
            after(TrophyKind.COMEBACK, sorted) { last, now -> last.daysUntil(now) >= BREAK_DAYS },
            inARow(TrophyKind.DAYS_7, sorted, 7, DatePeriod(days = 1)) { it },
            inARow(TrophyKind.WEEKS_12, sorted, 12, DatePeriod(days = 7)) { TrainingFormat.monday(it) },
            inARow(TrophyKind.WEEKS_52, sorted, 52, DatePeriod(days = 7)) { TrainingFormat.monday(it) },
            everyMonth(sorted),
            within(TrophyKind.MONTH_200, sorted, 200 * unit) { it.year * 100 + it.month.number },
            within(TrophyKind.MONTH_100, sorted, 100 * unit) { it.year * 100 + it.month.number },
            within(TrophyKind.YEAR_1000, sorted, 1000 * unit) { it.year },
            total(TrophyKind.TOTAL_5000, sorted, 5000 * unit) { it.distanceM },
            total(TrophyKind.RUNS_10, sorted, 10.0) { 1.0 },
            total(TrophyKind.RUNS_100, sorted, 100.0) { 1.0 },
            total(TrophyKind.RUNS_500, sorted, 500.0) { 1.0 },
            places(sorted),
            street(TrophyKind.NEW_5K, town, zone, 5_000.0, town?.runs?.maxOfOrNull { it.newM }) { it.newM },
            street(TrophyKind.STREETS_50, town, zone, 50.0, town?.streetsRan) { it.streetsRan },
            street(TrophyKind.TOWN_10, town, zone, 0.10 * (town?.totalM ?: 0), town?.ranM) { it.ranM },
            street(TrophyKind.TOWN_50, town, zone, 0.50 * (town?.totalM ?: 0), town?.ranM) { it.ranM },
            street(TrophyKind.TOWN_95, town, zone, 0.95 * (town?.totalM ?: 0), town?.ranM) { it.ranM },
        ).sortedBy { it.kind }
    }

    /** Earned ones not seen on the trophies page yet, newest first. */
    fun unseen(trophies: List<Trophy>, seen: Set<String>): List<Trophy> =
        trophies.filter { it.earned && it.kind.name !in seen }.sortedByDescending { it.on }

    /** The trophies a run earned: those first earned by it, its longest distance before all else. */
    fun earnedBy(trophies: List<Trophy>, runId: String): List<Trophy> =
        trophies.filter { it.runId == runId }.sortedBy { if (it.kind in DISTANCES) -DISTANCES.indexOf(it.kind) else 1 }

    private val DISTANCES = listOf(TrophyKind.FIVE_K, TrophyKind.TEN_K, TrophyKind.HALF, TrophyKind.THIRTY_K, TrophyKind.MARATHON)

    private class Run(val summary: ActivitySummary, val local: LocalDateTime)

    /** One run of at least [goal], give or take [slack]: a 10K race the watch measured as 9.98 km is a 10K. */
    private fun atLeast(kind: TrophyKind, runs: List<Run>, goal: Double, slack: Double = 0.995, value: (ActivitySummary) -> Double?): Trophy {
        val made = runs.firstOrNull { (value(it.summary) ?: 0.0) >= goal * slack }
            ?: return Trophy(kind, best = runs.maxOfOrNull { value(it.summary) ?: 0.0 } ?: 0.0, goal = goal)
        return Trophy(kind, made.local.date, made.summary.id)
    }

    private fun first(kind: TrophyKind, runs: List<Run>, test: (LocalDateTime) -> Boolean): Trophy =
        runs.firstOrNull { test(it.local) }?.let { Trophy(kind, it.local.date, it.summary.id) } ?: Trophy(kind)

    /** Runs on [goal] days (or weeks: [step] apart) in a row; [key] is the day or week a run's day counts for. */
    private fun inARow(kind: TrophyKind, runs: List<Run>, goal: Int, step: DatePeriod, key: (LocalDate) -> LocalDate): Trophy {
        var best = 0
        var streak = 0
        var last: LocalDate? = null
        for (run in runs) {
            val at = key(run.local.date)
            if (at == last) continue
            streak = if (last != null && last.plus(step) == at) streak + 1 else 1
            last = at
            best = maxOf(best, streak)
            if (streak >= goal) return Trophy(kind, run.local.date, run.summary.id)
        }
        return Trophy(kind, best = best.toDouble(), goal = goal.toDouble())
    }

    /** [goal] metres in one month or year, [period] naming which. */
    private fun within(kind: TrophyKind, runs: List<Run>, goal: Double, period: (LocalDateTime) -> Int): Trophy {
        val totals = mutableMapOf<Int, Double>()
        for (run in runs) {
            val p = period(run.local)
            val total = (totals[p] ?: 0.0) + (run.summary.distanceM ?: 0.0)
            totals[p] = total
            if (total >= goal) return Trophy(kind, run.local.date, run.summary.id)
        }
        return Trophy(kind, best = totals.values.maxOrNull() ?: 0.0, goal = goal)
    }

    /** [goal] of something over all runs together. */
    private fun total(kind: TrophyKind, runs: List<Run>, goal: Double, value: (ActivitySummary) -> Double?): Trophy {
        var sum = 0.0
        for (run in runs) {
            sum += value(run.summary) ?: 0.0
            if (sum >= goal) return Trophy(kind, run.local.date, run.summary.id)
        }
        return Trophy(kind, best = sum, goal = goal)
    }

    /** The first run whose day, after the day of the run before it, passes [test]; two runs on one day count as one unless [sameDay]. */
    private fun after(kind: TrophyKind, runs: List<Run>, sameDay: Boolean = false, test: (LocalDate, LocalDate) -> Boolean): Trophy {
        val days = if (sameDay) runs else runs.distinctBy { it.local.date }
        val made = days.zipWithNext().firstOrNull { (last, now) -> test(last.local.date, now.local.date) }?.second ?: return Trophy(kind)
        return Trophy(kind, made.local.date, made.summary.id)
    }

    /** A run in each month of one year. */
    private fun everyMonth(runs: List<Run>): Trophy {
        val months = mutableMapOf<Int, MutableSet<Int>>()
        for (run in runs) {
            val year = months.getOrPut(run.local.year) { mutableSetOf() }
            year += run.local.month.number
            if (year.size == 12) return Trophy(TrophyKind.MONTHS_12, run.local.date, run.summary.id)
        }
        return Trophy(TrophyKind.MONTHS_12, best = (months.values.maxOfOrNull { it.size } ?: 0).toDouble(), goal = 12.0)
    }

    /** Runs that started in five places, each [APART_KM] or more from the others: other towns, not other streets. */
    private fun places(runs: List<Run>): Trophy {
        val seen = mutableListOf<Place>()
        for (run in runs) {
            val place = run.summary.startPlace() ?: continue
            if (seen.any { it.kmTo(place) < APART_KM }) continue
            seen += place
            if (seen.size == PLACES) return Trophy(TrophyKind.PLACES_5, run.local.date, run.summary.id)
        }
        return Trophy(TrophyKind.PLACES_5, best = seen.size.toDouble(), goal = PLACES.toDouble())
    }

    /** Near enough for towns: a degree is 111 km, and less from east to west away from the equator. */
    private fun Place.kmTo(other: Place): Double {
        val east = (abs(longitude - other.longitude).let { minOf(it, 360 - it) }) * cos((latitude + other.latitude) / 2 * PI / 180)
        return 111.2 * hypot(latitude - other.latitude, east)
    }

    /** The first run in town after which [value] was at least [goal]; [best] is where it stands. */
    private fun street(kind: TrophyKind, town: TownStreetsDto?, zone: TimeZone, goal: Double, best: Int?, value: (StreetRunDto) -> Int?): Trophy {
        val made = if (goal <= 0) null else town?.runs?.sortedBy { it.startAt }?.firstOrNull { (value(it) ?: 0) >= goal }
        return if (made != null) Trophy(kind, made.startAt.toLocalDateTime(zone).date, made.activityId) else Trophy(kind, best = (best ?: 0).toDouble(), goal = goal)
    }

    /** As high as Mount Everest, in metres. */
    const val EVEREST_M = 8_849.0
    const val PLACES = 5
    const val APART_KM = 25.0
    private const val BREAK_DAYS = 30

    const val HALF_M = 21_097.5
    const val MARATHON_M = 42_195.0
    private const val METERS_PER_MILE = 1609.344
}
