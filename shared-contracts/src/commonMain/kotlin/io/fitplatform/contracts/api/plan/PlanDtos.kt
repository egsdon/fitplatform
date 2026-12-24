package io.fitplatform.contracts.api.plan

import io.fitplatform.contracts.api.IsoInstantSerializer
import io.fitplatform.contracts.api.activity.ActivitySummaryDto
import io.fitplatform.contracts.api.coach.HeartRateZoneDto
import io.fitplatform.contracts.workout.WorkoutDefinition
import io.fitplatform.contracts.workout.WorkoutEstimate
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable
import kotlin.time.Instant

/**
 * What a running plan prepares for: a race distance on a race day, general fitness for a number of weeks, or a first
 * 5 km for someone who doesn't run yet, in nine weeks of running and walking.
 */
@Serializable
enum class TrainingGoal {
    FIRST_FIVE_K, FIVE_K, TEN_K, HALF_MARATHON, MARATHON, GENERAL_FITNESS;

    val isRace: Boolean get() = this != GENERAL_FITNESS && this != FIRST_FIVE_K
}

/**
 * What a plan without a race is for. It goes with [TrainingGoal.GENERAL_FITNESS]: an app that doesn't know this field
 * reads such a plan as general fitness. [usualWeeks] is where its length starts.
 */
@Serializable
enum class PlanFocus(val usualWeeks: Int) {
    /** Hard repeats of 2 to 4 minutes every week of the build. */
    VO2MAX(8),

    /** Hills and short fast repeats, for a quicker top speed. */
    SPEED(8),

    /** More time a week and a longer long run. */
    ENDURANCE(12),

    /** A bit of everything. */
    FITNESS(12),

    /** The same running every week, one of the runs fast: what keeps fitness for months. */
    MAINTAIN(8),

    /** Back after a break: from a part of the usual week up to all of it. See [TimeAway]. */
    COMEBACK(10),
}

/** How hard a plan may be: how fast its weeks grow and how many harder runs they have. */
@Serializable
enum class PlanEffort { EASIER, BALANCED, HARDER }

/** What someone finds harder, and the plan works on more. */
@Serializable
enum class PlanWeakSpot { SPEED, DISTANCE }

/** How long someone hasn't run: 2 to 4 weeks, 1 to 2 months, or longer. */
@Serializable
enum class TimeAway(val usualWeeks: Int) { WEEKS(8), MONTHS(10), LONGER(12) }

/** What someone wants from their plan, apart from its goal and days. The defaults leave a plan as it always was. */
@Serializable
data class PlanWishesDto(
    val effort: PlanEffort = PlanEffort.BALANCED,
    val weakSpot: PlanWeakSpot? = null,
    /** Whether there are hills to run on. Without them, short fast repeats on the flat take their place. */
    val hills: Boolean = true,
    /** Something hurts, or did lately: slower growth, a quiet start, no sprints or hills. */
    val hurts: Boolean = false,
    /** The most time for any run but the long one, 45 minutes or more; null for no limit. */
    val maxRunSeconds: Int? = null,
)

/**
 * `DRAFT`: generated, waiting for approval; its workouts are not on the calendar. `ACTIVE`: on the calendar.
 * `PAUSED`: on hold (see resume). `COMPLETED`: past its last day. `ABANDONED`: stopped; its future workouts were removed.
 * At most one plan is `ACTIVE` or `PAUSED` at a time.
 */
@Serializable
enum class PlanStatus { DRAFT, ACTIVE, PAUSED, COMPLETED, ABANDONED }

/** A plan week's phase. `RACE` is the race week. */
@Serializable
enum class TrainingPhase { BASE, BUILD, PEAK, TAPER, RECOVERY, RACE }

/** What a run is for in its plan. Workouts added by hand and a plan's strength sessions have none. */
@Serializable
enum class WorkoutRole { EASY, LONG, THRESHOLD, INTERVALS, RACE }

@Serializable
enum class ScheduledWorkoutKind { WORKOUT, RACE }

