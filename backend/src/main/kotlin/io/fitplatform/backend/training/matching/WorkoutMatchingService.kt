package io.fitplatform.backend.training.matching

import io.fitplatform.backend.integration.garmin.GarminHealthRepository
import io.fitplatform.backend.activity.ActivityDeleted
import io.fitplatform.backend.activity.ActivityImported
import io.fitplatform.backend.activity.ActivityRepository
import io.fitplatform.backend.activity.TimedActivity
import io.fitplatform.backend.common.ApiException
import io.fitplatform.backend.training.PlanRepository
import io.fitplatform.backend.training.TrainingSupport
import io.fitplatform.backend.training.invalidState
import io.fitplatform.backend.training.notFound
import io.fitplatform.contracts.api.activity.StreamMetric
import io.fitplatform.contracts.api.error.ErrorCodes
import io.fitplatform.contracts.api.error.FieldError
import io.fitplatform.contracts.api.plan.MatchActivityRequest
import io.fitplatform.contracts.api.plan.MatchMethod
import io.fitplatform.contracts.api.plan.ScheduledWorkoutDto
import io.fitplatform.contracts.api.plan.ScheduledWorkoutStatus
import io.fitplatform.contracts.api.plan.WorkoutComparisonDto
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import org.slf4j.LoggerFactory
import org.springframework.context.event.EventListener
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Component
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.UUID
import kotlin.math.abs

/**
 * Matching activities to planned workouts (docs/04 §4.5): on import when one clearly fits, otherwise by the user,
 * helped by suggestions. A match stores the step-by-step comparison with the workout.
 */
