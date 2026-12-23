package io.fitplatform.backend.training.engine

import io.fitplatform.contracts.api.plan.PlanLengthDto
import io.fitplatform.contracts.api.plan.PlanLengthReason
import kotlin.math.ceil
import kotlin.math.max

/**
 * How long to train for a race: the longest of three answers.
 *
 * - What is usual for the distance ([usual]), a coaching convention.
 * - How long this generator's own rules need to bring the runner's week and long run to what the distance asks for.
 * - With a target time, how far it is from what the runner shows now, in points of VO2max as the Daniels-Gilbert
 *   equations read both, at [WEEKS_PER_POINT]. Daniels raises a runner by one point after four to six weeks of steady
 *   training; in a trial, recreational runners gained about two to three in ten weeks (Munoz et al., 2014).
 *
 * People differ a lot, so this is where the race day starts, never a limit.
 */
object PlanLength {
    const val WEEKS_PER_POINT = 5.0

    fun usual(goal: PlanGoal): Int = when (goal) {
        PlanGoal.FIRST_FIVE_K -> 9
        PlanGoal.FIVE_K -> 8
        PlanGoal.TEN_K -> 10
        PlanGoal.HALF_MARATHON -> 12
        PlanGoal.MARATHON -> 16
        PlanGoal.GENERAL_FITNESS -> 12
    }

    fun of(goal: PlanGoal, targetTimeSeconds: Int?, now: RunningFitness?, weeklySeconds: Int, longestSeconds: Int): PlanLengthDto {
        val usual = usual(goal)
        val ready = max(usual, volumeWeeks(goal, weeklySeconds, longestSeconds)).coerceAtMost(LONGEST)
        val byRunning = PlanLengthDto(ready, if (ready > usual) PlanLengthReason.VOLUME else PlanLengthReason.USUAL)
        val meters = goal.raceMeters
        if (targetTimeSeconds == null || meters == null) return byRunning
        val needed = RunningFitness.fromPerformance(meters.toDouble(), targetTimeSeconds.toDouble())
        if (now == null || needed == null) return byRunning.copy(reason = PlanLengthReason.UNKNOWN_LEVEL)
        val weeks = ceil((needed.vo2max - now.vo2max) * WEEKS_PER_POINT).toInt() + goal.taperWeeks
        return when {
            weeks > LONGEST -> PlanLengthDto(LONGEST, PlanLengthReason.TOO_FAR)
            weeks > ready -> PlanLengthDto(weeks, PlanLengthReason.TARGET)
            else -> byRunning
        }
    }

    /** One less than a plan may have: the week it starts in is rarely a whole one. */
    private const val LONGEST = PlanGenerator.MAX_RACE_WEEKS - 1

    /** Weeks until the week and the long run are what the goal asks for, every fourth one for recovery, and the taper. */
    private fun volumeWeeks(goal: PlanGoal, weeklySeconds: Int, longestSeconds: Int): Int {
        var week = max(weeklySeconds, PlanGenerator.MIN_START_WEEKLY).toDouble()
        var long = max(longestSeconds, PlanGenerator.MIN_LONG)
        var loading = 0
        while (week < (goal.recommendedPeakSeconds ?: 0) || long < (goal.recommendedLongRunSeconds ?: 0)) {
            week *= PlanGenerator.GROWTH
            long = PlanGenerator.longestNext(long)
            loading++
        }
        return loading + loading / 3 + goal.taperWeeks
    }
}