/**
 * `PLANNED`: still to do. A planned workout on a day that has passed was missed; the app shows it so, nothing is
 * stored. `COMPLETED`: matched to an activity. `SKIPPED`: you chose not to do it.
 */
@Serializable
enum class ScheduledWorkoutStatus { PLANNED, COMPLETED, SKIPPED }

/** Where a plan input came from. */
@Serializable
enum class InputSource {
    /** You entered it when creating the plan. */
    ENTERED,

    /** From your profile. */
    PROFILE,

    /** Measured from your running activities of the last 4 weeks. */
    ACTIVITIES,
}

/** Older apps: a race or a hard effort, which the plan's paces are worked out from. Apps now send [PlanPacesDto]. */
@Serializable
data class RecentResultDto(val distanceMeters: Int, val durationSeconds: Int)

/** Paces you chose for a plan, in seconds per km: easy and long runs, tempo, and intervals. */
@Serializable
data class PlanPacesDto(val easySecondsPerKm: Int, val tempoSecondsPerKm: Int, val intervalSecondsPerKm: Int)

/** `POST /plans/drafts`. Days of the week are ISO numbers: 1 is Monday, 7 is Sunday. */
@Serializable
data class CreatePlanDraftRequest(
    val goal: TrainingGoal,
    /** Race goals: the race day, the plan's last day. */
    val raceDate: LocalDate? = null,
    /** General fitness: the number of weeks. */
    val weeks: Int? = null,
    /** Race goals, optional: the finish time you aim for. */
    val targetTimeSeconds: Int? = null,
    /** The plan's first day; today in your time zone when left out. */
    val startDate: LocalDate? = null,
    val runDaysPerWeek: Int,
    /** Your profile's rest days when left out. */
    val restDays: List<Int>? = null,
    val longRunDay: Int = 7,
    /** Your weekly running time lately; measured from your activities when left out. */
    val currentWeeklySeconds: Int? = null,
    /** Your longest run lately; measured from your activities when left out. */
    val longestRecentRunSeconds: Int? = null,
    /** The paces to aim for, as you choose them. Without them, sessions use heart-rate zones. */
    val paces: PlanPacesDto? = null,
    /** Older apps: paces worked out from a recent result. [paces] wins when both are sent. */
    val recentResult: RecentResultDto? = null,
    /** Strength sessions a week beside the runs, 0 to 2. */
    val strengthPerWeek: Int = 0,
    /** General fitness only: what it is for. */
    val focus: PlanFocus? = null,
    val wishes: PlanWishesDto = PlanWishesDto(),
    /** [PlanFocus.COMEBACK]: how long the break was. */
    val away: TimeAway? = null,
    /** [PlanFocus.COMEBACK]: the weekly running time before the break. */
    val usualWeeklySeconds: Int? = null,
)

/**
 * `POST /plans/{id}/reshape`: builds the rest of an active plan anew from the next Monday, starting from what was run
 * lately. Its goal, last day and phases stay, and so does what is done. Fields left out stay as they are.
 */
@Serializable
data class ReshapePlanRequest(
    val runDaysPerWeek: Int? = null,
    val restDays: List<Int>? = null,
    val longRunDay: Int? = null,
    val wishes: PlanWishesDto? = null,
)

/** `PUT /plans/{id}/strength`: how often from today on, 0 to 2 a week. Strength still to do is planned anew. */
@Serializable
data class SetPlanStrengthRequest(val perWeek: Int)

/** How a run felt. */
@Serializable
enum class RunFeeling { EASY, RIGHT, HARD }

/** `PUT /scheduled-workouts/{id}/feeling`: how a completed workout felt; null takes it back. */
@Serializable
data class SetFeelingRequest(val feeling: RunFeeling? = null)

