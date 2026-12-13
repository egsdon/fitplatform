package io.fitplatform.backend.training.matching

import io.fitplatform.contracts.api.plan.ScheduledWorkoutDto
import io.fitplatform.contracts.workout.WorkoutEstimate
import kotlin.math.max
import kotlin.math.min

/**
 * Which planned workout an activity was (docs/04 §4.5, steps 1 and 3). The candidates are planned workouts of the
 * same sport, not matched to another activity. Until workouts are published to the watch (Phase 5), there is no
 * tag in the file to match on exactly, so this goes by the day, the size and the laps.
 */
object WorkoutMatcher {

    /** Matched on import only when the activity is at least this close to the planned time and distance... */
    const val AUTO_MIN_SIMILARITY = 0.8

    /** ...or has one lap per planned step, and is not far off in size. */
    const val LAPS_MIN_SIMILARITY = 0.5

    /** Two workouts that fit about as well: nothing is matched, the user is asked. */
    const val AUTO_MIN_MARGIN = 0.1

    /** One lap per step counts for this much when two workouts fit. */
    private const val LAPS_BONUS = 0.2

    /** Suggested from a day either side. */
    const val SUGGEST_MAX_DAYS_APART = 1

    const val SUGGEST_MIN_SCORE = 0.5

    /**
     * How close the activity is to the workout's estimated size, 0 to 1: the mean of the duration and distance
     * ratios (smaller over larger) that can be worked out. Null when neither can.
     */
    fun similarity(estimate: WorkoutEstimate, timerS: Double?, distanceM: Double?): Double? {
        val ratios = listOfNotNull(
            ratio(estimate.durationSeconds?.toDouble(), timerS),
            ratio(estimate.distanceMeters?.toDouble(), distanceM),
        )
        return if (ratios.isEmpty()) null else ratios.average()
    }

    class Candidate(val workout: ScheduledWorkoutDto, val similarity: Double?, val stepsInLaps: Boolean)

    /**
     * The workout an activity on the same day clearly was, or null to leave it to the user. A workout fits when the
     * activity is close to its size, or has one lap per step and is not far off in size (or its size is unknown).
     * When two fit about as well, neither is picked.
     */
    fun pick(sameDay: List<Candidate>): ScheduledWorkoutDto? {
        val fits = sameDay.mapNotNull { c ->
            val s = c.similarity
            val fits = (s != null && s >= AUTO_MIN_SIMILARITY) || (c.stepsInLaps && (s == null || s >= LAPS_MIN_SIMILARITY))
            val laps = if (c.stepsInLaps) LAPS_BONUS else 0.0
            if (fits) c to (s ?: AUTO_MIN_SIMILARITY) + laps else null
        }.sortedByDescending { it.second }
        if (fits.isEmpty()) return null
        if (fits.size > 1 && fits[0].second - fits[1].second < AUTO_MIN_MARGIN) return null
        return fits[0].first.workout
    }

    /** How likely an activity [daysApart] from a workout was it, 0 to 1: half the day, half the size. */
    fun suggestionScore(daysApart: Int, similarity: Double?): Double =
        0.5 * (if (daysApart == 0) 1.0 else 0.5) + 0.5 * (similarity ?: 0.5)

    private fun ratio(planned: Double?, actual: Double?): Double? =
        if (planned == null || actual == null || planned <= 0 || actual <= 0) null else min(planned, actual) / max(planned, actual)
}
