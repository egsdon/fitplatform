package io.fitplatform.backend.training

import io.fitplatform.backend.common.ApiException
import io.fitplatform.backend.common.Uuid7
import io.fitplatform.backend.integration.garmin.GarminHealthRepository
import io.fitplatform.backend.training.fit.WorkoutFitFile
import io.fitplatform.backend.training.matching.MatchSuggestions
import io.fitplatform.contracts.api.error.ErrorCodes
import io.fitplatform.contracts.api.error.FieldError
import io.fitplatform.contracts.api.plan.CreateScheduledWorkoutRequest
import io.fitplatform.contracts.api.plan.PlanInputsDto
import io.fitplatform.contracts.api.plan.RunFeeling
import io.fitplatform.contracts.api.plan.ScheduledWorkoutDto
import io.fitplatform.contracts.api.plan.ScheduledWorkoutKind
import io.fitplatform.contracts.api.plan.ScheduledWorkoutStatus
import io.fitplatform.contracts.api.plan.UpdateScheduledWorkoutRequest
import io.fitplatform.contracts.workout.EstimateContext
import io.fitplatform.contracts.workout.WorkoutDefinition
import io.fitplatform.contracts.workout.WorkoutEstimator
import io.fitplatform.contracts.workout.WorkoutValidation
import java.util.UUID
import java.util.zip.CRC32
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

/**
 * Workouts on the calendar: add your own, move or change one, skip it (and take that back), delete it. Only planned
 * workouts change; a plan's race stays on the race day.
 */
