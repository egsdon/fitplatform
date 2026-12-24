package io.fitplatform.backend.training.engine

import io.fitplatform.contracts.api.plan.PlanEffort
import io.fitplatform.contracts.api.plan.PlanFocus
import io.fitplatform.contracts.api.plan.PlanWeakSpot
import io.fitplatform.contracts.api.plan.TimeAway
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import kotlin.math.max
import kotlin.math.min

/** The kinds of harder runs. */
internal enum class Hard { HILLS, FAST, INTERVALS, THRESHOLD, RACE_PACE }

/**
 * What one runner's purpose and wishes make of the rules of [PlanGenerator]: how fast weeks grow and how far, which
 * harder runs come when, and how many. It only chooses within the limits that keep every plan safe; without a purpose
 * or wishes it is the plan everyone had before. Where the numbers come from is in
 * docs/superpowers/specs/2026-12-24-plans-that-fit-design.md.
 */
internal class PlanShape private constructor(private val inputs: PlanInputs) {
    private val goal = inputs.goal
    private val focus = inputs.focus
    private val wishes = inputs.wishes

    /** Something hurts: no wish for more weighs against it. */
    private val effort = if (wishes.hurts) PlanEffort.EASIER else wishes.effort

    private val firstMonday = PlanGenerator.monday(inputs.startDate)

    /** The weekly running time the plan starts from. */
    val startWeeklySeconds: Int = max(
        PlanGenerator.MIN_START_WEEKLY,
        if (focus == PlanFocus.COMEBACK && inputs.fromWeek == 0) {
            max(inputs.currentWeeklySeconds, (inputs.usualWeeklySeconds!! * shareAfter(inputs.away!!)).toInt())
        } else {
            inputs.currentWeeklySeconds
        },
    )

    /** What the weeks build to at most; someone who runs more already keeps their volume. */
    val peakCapSeconds: Int = max(
        startWeeklySeconds,
        when (focus) {
            PlanFocus.MAINTAIN -> 0
            PlanFocus.COMEBACK -> inputs.usualWeeklySeconds!!
            PlanFocus.ENDURANCE -> 7 * HOUR
            else -> goal.peakCapSeconds
        },
    )

    val longCapSeconds: Int = when (focus) {
        PlanFocus.ENDURANCE -> LONGEST
        // As long as it is now, however long that is.
        PlanFocus.MAINTAIN -> inputs.longestRecentRunSeconds.coerceIn(goal.longRunCapSeconds, LONGEST)
        else -> goal.longRunCapSeconds
    }

    /** The long run's part of the week. */
    val longShare: Double = run {
        val like = if (focus == PlanFocus.ENDURANCE) PlanGoal.HALF_MARATHON else goal
        val share = PlanGenerator.longShare(like, inputs.runDaysPerWeek)
        if (wishes.weakSpot == PlanWeakSpot.DISTANCE) min(0.50, share + 0.05) else share
    }

    /**
     * The most the long run takes of a week of [target] seconds: its share, or as long as it already is while that is no
     * more than half. After a break, or when something hurts, only its share.
     */
    fun longMost(target: Double): Double {
        val share = longShare * target
        if (focus == PlanFocus.COMEBACK || wishes.hurts) return share
        return max(share, min(KEEPS_SHARE * target, inputs.longestRecentRunSeconds.toDouble()))
    }

    /** The most harder runs in a week. */
    private val most = if (effort == PlanEffort.EASIER || focus == PlanFocus.COMEBACK) 1 else 2

    /** The Monday from which harder runs may come: the second one, later after a break or when something hurts. */
    private val quietUntil: LocalDate = inputs.quietUntil ?: firstMonday.plus(
        7 * max(
            if (wishes.hurts) HURTS_WEEKS else 1,
            if (focus == PlanFocus.COMEBACK) quietAfter(inputs.away!!) else 1,
        ),
        DateTimeUnit.DAY,
    )

    /** After a long break the first weeks run and walk in turns. */
    fun walks(week: Int): Boolean = focus == PlanFocus.COMEBACK && inputs.away == TimeAway.LONGER && week < WALK_WEEKS

    fun quiet(week: Int): Boolean = firstMonday.plus(week * 7, DateTimeUnit.DAY) < quietUntil

    val strides: Boolean get() = !wishes.hurts

    /** The most any run but the long one may take. */
    val maxRunSeconds: Int? get() = wishes.maxRunSeconds

    /** What a loading week aims at after a week of [most] seconds. Never under five minutes more: less would round to nothing. */
    fun next(most: Int, phase: WeekPhase): Double {
        if (focus == PlanFocus.MAINTAIN) return most.toDouble()
        val growth = when (effort) {
            PlanEffort.EASIER -> 1.05
            PlanEffort.BALANCED -> PlanGenerator.GROWTH
            PlanEffort.HARDER -> PlanGenerator.MAX_GROWTH
        }
        // The repeats get longer and more: the week grows half as fast meanwhile.
        val sharper = phase == WeekPhase.BUILD && (focus == PlanFocus.VO2MAX || focus == PlanFocus.SPEED)
        val aim = most * if (sharper) 1 + (growth - 1) / 2 else growth
        return min(most * PlanGenerator.MAX_GROWTH, max(aim, most + 300.0))
    }

    /** How many of [weeks] without a race are base. */
    fun baseWeeks(weeks: Int): Int = when (focus) {
        PlanFocus.VO2MAX, PlanFocus.SPEED -> max(1, weeks / 3)
        PlanFocus.COMEBACK -> weeks - weeks / 3
        else -> weeks - weeks / 2
    }