@Service
class WorkoutMatchingService(
    private val plans: PlanRepository,
    private val activities: ActivityRepository,
    private val support: TrainingSupport,
    private val suggestions: MatchSuggestions,
    private val garminHealth: GarminHealthRepository,
) {

    /** Matches a newly imported activity to the planned workout it clearly was, if any. Returns that workout's id. */
    @Transactional
    fun autoMatch(userId: UUID, activityId: UUID): UUID? {
        val time = support.userTime(userId)
        val activity = activities.findTimed(userId, activityId) ?: return null
        if (plans.workoutMatchedTo(userId, activityId) != null) return null
        val day = support.localDate(activity, time.zone)
        val laps = activities.laps(activityId)
        val candidates = plans.workoutsBetween(userId, day, day, stopped = false)
            .filter { it.status == ScheduledWorkoutStatus.PLANNED && it.definition.sport == activity.summary.sport }
            .map { WorkoutMatcher.Candidate(it, similarity(it, activity), WorkoutComparator.stepsInLaps(it.definition, laps)) }
        val workout = WorkoutMatcher.pick(candidates) ?: return null
        val id = UUID.fromString(workout.id)
        link(userId, id, workout, activity, MatchMethod.AUTOMATIC, time)
        return id
    }

    @Transactional
    fun match(userId: UUID, workoutId: UUID, req: MatchActivityRequest): ScheduledWorkoutDto {
        val time = support.userTime(userId)
        val workout = plans.findWorkout(userId, workoutId, forUpdate = true) ?: throw notFound("Workout")
        if (workout.status != ScheduledWorkoutStatus.PLANNED) {
            throw invalidState("Not planned", "Only a planned workout can be matched; this one is ${workout.status}. Unmatch or unskip it first.")
        }
        val activity = activity(userId, req.activityId)
        val errors = mutableListOf<FieldError>()
        if (activity.summary.sport != workout.definition.sport) {
            errors += FieldError("activityId", "OTHER_SPORT", "The activity is ${activity.summary.sport}; the workout is ${workout.definition.sport}")
        }
        val day = support.localDate(activity, time.zone)
        if (abs(day.daysUntil(workout.scheduledOn)) > MAX_MANUAL_DAYS_APART) {
            errors += FieldError("activityId", "TOO_FAR_APART", "Pick an activity within $MAX_MANUAL_DAYS_APART days of the workout")
        }
        if (errors.isNotEmpty()) throw ApiException.validation(errors)
        plans.workoutMatchedTo(userId, UUID.fromString(req.activityId))?.let {
            throw ApiException(
                HttpStatus.CONFLICT,
                ErrorCodes.ALREADY_MATCHED,
                "Already matched",
                "That activity completes the workout on ${it.scheduledOn}. Unmatch it there first.",
            )
        }
        link(userId, workoutId, workout, activity, MatchMethod.MANUAL, time)
        plans.undismiss(workoutId, UUID.fromString(req.activityId))
        return suggestions.forOne(userId, time, plans.findWorkout(userId, workoutId)!!)
    }

    /** Back to planned; the activity is not suggested for this workout again. */
    @Transactional
    fun unmatch(userId: UUID, workoutId: UUID): ScheduledWorkoutDto {
        val time = support.userTime(userId)
        val workout = plans.findWorkout(userId, workoutId, forUpdate = true) ?: throw notFound("Workout")
        val activityId = workout.completedActivityId
        if (workout.status != ScheduledWorkoutStatus.COMPLETED || activityId == null) {
            throw invalidState("Not matched", "Only a completed workout can be unmatched; this one is ${workout.status}.")
        }
        plans.setMatch(userId, workoutId, null, null, null, time.now)
        plans.dismiss(workoutId, UUID.fromString(activityId), time.now)
        return suggestions.forOne(userId, time, plans.findWorkout(userId, workoutId)!!)
    }

    /** "That was not this workout": the activity is not suggested for it again. */
    @Transactional
    fun decline(userId: UUID, workoutId: UUID, req: MatchActivityRequest): ScheduledWorkoutDto {
        val time = support.userTime(userId)
        val workout = plans.findWorkout(userId, workoutId, forUpdate = true) ?: throw notFound("Workout")
        val activity = activity(userId, req.activityId)
        plans.dismiss(workoutId, UUID.fromString(activity.summary.id), time.now)
        return suggestions.forOne(userId, time, workout)
    }

    @Transactional(readOnly = true)
    fun comparison(userId: UUID, workoutId: UUID): WorkoutComparisonDto {
        plans.findWorkout(userId, workoutId) ?: throw notFound("Workout")
        val match = plans.findComparison(userId, workoutId)
            ?: throw invalidState("Not matched", "Only a completed workout has a comparison: match it to an activity first.")
        val c = match.compliance
        return WorkoutComparisonDto(workoutId.toString(), match.activityId.toString(), match.method, match.at, c.summary, c.steps, c.repeats, c.notes)
    }

    /** The activity is gone: the workouts it completed are planned again. */
    @Transactional
    fun activityDeleted(userId: UUID, activityId: UUID) {
        plans.unmatchActivity(userId, activityId, support.userTime(userId).now)
    }

    private fun link(userId: UUID, workoutId: UUID, workout: ScheduledWorkoutDto, activity: TimedActivity, method: MatchMethod, time: TrainingSupport.UserTime) {
        val compliance = WorkoutComparator.compare(workout.definition, recording(activity), time.profile.maxHr, garminHealth.hrZones(userId))
        plans.setMatch(userId, workoutId, UUID.fromString(activity.summary.id), method, compliance, time.now)
    }

    private fun recording(activity: TimedActivity): Recording {
        val id = UUID.fromString(activity.summary.id)
        val streams = activities.streams(id, STREAMS).associate { it.metric to it.values }
        val s = activity.summary
        return Recording(
            startAt = s.startAt,
            timerS = activity.timerS,
            elapsedS = s.elapsedS,
            distanceM = s.distanceM,
            laps = activities.laps(id),
            time = streams[StreamMetric.TIME_OFFSET] ?: DoubleArray(0),
            distance = streams[StreamMetric.DISTANCE],
            speed = streams[StreamMetric.SPEED],
            hr = streams[StreamMetric.HR],
            cadence = streams[StreamMetric.CADENCE],
            power = streams[StreamMetric.POWER],
        )
    }

    private fun activity(userId: UUID, id: String): TimedActivity {
        val uuid = runCatching { UUID.fromString(id) }.getOrNull()
        return uuid?.let { activities.findTimed(userId, it) }
            ?: throw ApiException.validation(listOf(FieldError("activityId", "NOT_FOUND", "No activity of yours has this id")))
    }

    companion object {
        /** A workout can be matched by hand with an activity up to a week from its day. */
        const val MAX_MANUAL_DAYS_APART = 7

        private val STREAMS = setOf(
            StreamMetric.TIME_OFFSET, StreamMetric.DISTANCE, StreamMetric.SPEED,
            StreamMetric.HR, StreamMetric.CADENCE, StreamMetric.POWER,
        )

        fun similarity(workout: ScheduledWorkoutDto, activity: TimedActivity): Double? =
            WorkoutMatcher.similarity(workout.estimate, activity.timerS ?: activity.summary.elapsedS, activity.summary.distanceM)
    }
}

