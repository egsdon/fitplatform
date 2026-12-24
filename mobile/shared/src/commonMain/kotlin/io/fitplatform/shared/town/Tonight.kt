package io.fitplatform.shared.town

import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.streets.StreetRoutesDto
import io.fitplatform.contracts.workout.WorkoutStep
import io.fitplatform.domain.ActivitySummary
import io.fitplatform.domain.PlannedWorkout
import io.fitplatform.shared.calendar.TrainingFormat
import io.fitplatform.shared.calendar.WorkoutState
import io.fitplatform.shared.home.HomeState
import io.fitplatform.shared.calendar.matchedActivities
import kotlin.math.roundToInt

internal val HomeState.toDo: PlannedWorkout? get() = todayDay?.workouts.orEmpty().firstOrNull { TrainingFormat.state(it, today) == WorkoutState.PLANNED }
internal val HomeState.done: PlannedWorkout? get() = todayDay?.workouts.orEmpty().firstOrNull { TrainingFormat.state(it, today) == WorkoutState.DONE }

/** Today's runs that no workout asked for. */
internal val HomeState.runs: List<ActivitySummary> get() = week.matchedActivities().let { matched -> todayDay?.activities.orEmpty().filter { it.id !in matched } }

/** What the town's sheet has to offer today. The plan decides how far; the town only decides where. */
internal sealed interface Tonight {
    /** The calendar hasn't been read yet. */
    data object Unknown : Tonight

    /** It couldn't be read. */
    data object Unread : Tonight

    /** Never ran, and no plan. */
    data object First : Tonight

    /** A loop of about [meters]: as long as today's [workout], or without a plan as usual. */
    data class Loop(val meters: Int, val workout: PlannedWorkout?) : Tonight

    /** Off you go, wherever you like. */
    data class Go(val workout: PlannedWorkout?) : Tonight

    /** The plan has nothing for today: nor has the town. */
    data object Quiet : Tonight
    data object Ran : Tonight

    companion object {
        fun of(s: HomeState, usualM: Int?): Tonight {
            val toDo = s.toDo
            return when {
                !s.loaded -> Unknown
                toDo != null -> toDo.loopM()?.let { Loop(it, toDo) } ?: Go(toDo)
                s.done != null || s.runs.isNotEmpty() -> Ran
                s.week == null -> Unread
                s.currentPlan != null -> Quiet
                usualM == null -> First
                else -> if (usualM in LENGTHS) Loop(usualM, null) else Go(null)
            }
        }

        /** One steady run: with steps to follow there is enough to look at. */
        private fun PlannedWorkout.loopM(): Int? = estimate.distanceMeters?.takeIf { definition.sport == Sport.RUNNING && definition.steps.singleOrNull() is WorkoutStep.Single && it in LENGTHS }

        /** The middle one of the last ten [runs], newest first, to a hundred metres. */
        fun usual(runs: List<ActivitySummary>): Int? =
            runs.asSequence().mapNotNull { it.distanceM }.filter { it > 0 }.take(10).toList().sorted().let { it.getOrNull(it.size / 2) }?.let { (it / 100).roundToInt() * 100 }

        private val LENGTHS = StreetRoutesDto.MIN_METERS..StreetRoutesDto.MAX_METERS
    }
}