    /** The harder runs of the [week]th week of [phase], the one that matters most first. */
    fun hard(phase: WeekPhase, week: Int): List<Hard> {
        val kinds = when (phase) {
            WeekPhase.RECOVERY, WeekPhase.RACE -> emptyList()
            WeekPhase.BASE -> listOf(base(week))
            WeekPhase.BUILD -> build(week)
            WeekPhase.PEAK -> peak(week)
            WeekPhase.TAPER -> listOf(Hard.RACE_PACE)
        }
        return kinds.map(::instead).take(most).take(inputs.runDaysPerWeek - 2)
    }

    private val worksOnSpeed = focus == PlanFocus.SPEED || wishes.weakSpot == PlanWeakSpot.SPEED

    private fun base(week: Int): Hard {
        val odd = week % 2 == 1
        return when {
            worksOnSpeed -> if (odd) Hard.HILLS else Hard.FAST
            wishes.weakSpot == PlanWeakSpot.DISTANCE -> Hard.THRESHOLD
            focus == PlanFocus.MAINTAIN -> if (odd) Hard.INTERVALS else Hard.THRESHOLD
            else -> if (odd) Hard.HILLS else Hard.THRESHOLD
        }
    }

    private fun build(week: Int): List<Hard> {
        val odd = week % 2 == 1
        val runs = inputs.runDaysPerWeek
        // A second one from five runs a week to a race or for a purpose that lives of them, from four when asked to be pushed.
        val sharp = goal.isRace || focus == PlanFocus.VO2MAX || focus == PlanFocus.SPEED
        val two = if (effort == PlanEffort.HARDER) runs >= 4 else runs >= 5 && sharp
        val (first, second) = when (focus) {
            PlanFocus.VO2MAX -> Hard.INTERVALS to if (effort == PlanEffort.HARDER && odd) Hard.INTERVALS else Hard.THRESHOLD
            PlanFocus.SPEED -> (if (odd) Hard.INTERVALS else Hard.FAST) to Hard.THRESHOLD
            PlanFocus.ENDURANCE -> Hard.THRESHOLD to Hard.HILLS
            else -> {
                val speedFirst = when (wishes.weakSpot) {
                    PlanWeakSpot.SPEED -> true
                    PlanWeakSpot.DISTANCE -> false
                    null -> goal == PlanGoal.FIVE_K
                }
                val both = if (speedFirst) Hard.INTERVALS to Hard.THRESHOLD else Hard.THRESHOLD to Hard.INTERVALS
                if (two) return listOf(both.first, both.second)
                // In turn; what is harder for them two weeks in three.
                val other = if (wishes.weakSpot == null) odd else week % 3 == 2
                return listOf(if (other) both.second else both.first)
            }
        }
        return if (two) listOf(first, second) else listOf(first)
    }

    private fun peak(week: Int): List<Hard> {
        val both = when (goal) {
            PlanGoal.FIVE_K -> listOf(Hard.RACE_PACE, Hard.THRESHOLD)
            PlanGoal.TEN_K -> listOf(Hard.RACE_PACE, if (week % 2 == 0) Hard.THRESHOLD else Hard.INTERVALS)
            else -> if (wishes.weakSpot == PlanWeakSpot.SPEED) listOf(Hard.INTERVALS, Hard.THRESHOLD) else listOf(Hard.THRESHOLD, Hard.INTERVALS)
        }
        return if (inputs.runDaysPerWeek >= 4) both else both.take(1)
    }

    /** What comes in the place of a kind of run they can't or shouldn't do. */
    private fun instead(kind: Hard): Hard = when {
        wishes.hurts && (kind == Hard.HILLS || kind == Hard.FAST) -> Hard.THRESHOLD
        !wishes.hills && kind == Hard.HILLS -> Hard.FAST
        else -> kind
    }

    /** VO2max plans have longer interval runs: [share of the week, least, most]. */
    val intervalWork: Triple<Double, Int, Int> =
        if (focus == PlanFocus.VO2MAX) Triple(0.10, 12 * MINUTE, 24 * MINUTE)
        else Triple(PlanGenerator.INTERVAL_SHARE, PlanGenerator.INTERVAL_WORK_MIN, PlanGenerator.INTERVAL_WORK_MAX)

    companion object {
        fun of(inputs: PlanInputs) = PlanShape(inputs)

        private const val MINUTE = 60
        private const val HOUR = 3600
        private const val LONGEST = 150 * MINUTE
        private const val KEEPS_SHARE = 0.5

        /** Weeks without a harder run when something hurts. */
        const val HURTS_WEEKS = 3
        const val WALK_WEEKS = 2

        /** The least time that leaves room for a warm-up, a harder run and a cool-down. */
        val MAX_RUN_RANGE = 45 * MINUTE..4 * HOUR

        /** The part of the usual week to come back at. A careful choice: no trial compares them. */
        private fun shareAfter(away: TimeAway) = when (away) {
            TimeAway.WEEKS -> 0.60
            TimeAway.MONTHS -> 0.50
            TimeAway.LONGER -> 0.35
        }

        private fun quietAfter(away: TimeAway) = when (away) {
            TimeAway.WEEKS -> 2
            TimeAway.MONTHS -> 3
            TimeAway.LONGER -> 4
        }
    }
}
