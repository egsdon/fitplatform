package io.fitplatform.domain

import io.fitplatform.contracts.api.plan.AdviceKind
import io.fitplatform.contracts.api.plan.AdviceNightDto
import io.fitplatform.contracts.api.plan.BreakReason
import io.fitplatform.contracts.api.plan.PlanBreakDto
import io.fitplatform.contracts.api.plan.PlanFocus
import io.fitplatform.contracts.api.plan.PlanLengthDto
import io.fitplatform.contracts.api.plan.PlanPacesDto
import io.fitplatform.contracts.api.plan.ComparisonNote
import io.fitplatform.contracts.api.plan.ComplianceSummaryDto
import io.fitplatform.contracts.api.plan.MatchMethod
import io.fitplatform.contracts.api.plan.PlanInputsDto
import io.fitplatform.contracts.api.plan.PlanStatus
import io.fitplatform.contracts.api.plan.PlanWarningDto
import io.fitplatform.contracts.api.plan.PlanWishesDto
import io.fitplatform.contracts.api.plan.RepeatResultDto
import io.fitplatform.contracts.api.plan.ReshapePlanRequest
import io.fitplatform.contracts.api.plan.RunFeeling
import io.fitplatform.contracts.api.plan.RunningZonesDto
import io.fitplatform.contracts.api.plan.ScheduledWorkoutKind
import io.fitplatform.contracts.api.plan.ScheduledWorkoutStatus
import io.fitplatform.contracts.api.plan.StepComparisonDto
import io.fitplatform.contracts.api.plan.TimeAway
import io.fitplatform.contracts.api.plan.TrainingGoal
import io.fitplatform.contracts.api.plan.TrainingPhase
import io.fitplatform.contracts.api.plan.WorkoutRole
import io.fitplatform.contracts.workout.WorkoutDefinition
import io.fitplatform.contracts.workout.WorkoutEstimate
import kotlinx.datetime.LocalDate
import kotlin.time.Instant

/** Time and distance in a week. Planned values are estimates, actual ones measured; [complete] is false when some value was missing. */
data class Volume(val seconds: Int, val meters: Int, val complete: Boolean)

/** A workout on the calendar, from a plan or added by itself. */
data class PlannedWorkout(
    val id: String,
    val planId: String?,
    val scheduledOn: LocalDate,
    val kind: ScheduledWorkoutKind,
    val role: WorkoutRole?,
    val definition: WorkoutDefinition,
    /** Calculated from the definition: an estimate, not a measurement. */
    val estimate: WorkoutEstimate,
    val status: ScheduledWorkoutStatus,
    val completedActivityId: String?,
    val matchedBy: MatchMethod?,
    /** How it went, once a run is matched to it. */
    val compliance: ComplianceSummaryDto?,
    /** A run that looks like this workout, for a planned one up to tomorrow. */
    val suggestedActivityId: String?,
    val version: Long,
    /** How it felt, once you said so. */
    val feeling: RunFeeling? = null,
)

data class CalendarDay(
    val date: LocalDate,
    val workouts: List<PlannedWorkout>,
    val activities: List<ActivitySummary>,
    /** A day of the current plan with nothing planned. */
    val restDay: Boolean,
)

data class CalendarWeek(
    /** A Monday. */
    val startsOn: LocalDate,
    val planId: String?,
    val phase: TrainingPhase?,
    val planned: Volume,
    val actual: Volume,
    val days: List<CalendarDay>,
)

data class PlanSummary(
    val id: String,
    val status: PlanStatus,
    val goal: TrainingGoal,
    val raceDate: LocalDate?,
    val targetTimeSeconds: Int?,
    val goalPaceSecondsPerKm: Int?,
    val startDate: LocalDate,
    val endDate: LocalDate,
    val pausedOn: LocalDate?,
    val version: Long,
    /** Without a race: what it is for. */
    val focus: PlanFocus? = null,
)