/**
 * Suggested activities for planned workouts from yesterday to tomorrow (and earlier ones still planned): same
 * sport, a day apart at most, not completing another workout, not declined for this one. Worked out when read.
 */
@Component
class MatchSuggestions(
    private val plans: PlanRepository,
    private val support: TrainingSupport,
) {
    /** [activitiesByDay] must cover a day either side of the workouts. */
    fun apply(
        userId: UUID,
        today: LocalDate,
        workouts: List<ScheduledWorkoutDto>,
        activitiesByDay: Map<LocalDate, List<TimedActivity>>,
    ): List<ScheduledWorkoutDto> {
        val open = workouts.filter {
            it.status == ScheduledWorkoutStatus.PLANNED && it.scheduledOn <= today.plus(WorkoutMatcher.SUGGEST_MAX_DAYS_APART, DateTimeUnit.DAY)
        }
        if (open.isEmpty()) return workouts
        val near = { w: ScheduledWorkoutDto ->
            (-WorkoutMatcher.SUGGEST_MAX_DAYS_APART..WorkoutMatcher.SUGGEST_MAX_DAYS_APART).flatMap { d ->
                activitiesByDay[w.scheduledOn.plus(d, DateTimeUnit.DAY)].orEmpty().filter { it.summary.sport == w.definition.sport }.map { abs(d) to it }
            }
        }
        val candidates = open.associateWith(near).filterValues { it.isNotEmpty() }
        if (candidates.isEmpty()) return workouts
        val matched = plans.matchedActivities(userId, candidates.values.flatten().map { UUID.fromString(it.second.summary.id) }.toSet())
        val declined = plans.dismissals(candidates.keys.map { UUID.fromString(it.id) })
        val suggested = candidates.mapNotNull { (w, near) ->
            near.filter { (_, a) ->
                val id = UUID.fromString(a.summary.id)
                id !in matched && (UUID.fromString(w.id) to id) !in declined
            }
                .map { (days, a) -> a to WorkoutMatcher.suggestionScore(days, WorkoutMatchingService.similarity(w, a)) }
                .filter { it.second >= WorkoutMatcher.SUGGEST_MIN_SCORE }
                .maxByOrNull { it.second }
                ?.let { w.id to it.first.summary.id }
        }.toMap()
        return workouts.map { w -> suggested[w.id]?.let { w.copy(suggestedActivityId = it) } ?: w }
    }

    /** For a single workout: reads the activities around its day. */
    fun forOne(userId: UUID, time: TrainingSupport.UserTime, workout: ScheduledWorkoutDto): ScheduledWorkoutDto {
        if (workout.status != ScheduledWorkoutStatus.PLANNED) return workout
        val days = WorkoutMatcher.SUGGEST_MAX_DAYS_APART
        val around = support.activitiesByDay(userId, time.zone, workout.scheduledOn.minus(days, DateTimeUnit.DAY), workout.scheduledOn.plus(days, DateTimeUnit.DAY))
        return apply(userId, time.today, listOf(workout), around).single()
    }
}

/** Matches each imported activity, and unmatches deleted ones. A failure here never fails the import or delete. */
@Component
class ActivityMatchListener(private val matching: WorkoutMatchingService) {
    private val log = LoggerFactory.getLogger(javaClass)

    @EventListener
    fun onImported(event: ActivityImported) {
        try {
            matching.autoMatch(event.userId, event.activityId)
        } catch (e: Exception) {
            log.warn("Could not match activity {} to a planned workout", event.activityId, e)
        }
    }

    @EventListener
    fun onDeleted(event: ActivityDeleted) {
        try {
            matching.activityDeleted(event.userId, event.activityId)
        } catch (e: Exception) {
            log.warn("Could not unmatch deleted activity {}", event.activityId, e)
        }
    }
}