/** The inputs a plan was generated from, with where each came from. Kept with the plan. */
@Serializable
data class PlanInputsDto(
    val runDaysPerWeek: Int,
    val restDays: List<Int>,
    val restDaysSource: InputSource,
    val longRunDay: Int,
    val currentWeeklySeconds: Int,
    val currentWeeklySource: InputSource,
    val longestRecentRunSeconds: Int,
    val longestRecentRunSource: InputSource,
    val recentResult: RecentResultDto? = null,
    /** The paces you chose; null for a plan made from a recent result or without paces. */
    val paces: PlanPacesDto? = null,
    /** Older plans: estimated from [recentResult] (see [paceMethod]). */
    val vo2max: Double? = null,
    /** Estimated pace in heart-rate zones 1 to 5, in seconds per km, from [paces], [recentResult] or recent runs (see [paceMethod]); for distance estimates. */
    val zonePacesSecondsPerKm: Map<Int, Int> = emptyMap(),
    val paceMethod: String? = null,
    /** From your profile: places heart-rate targets in zones for the load estimate. */
    val maxHr: Int? = null,
    /** Strength sessions a week you chose, 0 to 2. Fewer late in the plan, none in the last week before the race. */
    val strengthPerWeek: Int = 0,
    val focus: PlanFocus? = null,
    val wishes: PlanWishesDto = PlanWishesDto(),
    val away: TimeAway? = null,
    val usualWeeklySeconds: Int? = null,
    /** The Monday the plan was last built anew from, if it was. */
    val reshapedFrom: LocalDate? = null,
    /** Something started to hurt along the way: no harder runs in weeks that start before this day. */
    val quietUntil: LocalDate? = null,
)

/** Something about the plan worth knowing, e.g. `LIGHT_PEAK` or `NO_PACES`. */
@Serializable
data class PlanWarningDto(val code: String, val message: String)

/**
 * What easy, tempo and fast mean for you now. [heartRate] is Garmin's own zones where it has sent them, otherwise shares
 * of your max heart rate; empty without either. [paces] are CALCULATED from the runs of the last six weeks; null when
 * those don't show them.
 */
@Serializable
data class RunningZonesDto(val heartRate: List<HeartRateZoneDto> = emptyList(), val paces: PlanPacesDto? = null, val habits: RunningHabitsDto? = null) {
    companion object {
        /** [PlanInputsDto.paceMethod] of a plan by heart rate, whose distances are estimated from [paces]: no workout aims at them. */
        const val METHOD = "recent-runs"
    }
}

/** How someone has run in the last four weeks, measured: where the questions before a plan start. */
@Serializable
data class RunningHabitsDto(
    /** On average. */
    val weeklySeconds: Int,
    val longestRunSeconds: Int,
    /** On average, to the nearest whole run. */
    val runsPerWeek: Int,
    /** The days of the week they ran on in at least two of the four weeks, 1 (Monday) to 7. */
    val runDays: List<Int>,
    /** The day most weeks' longest run was on. */
    val longRunDay: Int? = null,
)

/** What decides how long a [PlanLengthDto] is. */
@Serializable
enum class PlanLengthReason {
    /** What is usual for the distance: your running is ready for it. */
    USUAL,

    /** Your weekly running and longest run have to grow first. */
    VOLUME,

    /** How much faster than now the target time is. */
    TARGET,

    /** The target takes longer than the longest plan, [PlanLengthDto.weeks]. */
    TOO_FAR,

    /** A target time, but no recent run that shows how fast you are now. */
    UNKNOWN_LEVEL,
}

/** How long to train for a race: an ESTIMATE from your recent runs, not a prediction of a time. */
@Serializable
data class PlanLengthDto(val weeks: Int, val reason: PlanLengthReason)

@Serializable
data class PlanSummaryDto(
    val id: String,
    val status: PlanStatus,
    val goal: TrainingGoal,
    val raceDate: LocalDate? = null,
    val targetTimeSeconds: Int? = null,
    /** From the target time. */
    val goalPaceSecondsPerKm: Int? = null,
    val startDate: LocalDate,
    val endDate: LocalDate,
    /** While paused: the day it was paused. */
    val pausedOn: LocalDate? = null,
    @Serializable(with = IsoInstantSerializer::class)
    val createdAt: Instant,
    @Serializable(with = IsoInstantSerializer::class)
    val approvedAt: Instant? = null,
    val version: Long,
    /** Without a race: what it is for. */
    val focus: PlanFocus? = null,
)