@Service
class ScheduledWorkoutService(
    private val plans: PlanRepository,
    private val support: TrainingSupport,
    private val suggestions: MatchSuggestions,
    private val garminHealth: GarminHealthRepository,
) {

    @Transactional
    fun create(userId: UUID, req: CreateScheduledWorkoutRequest): ScheduledWorkoutDto {
        val time = support.userTime(userId)
        val errors = dateErrors(req.scheduledOn, time.today) + definitionErrors(req.definition)
        if (errors.isNotEmpty()) throw ApiException.validation(errors)
        val estimate = WorkoutEstimator.estimate(req.definition, context(time, plans.currentPlan(userId)?.inputs))
        val id = Uuid7.next()
        plans.insertWorkout(id, userId, null, NewWorkout(req.scheduledOn, ScheduledWorkoutKind.WORKOUT, null, req.definition, estimate), time.now)
        return suggestions.forOne(userId, time, plans.findWorkout(userId, id)!!)
    }

    @Transactional(readOnly = true)
    fun get(userId: UUID, id: UUID): ScheduledWorkoutDto =
        suggestions.forOne(userId, support.userTime(userId), plans.findWorkout(userId, id) ?: throw notFound("Workout"))

    /** The workout for a Garmin watch or bike computer. */
    class WatchFile(val name: String, val bytes: ByteArray)

    @Transactional(readOnly = true)
    fun watchFile(userId: UUID, id: UUID): WatchFile {
        val time = support.userTime(userId)
        val workout = plans.findWorkout(userId, id) ?: throw notFound("Workout")
        val definition = workout.definition
        val problems = WorkoutFitFile.problems(definition)
        if (problems.isNotEmpty()) throw ApiException.validation(problems.map { it.copy(field = "definition.${it.field}") })
        val day = workout.scheduledOn
        // The date first: the watch lists workouts by name only, and a plan has many with the same one.
        val month = day.month.name.take(3).lowercase().replaceFirstChar(Char::uppercase)
        // The same workout gives the same number until it changes, so its file replaces itself instead of piling up.
        val serial = CRC32().apply { update("$id:${workout.version}".toByteArray()) }.value.coerceAtLeast(1)
        val bytes = WorkoutFitFile.encode(definition, "${day.day} $month ${definition.name}", serial, java.time.Instant.ofEpochMilli(time.now.toEpochMilliseconds()), time.profile.maxHr, garminHealth.hrZones(userId))
        val slug = definition.name.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').take(40).trim('-').ifEmpty { "workout" }
        return WatchFile("$day-$slug.fit", bytes)
    }

    @Transactional
    fun update(userId: UUID, id: UUID, expectedVersion: Long, req: UpdateScheduledWorkoutRequest): ScheduledWorkoutDto {
        val time = support.userTime(userId)
        val current = plans.findWorkout(userId, id, forUpdate = true) ?: throw notFound("Workout")
        if (current.version != expectedVersion) throw conflict(current.version)
        if (current.status != ScheduledWorkoutStatus.PLANNED) {
            throw invalidState("Not planned", "Only a planned workout can be changed; this one is ${current.status}.")
        }
        val plan = current.planId?.let { plans.findPlan(userId, UUID.fromString(it)) }

        val errors = mutableListOf<FieldError>()
        val on = req.scheduledOn ?: current.scheduledOn
        if (on != current.scheduledOn) {
            if (current.kind == ScheduledWorkoutKind.RACE) {
                throw invalidState("The race day is fixed", "The race is on the plan's race day. For another date, create a new plan.")
            }
            errors += dateErrors(on, time.today)
            if (errors.isEmpty() && plan != null && (on < plan.startDate || on > plan.endDate)) {
                errors += FieldError("scheduledOn", "OUTSIDE_PLAN", "Move it within the plan: ${plan.startDate} to ${plan.endDate}")
            }
        }
        req.definition?.let { errors += definitionErrors(it) }
        if (errors.isNotEmpty()) throw ApiException.validation(errors)

        val definition = req.definition ?: current.definition
        val estimate = if (req.definition == null) {
            current.estimate
        } else {
            WorkoutEstimator.estimate(definition, context(time, plan?.inputs ?: plans.currentPlan(userId)?.inputs))
        }
        if (!plans.updateWorkout(userId, id, expectedVersion, on, definition, estimate, time.now)) throw conflict(null)
        return suggestions.forOne(userId, time, plans.findWorkout(userId, id)!!)
    }

    @Transactional
    fun skip(userId: UUID, id: UUID): ScheduledWorkoutDto =
        changeStatus(userId, id, from = ScheduledWorkoutStatus.PLANNED, to = ScheduledWorkoutStatus.SKIPPED, "Only a planned workout can be skipped")

    @Transactional
    fun unskip(userId: UUID, id: UUID): ScheduledWorkoutDto =
        changeStatus(userId, id, from = ScheduledWorkoutStatus.SKIPPED, to = ScheduledWorkoutStatus.PLANNED, "Only a skipped workout can be planned again")

    /** How a completed workout felt: the plan's suggestions to go easier or harder come from it. */
    @Transactional
    fun setFeeling(userId: UUID, id: UUID, feeling: RunFeeling?): ScheduledWorkoutDto {
        val time = support.userTime(userId)
        val workout = plans.findWorkout(userId, id, forUpdate = true) ?: throw notFound("Workout")
        if (workout.status != ScheduledWorkoutStatus.COMPLETED) throw invalidState("Not done", "Only a completed workout can have felt like something; this one is ${workout.status}.")
        plans.setFeeling(userId, id, feeling, time.now)
        return plans.findWorkout(userId, id)!!
    }

    @Transactional
    fun delete(userId: UUID, id: UUID) {
        val time = support.userTime(userId)
        val workout = plans.findWorkout(userId, id, forUpdate = true) ?: throw notFound("Workout")
        if (workout.kind == ScheduledWorkoutKind.RACE && workout.planId != null) {
            throw invalidState("The race is part of the plan", "To drop the race, abandon the plan.")
        }
        plans.deleteWorkout(userId, id, time.now)
    }

    private fun changeStatus(userId: UUID, id: UUID, from: ScheduledWorkoutStatus, to: ScheduledWorkoutStatus, rule: String): ScheduledWorkoutDto {
        val time = support.userTime(userId)
        val workout = plans.findWorkout(userId, id, forUpdate = true) ?: throw notFound("Workout")
        if (workout.status != from) throw invalidState("Not ${from.name.lowercase()}", "$rule; this one is ${workout.status}.")
        plans.setWorkoutStatus(userId, id, to, time.now)
        return suggestions.forOne(userId, time, plans.findWorkout(userId, id)!!)
    }

    /** Pace by zone from the plan's recent result, if there is one; max heart rate from the profile. */
    private fun context(time: TrainingSupport.UserTime, inputs: PlanInputsDto?) =
        EstimateContext(inputs?.zonePacesSecondsPerKm.orEmpty(), time.profile.maxHr)

    private fun dateErrors(on: LocalDate, today: LocalDate): List<FieldError> = when {
        on < today -> listOf(FieldError("scheduledOn", "IN_PAST", "Plan it for today or later"))
        on > today.plus(MAX_AHEAD_DAYS, DateTimeUnit.DAY) -> listOf(FieldError("scheduledOn", "TOO_FAR", "Plan it within a year"))
        else -> emptyList()
    }

    private fun definitionErrors(definition: WorkoutDefinition): List<FieldError> =
        WorkoutValidation.validate(definition).map { it.copy(field = "definition.${it.field}") }

    private fun conflict(currentVersion: Long?) = ApiException(
        HttpStatus.PRECONDITION_FAILED,
        ErrorCodes.VERSION_CONFLICT,
        "Workout was changed elsewhere",
        "Reload the workout and apply your changes again." + (currentVersion?.let { " Current version is $it." } ?: ""),
    )

    companion object {
        const val MAX_AHEAD_DAYS = 366
    }
}