/** Weeks of the calendar, from the server or as saved on this device the last time they were fetched. */
data class CalendarSnapshot(
    /** Today in the profile's time zone, from the server; null when read from the device's copy. */
    val today: LocalDate?,
    /** The plan in progress (active or paused). */
    val currentPlan: PlanSummary?,
    val weeks: List<CalendarWeek>,
    /** When the oldest of these weeks was fetched. */
    val fetchedAt: Instant?,
)

data class PlanWeek(
    val index: Int?,
    val startsOn: LocalDate,
    val phase: TrainingPhase?,
    val planned: Volume,
    val actual: Volume,
    val workouts: List<PlannedWorkout>,
)

data class Plan(
    val summary: PlanSummary,
    /** What the plan was built from, each with where it came from. */
    val inputs: PlanInputsDto,
    val warnings: List<PlanWarningDto>,
    val weeks: List<PlanWeek>,
)

/** What the user asks the plan generator for. Null values are left to the server: the profile or recent activities. */
data class PlanDraftInput(
    val goal: TrainingGoal,
    val raceDate: LocalDate? = null,
    val weeks: Int? = null,
    val targetTimeSeconds: Int? = null,
    val startDate: LocalDate? = null,
    val runDaysPerWeek: Int,
    val restDays: Set<Int>? = null,
    val longRunDay: Int,
    val currentWeeklySeconds: Int? = null,
    val longestRecentRunSeconds: Int? = null,
    /** The paces sessions aim at, as picked; null for heart-rate zones. */
    val paces: PlanPacesDto? = null,
    /** Strength sessions a week beside the runs, 0 to 2. */
    val strengthPerWeek: Int = 0,
    /** Without a race: what it is for. */
    val focus: PlanFocus? = null,
    val wishes: PlanWishesDto = PlanWishesDto(),
    /** Coming back: how long the break was, and the weekly running before it. */
    val away: TimeAway? = null,
    val usualWeeklySeconds: Int? = null,
)

/** A completed workout compared step by step with the run matched to it. */
data class WorkoutComparison(
    val workoutId: String,
    val activityId: String,
    val matchedBy: MatchMethod,
    val matchedAt: Instant,
    val summary: ComplianceSummaryDto,
    val steps: List<StepComparisonDto>,
    val repeats: List<RepeatResultDto>,
    val notes: List<ComparisonNote>,
)

/** One workout of a suggestion, as it is and as it would be; [after] is null when it would be skipped. */
data class AdviceChange(val before: PlannedWorkout, val after: PlannedWorkout?)

/** A change to the plan worth making, worked out by the server from fixed rules. Nothing changes until it is accepted. */
data class PlanAdvice(
    val id: String,
    val kind: AdviceKind,
    val changes: List<AdviceChange> = emptyList(),
    val night: AdviceNightDto? = null,
    val pacesNow: PlanPacesDto? = null,
    val pacesNew: PlanPacesDto? = null,
    /** Two weeks' running as planned and as run, when much less was run. */
    val plannedSeconds: Int? = null,
    val ranSeconds: Int? = null,
    /** The Monday the plan would be built anew from. */
    val from: LocalDate? = null,
)

/** What the plan suggests now, if anything, and the break you are on or the next one. */
data class PlanNews(val advice: PlanAdvice? = null, val currentBreak: PlanBreakDto? = null)

/**
 * Training plans and the calendar. The calendar is read from the server and each week fetched is saved, so weeks
 * seen before open offline; changes need a connection.
 */
interface TrainingRepository {
    /** The saved weeks from [from]'s week to [to]'s week; weeks never fetched are left out. Null when none are saved. */
    suspend fun cachedCalendar(from: LocalDate, to: LocalDate): CalendarSnapshot?

    /** Fetches the weeks from [from]'s week to [to]'s week (at most 100 days) and saves them. */
    suspend fun refreshCalendar(from: LocalDate, to: LocalDate): Outcome<CalendarSnapshot>