/**
 * Time and distance in a week. Planned values are estimates, without strength; actual values are measured, from running activities.
 * [complete] is false when some workout or activity has no value for one of them (it then counts as 0).
 */
@Serializable
data class VolumeDto(val seconds: Int, val meters: Int, val complete: Boolean)

@Serializable
data class ScheduledWorkoutDto(
    val id: String,
    /** Null for a workout you added yourself. */
    val planId: String? = null,
    val scheduledOn: LocalDate,
    val kind: ScheduledWorkoutKind,
    val role: WorkoutRole? = null,
    val definition: WorkoutDefinition,
    /** Calculated from the definition: an estimate, not a measurement. */
    val estimate: WorkoutEstimate,
    val status: ScheduledWorkoutStatus,
    /** The activity that completed it. */
    val completedActivityId: String? = null,
    val matchedBy: MatchMethod? = null,
    /** How it went, for a completed workout; the step-by-step comparison has the detail. */
    val compliance: ComplianceSummaryDto? = null,
    /**
     * For a planned workout up to tomorrow: the activity it most likely was (same sport, a day apart at most, not
     * completing another workout, not declined for this one). Ask, then match it or decline it.
     */
    val suggestedActivityId: String? = null,
    /** How it felt, for a completed workout, once you said so. */
    val feeling: RunFeeling? = null,
    val version: Long,
    @Serializable(with = IsoInstantSerializer::class)
    val updatedAt: Instant,
)

/**
 * A calendar week of the plan, Monday to Sunday. [index] and [phase] are null for a week the plan was paused in a
 * gap it made (see resume).
 */
@Serializable
data class PlanWeekDto(
    val index: Int? = null,
    val startsOn: LocalDate,
    val phase: TrainingPhase? = null,
    /** The plan's workouts in this week now (moves and skips included). */
    val planned: VolumeDto,
    val actual: VolumeDto,
    val workouts: List<ScheduledWorkoutDto>,
)

@Serializable
data class PlanDto(
    val summary: PlanSummaryDto,
    val inputs: PlanInputsDto,
    val warnings: List<PlanWarningDto>,
    /** The engine that made it, e.g. `fitplatform-periodization` version `1`. */
    val generator: String,
    val generatorVersion: String,
    val weeks: List<PlanWeekDto>,
)

@Serializable
data class PlanListDto(val items: List<PlanSummaryDto>)

/** `POST /scheduled-workouts`: a workout of your own on a day. */
@Serializable
data class CreateScheduledWorkoutRequest(val scheduledOn: LocalDate, val definition: WorkoutDefinition)

/** `PATCH /scheduled-workouts/{id}`: move it, change it, or both. Fields left out stay as they are. */
@Serializable
data class UpdateScheduledWorkoutRequest(val scheduledOn: LocalDate? = null, val definition: WorkoutDefinition? = null)

@Serializable
data class CalendarDayDto(
    val date: LocalDate,
    val workouts: List<ScheduledWorkoutDto>,
    /** Activities that started on this day, in their own local time. */
    val activities: List<ActivitySummaryDto>,
    /** A day of the current plan with nothing planned. */
    val restDay: Boolean,
)

@Serializable
data class CalendarWeekDto(
    /** Monday. */
    val startsOn: LocalDate,
    /** The plan this week belongs to, with its phase. */
    val planId: String? = null,
    val phase: TrainingPhase? = null,
    val planned: VolumeDto,
    val actual: VolumeDto,
    val days: List<CalendarDayDto>,
)

/** `GET /calendar`: whole weeks, Monday to Sunday, covering the dates asked for. */
@Serializable
data class CalendarDto(
    val from: LocalDate,
    val to: LocalDate,
    /** Today in your time zone. */
    val today: LocalDate,
    /** The plan that is active or paused, if any. */
    val currentPlan: PlanSummaryDto? = null,
    val weeks: List<CalendarWeekDto>,
)
