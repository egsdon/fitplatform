package io.fitplatform.shared.trophies

import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.domain.ActivitySummary
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.shared.activities.ActivityFormat
import io.fitplatform.shared.calendar.TrainingFormat
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.number
import kotlinx.datetime.plus

/** What can be earned, from runs alone. The order is the order on the page among those not earned yet. */
enum class TrophyKind {
    TEN_K, HALF, MARATHON, TWO_HOURS, CLIMB,
    EARLY_BIRD, NIGHT_OWL, CHRISTMAS, NEW_YEAR,
    DAYS_7, WEEKS_12, MONTH_100, YEAR_1000, RUNS_100,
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
    fun all(runs: List<ActivitySummary>, zone: TimeZone, units: UnitSystem): List<Trophy> {
        val sorted = runs.filter { it.sport == Sport.RUNNING }.sortedBy { it.startAt }
            .map { Run(it, ActivityFormat.localStart(it.startAt, it.utcOffsetS, zone)) }
        val unit = if (units == UnitSystem.IMPERIAL) METERS_PER_MILE else 1000.0
        return listOf(
            atLeast(TrophyKind.TEN_K, sorted, 10_000.0) { it.distanceM },
            atLeast(TrophyKind.HALF, sorted, HALF_M) { it.distanceM },
            atLeast(TrophyKind.MARATHON, sorted, MARATHON_M) { it.distanceM },
            atLeast(TrophyKind.TWO_HOURS, sorted, 2 * 3600.0, slack = 1.0) { it.movingS ?: it.elapsedS },
            atLeast(TrophyKind.CLIMB, sorted, 500.0, slack = 1.0) { it.totalAscentM },
            first(TrophyKind.EARLY_BIRD, sorted) { it.hour in 3..5 },
            first(TrophyKind.NIGHT_OWL, sorted) { it.hour >= 21 || it.hour < 3 },
            first(TrophyKind.CHRISTMAS, sorted) { it.month.number == 12 && it.day == 25 },
            first(TrophyKind.NEW_YEAR, sorted) { it.month.number == 1 && it.day == 1 },
            inARow(TrophyKind.DAYS_7, sorted, 7, DatePeriod(days = 1)) { it },
            inARow(TrophyKind.WEEKS_12, sorted, 12, DatePeriod(days = 7)) { TrainingFormat.monday(it) },
            within(TrophyKind.MONTH_100, sorted, 100 * unit) { it.year * 100 + it.month.number },
            within(TrophyKind.YEAR_1000, sorted, 1000 * unit) { it.year },
            count(sorted, 100),
        )
    }

    /** Earned ones not seen on the trophies page yet, newest first. */
    fun unseen(trophies: List<Trophy>, seen: Set<String>): List<Trophy> =
        trophies.filter { it.earned && it.kind.name !in seen }.sortedByDescending { it.on }

    /** The trophies [run] earned: those first earned by it. */
    fun earnedBy(trophies: List<Trophy>, runId: String): List<Trophy> = trophies.filter { it.runId == runId }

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

    private fun count(runs: List<Run>, goal: Int): Trophy {
        val made = runs.getOrNull(goal - 1) ?: return Trophy(TrophyKind.RUNS_100, best = runs.size.toDouble(), goal = goal.toDouble())
        return Trophy(TrophyKind.RUNS_100, made.local.date, made.summary.id)
    }

    const val HALF_M = 21_097.5
    const val MARATHON_M = 42_195.0
    private const val METERS_PER_MILE = 1609.344
}