    /** The workout as last saved with a calendar week or on its own. */
    suspend fun cachedWorkout(id: String): PlannedWorkout?

    suspend fun workout(id: String): Outcome<PlannedWorkout>
    suspend fun skip(id: String): Outcome<PlannedWorkout>
    suspend fun unskip(id: String): Outcome<PlannedWorkout>

    /** How a completed workout felt. */
    suspend fun setFeeling(id: String, feeling: RunFeeling): Outcome<PlannedWorkout>

    /** Fails with [AppError.Conflict] if the workout changed since [expectedVersion]. */
    suspend fun move(id: String, to: LocalDate, expectedVersion: Long): Outcome<PlannedWorkout>

    /**
     * A workout of your own on [on]. [requestKey] is the same for every try of one creation, so a retry after a lost
     * response does not add it twice.
     */
    suspend fun create(on: LocalDate, definition: WorkoutDefinition, requestKey: String): Outcome<PlannedWorkout>

    /** Changes a planned workout's name, sport or steps. */
    suspend fun edit(id: String, definition: WorkoutDefinition, expectedVersion: Long): Outcome<PlannedWorkout>
    suspend fun delete(id: String): Outcome<Unit>

    /** Marks the workout done by this run. */
    suspend fun match(id: String, activityId: String): Outcome<PlannedWorkout>

    /** Back to planned; the run is not suggested for it again. */
    suspend fun unmatch(id: String): Outcome<PlannedWorkout>

    /** Not this run: stop suggesting it for this workout. */
    suspend fun decline(id: String, activityId: String): Outcome<PlannedWorkout>

    /** The workout as a file a Garmin watch plays step by step, named by its day. */
    suspend fun watchFile(workout: PlannedWorkout): Outcome<LocalFile>

    suspend fun cachedComparison(id: String): WorkoutComparison?
    suspend fun comparison(id: String): Outcome<WorkoutComparison>

    /** Newest first. */
    suspend fun plans(): Outcome<List<PlanSummary>>
    suspend fun plan(id: String): Outcome<Plan>
    suspend fun createDraft(input: PlanDraftInput): Outcome<Plan>

    /** Your heart rate zones, and the paces your recent runs show. */
    suspend fun runningZones(): Outcome<RunningZonesDto>

    /** How long to train for a race, by your recent runs. */
    suspend fun planLength(goal: TrainingGoal, targetTimeSeconds: Int?): Outcome<PlanLengthDto>

    /** Puts a draft on the calendar. */
    suspend fun approve(id: String): Outcome<Plan>
    suspend fun pause(id: String): Outcome<Plan>
    suspend fun resume(id: String): Outcome<Plan>

    /** Strength [perWeek] times a week from today on, 0 to 2, in place of what was still to do. */
    suspend fun setStrength(id: String, perWeek: Int): Outcome<Plan>

    /** The rest of a running plan built anew from the next Monday, starting from what you run now. */
    suspend fun reshape(id: String, change: ReshapePlanRequest): Outcome<Plan>

    /** Deletes a plan that is over, with its workouts; the runs stay. */
    suspend fun deletePast(id: String): Outcome<Unit>

    /** What the plan suggests changing; not saved on the device, since it is about now. */
    suspend fun planNews(): Outcome<PlanNews>

    /** Makes the suggested change ([accept]) or keeps the plan; what is suggested after it comes back. */
    suspend fun answerAdvice(id: String, accept: Boolean): Outcome<PlanNews>
    suspend fun startBreak(reason: BreakReason, from: LocalDate, to: LocalDate): Outcome<PlanBreakDto>
    suspend fun endBreak(id: String): Outcome<Unit>

    /** Deletes a draft, or ends an active or paused plan: its workouts from today on are removed. */
    suspend fun stop(id: String): Outcome<Unit>
}
