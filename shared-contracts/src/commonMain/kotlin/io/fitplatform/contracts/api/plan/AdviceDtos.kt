package io.fitplatform.contracts.api.plan

import io.fitplatform.contracts.workout.WorkoutDefinition
import io.fitplatform.contracts.workout.WorkoutEstimate
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable

@Serializable
enum class AdviceKind {
    /** A rough night before a hard day: today gets easier. */
    EASE_TODAY,

    /** A hard session or long run that wasn't done, moved to a day with room for it. */
    MISSED_RUN,

    /** The same, without a day that has room: it is let go. */
    DROP_MISSED,

    /** The last hard sessions were faster than asked, at a normal heart rate. */
    FASTER_PACES,

    /** The last hard sessions were slower than asked. */
    SLOWER_PACES,
}

/** One workout after the change: on another day ([to]), as something else ([definition]), or [skipped]. */
@Serializable
data class AdviceChangeDto(
    /** The workout as it is now. */
    val workout: ScheduledWorkoutDto,
    val to: LocalDate? = null,
    val definition: WorkoutDefinition? = null,
    /** Of [definition]: calculated from it, an estimate. */
    val estimate: WorkoutEstimate? = null,
    val skipped: Boolean = false,
)

/** The night behind an [AdviceKind.EASE_TODAY], as Garmin measured it. */
@Serializable
data class AdviceNightDto(
    val sleepSeconds: Int? = null,
    val sleepScore: Int? = null,
    val hrv: Int? = null,
    /** The low end of your own usual HRV, as Garmin has it. */
    val hrvLow: Int? = null,
    /** Whether HRV was below it; otherwise the sleep was short. */
    val lowHrv: Boolean,
)

/**
 * A change to the plan worth making, worked out from fixed rules and measured values only. Nothing changes until it is
 * accepted.
 */
@Serializable
data class AdviceDto(
    /** Names this change exactly: accepting it after something else changed is refused. */
    val id: String,
    val kind: AdviceKind,
    /** The workouts that change. Empty for new paces, which change every hard session still to come. */
    val changes: List<AdviceChangeDto> = emptyList(),
    val night: AdviceNightDto? = null,
    val pacesNow: PlanPacesDto? = null,
    val pacesNew: PlanPacesDto? = null,
)

@Serializable
enum class BreakReason { SICK, AWAY }

/** Days without running, and an easier start after them. Both ends included. */
@Serializable
data class PlanBreakDto(
    val id: String,
    val reason: BreakReason,
    val from: LocalDate,
    val to: LocalDate,
    /** The last day of the easier start after it; null when the plan goes straight on. */
    val easyUntil: LocalDate? = null,
)

/** `POST /plan-breaks`. */
@Serializable
data class CreatePlanBreakRequest(val reason: BreakReason, val from: LocalDate, val to: LocalDate)

/** `GET /plan-advice`: at most one suggestion at a time, and none during a break. */
@Serializable
data class PlanAdviceDto(
    val advice: AdviceDto? = null,
    /** The break you are on, or the next one. */
    val currentBreak: PlanBreakDto? = null,
)

/** `POST /plan-advice/accept` and `/plan-advice/decline`. */
@Serializable
data class AdviceAnswerRequest(val id: String)
