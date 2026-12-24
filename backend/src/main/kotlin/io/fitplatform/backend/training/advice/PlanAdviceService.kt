package io.fitplatform.backend.training.advice

import io.fitplatform.backend.activity.TimedActivity
import io.fitplatform.backend.common.ApiException
import io.fitplatform.backend.common.Uuid7
import io.fitplatform.backend.health.HealthDays
import io.fitplatform.backend.sync.lockUserChanges
import io.fitplatform.backend.training.PlanRepository
import io.fitplatform.backend.training.PlanRow
import io.fitplatform.backend.training.PlanService
import io.fitplatform.backend.training.TrainingSupport
import io.fitplatform.backend.training.effectiveStatus
import io.fitplatform.backend.training.engine.Paces
import io.fitplatform.backend.training.engine.PlanGenerator
import io.fitplatform.backend.training.invalidState
import io.fitplatform.backend.training.matching.MatchSuggestions
import io.fitplatform.backend.training.notFound
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.error.FieldError
import io.fitplatform.contracts.api.plan.AdviceChangeDto
import io.fitplatform.contracts.api.plan.AdviceDto
import io.fitplatform.contracts.api.plan.AdviceKind
import io.fitplatform.contracts.api.plan.AdviceNightDto
import io.fitplatform.contracts.api.plan.BreakReason
import io.fitplatform.contracts.api.plan.CreatePlanBreakRequest
import io.fitplatform.contracts.api.plan.PlanAdviceDto
import io.fitplatform.contracts.api.plan.PlanBreakDto
import io.fitplatform.contracts.api.plan.PlanPacesDto
import io.fitplatform.contracts.api.plan.PlanStatus
import io.fitplatform.contracts.api.plan.ReshapePlanRequest
import io.fitplatform.contracts.api.plan.ScheduledWorkoutDto
import io.fitplatform.contracts.api.plan.ScheduledWorkoutKind
import io.fitplatform.contracts.api.plan.ScheduledWorkoutStatus
import io.fitplatform.contracts.api.plan.WorkoutRole
import io.fitplatform.contracts.workout.EstimateContext
import io.fitplatform.contracts.workout.WorkoutEstimator
import java.util.UUID
import kotlin.math.roundToInt
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toJavaLocalDate
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

/**
 * The plan that adapts: reads the days around today and last night, asks [PlanAdvisor] whether something is worth
 * changing, and changes it only when told to. Also breaks: days off, with an easier start after them.
 */
@Service
class PlanAdviceService(
    private val plans: PlanRepository,
    private val planService: PlanService,
    private val support: TrainingSupport,
    private val suggestions: MatchSuggestions,
    private val health: HealthDays,
    private val repo: PlanAdviceRepository,
    private val jdbc: JdbcClient,
) {
    private class Found(val advice: Advice, val dto: AdviceDto)

    @Transactional(readOnly = true)
    fun current(userId: UUID, reshape: Boolean = false): PlanAdviceDto {
        val time = support.userTime(userId)
        val plan = activePlan(userId, time.today) ?: return PlanAdviceDto()
        val pause = repo.openBreaks(userId, plan.id, time.today).firstOrNull()?.dto
        return PlanAdviceDto(find(plan, time, reshape)?.dto, pause)
    }

    @Transactional
    fun accept(userId: UUID, id: String, reshape: Boolean = false): PlanAdviceDto {
        val (plan, time, found) = answering(userId, id, reshape)
        val advice = found.advice
        when {
            advice.reshape != null -> planService.reshape(userId, plan.id, ReshapePlanRequest(wishes = advice.reshape.wishes), advice.reshape.share)
            advice.paces != null -> repace(plan, advice.paces, time)
            else -> apply(plan, advice.changes, time)
        }
        repo.saveAnswer(userId, advice.subject, time.today)
        return current(userId, reshape)
    }

    @Transactional
    fun decline(userId: UUID, id: String, reshape: Boolean = false): PlanAdviceDto {
        val (_, time, found) = answering(userId, id, reshape)
        repo.saveAnswer(userId, found.advice.subject, time.today)
        return current(userId, reshape)
    }

    @Transactional
    fun startBreak(userId: UUID, req: CreatePlanBreakRequest): PlanBreakDto {
        jdbc.lockUserChanges(userId)
        val time = support.userTime(userId)
        val plan = activePlan(userId, time.today) ?: throw invalidState("No active plan", "A break is from a plan that is active.")
        val errors = mutableListOf<FieldError>()
        if (req.from < time.today) errors += FieldError("from", "IN_PAST", "Start the break today or later")
        if (req.to < req.from) errors += FieldError("to", "BEFORE_FROM", "End it on or after its first day")
        else if (req.from.daysUntil(req.to) >= BreakPlanner.MAX_DAYS) errors += FieldError("to", "TOO_FAR", "Take at most ${BreakPlanner.MAX_DAYS} days")
        if (req.from < plan.startDate) errors += FieldError("from", "OUTSIDE_PLAN", "The plan starts on ${plan.startDate}")
        if (req.to > plan.endDate) errors += FieldError("to", "OUTSIDE_PLAN", "The plan ends on ${plan.endDate}")
        if (plan.raceDate != null && plan.raceDate in req.from..req.to) errors += FieldError("to", "RACE_DAY", "The race is on ${plan.raceDate}")
        if (errors.isNotEmpty()) throw ApiException.validation(errors)
        if (repo.openBreaks(userId, plan.id, time.today).isNotEmpty()) throw invalidState("Already on a break", "End the break you have first.")
        return saveBreak(plan, req.reason, req.from, req.to, time)
    }

    /**
     * Back early, or not going after all: what the break changed and nobody changed since is as it was, from today on.
     * Days already off still count for the easier start after them.
     */
    @Transactional
    fun endBreak(userId: UUID, id: UUID) {
        jdbc.lockUserChanges(userId)
        val time = support.userTime(userId)
        val stored = repo.findOpen(userId, id)?.takeIf { it.dto.to >= time.today } ?: throw notFound("Break")
        for (c in stored.changes) {
            val before = c.workout
            if (before.scheduledOn < time.today) continue
            val workoutId = UUID.fromString(before.id)
            val now = plans.findWorkout(userId, workoutId, forUpdate = true)?.takeIf { it.version == c.versionAfter } ?: continue
            if (now.status == ScheduledWorkoutStatus.SKIPPED) {
                plans.setWorkoutStatus(userId, workoutId, ScheduledWorkoutStatus.PLANNED, time.now)
            } else {
                plans.updateWorkout(userId, workoutId, now.version, before.scheduledOn, before.definition, before.estimate, time.now, before.role)
            }
        }
        repo.endBreak(id, time.now)
        val plan = activePlan(userId, time.today)?.takeIf { it.id == stored.planId } ?: return
        val lastOff = time.today.minus(1, DateTimeUnit.DAY)
        if (stored.dto.from <= lastOff) saveBreak(plan, stored.dto.reason, stored.dto.from, lastOff, time)
    }

    private fun saveBreak(plan: PlanRow, reason: BreakReason, from: LocalDate, to: LocalDate, time: TrainingSupport.UserTime): PlanBreakDto {
        val result = BreakPlanner.plan(
            from, from.daysUntil(to) + 1, reason == BreakReason.SICK, plan.id.toString(), plan.endDate, plan.inputs,
            plans.workoutsBetween(plan.userId, maxOf(from, time.today), plan.endDate),
        )
        val dto = PlanBreakDto(Uuid7.next().toString(), reason, from, to, result.easyUntil)
        apply(plan, result.changes, time)
        val before = result.changes.map { c -> BeforeBreak(c.workout, plans.findWorkout(plan.userId, UUID.fromString(c.workout.id))!!.version) }
        repo.insertBreak(plan.userId, plan.id, dto, before, time.now)
        return dto
    }

    private data class Answering(val plan: PlanRow, val time: TrainingSupport.UserTime, val found: Found)

    private fun answering(userId: UUID, id: String, reshape: Boolean): Answering {
        // Two answers at once: the second finds the calendar as the first left it.
        jdbc.lockUserChanges(userId)
        val time = support.userTime(userId)
        val plan = activePlan(userId, time.today)
        val found = plan?.let { find(it, time, reshape) }?.takeIf { it.dto.id == id }
            ?: throw invalidState("Out of date", "The plan changed since. Look at it again.")
        return Answering(plan, time, found)
    }

    private fun activePlan(userId: UUID, today: LocalDate): PlanRow? = plans.currentPlan(userId)?.takeIf { effectiveStatus(it, today) == PlanStatus.ACTIVE }

    /** [reshape]: whether the app knows the suggestions that build the plan anew. */
    private fun find(plan: PlanRow, time: TrainingSupport.UserTime, reshape: Boolean): Found? {
        val today = time.today
        if (repo.openBreaks(plan.userId, plan.id, today).any { it.dto.from <= today }) return null
        val from = today.minus(LOOK_BACK_DAYS, DateTimeUnit.DAY)
        val to = today.plus(LOOK_AHEAD_DAYS, DateTimeUnit.DAY)
        val activities = support.activitiesByDay(plan.userId, time.zone, from.minus(1, DateTimeUnit.DAY), today)
        val workouts = suggestions.apply(plan.userId, today, plans.workoutsBetween(plan.userId, from, to), activities).filter { it.definition.sport != Sport.STRENGTH }
        val night = health.days(plan.userId, today.toJavaLocalDate(), today.toJavaLocalDate()).firstOrNull()
            ?.let { Night(it.sleepSeconds, it.sleepScore, it.hrvNight, it.hrvBalancedLow) }
        val sessions = workouts.filter {
            it.planId == plan.id.toString() && it.status == ScheduledWorkoutStatus.COMPLETED && (it.role == WorkoutRole.THRESHOLD || it.role == WorkoutRole.INTERVALS)
        }.mapNotNull { w ->
            plans.findComparison(plan.userId, UUID.fromString(w.id))?.let { PlanAdvisor.session(w.scheduledOn, it.compliance.steps, plan.inputs, time.profile.maxHr) }
        }
        val anew = if (reshape && repo.openBreaks(plan.userId, plan.id, today).isEmpty()) planService.reshapeFrom(plan, time) else null
        val input = AdviceInput(
            today = today,
            planId = plan.id.toString(),
            planEnd = plan.endDate,
            inputs = plan.inputs,
            workouts = workouts,
            phases = plans.weeksOf(plan.id).associate { it.startsOn to it.phase },
            night = night,
            ranToday = activities[today].orEmpty().any { it.summary.sport == Sport.RUNNING },
            sessions = sessions,
            answered = repo.answers(plan.userId),
            maxHr = time.profile.maxHr,
            lately = if (anew == null) emptyList() else lately(plan, today, workouts, activities),
            felt = workouts.filter { it.planId == plan.id.toString() && it.role in DEMANDING }.mapNotNull { w -> w.feeling?.let { FeltRun(w.scheduledOn, it) } },
            from = anew,
        )
        val advice = PlanAdvisor.advise(input) ?: return null
        val context = context(plan, time)
        return Found(
            advice,
            AdviceDto(
                id = id(advice),
                kind = advice.kind,
                changes = advice.changes.map { c ->
                    when (c) {
                        is PlanChange.Move -> AdviceChangeDto(c.workout, to = c.to)
                        is PlanChange.Ease -> AdviceChangeDto(c.workout, definition = c.definition, estimate = WorkoutEstimator.estimate(c.definition, context))
                        is PlanChange.Skip -> AdviceChangeDto(c.workout, skipped = true)
                    }
                },
                night = night?.takeIf { advice.kind == AdviceKind.EASE_TODAY }?.let { AdviceNightDto(it.sleepSeconds, it.sleepScore, it.hrv, it.hrvLow, it.lowHrv) },
                pacesNow = plan.inputs.paces.takeIf { advice.paces != null },
                pacesNew = advice.paces?.dto(),
                plannedSeconds = advice.planned,
                ranSeconds = advice.ran,
                from = anew.takeIf { advice.reshape != null },
            ),
        )
    }

    /** The last two whole weeks, when both were in the plan as it is now and none of their days was off. */
    private fun lately(plan: PlanRow, today: LocalDate, workouts: List<ScheduledWorkoutDto>, activities: Map<LocalDate, List<TimedActivity>>): List<PlannedAndRun> {
        val monday = PlanGenerator.monday(today)
        val first = monday.minus(PlanAdvisor.FIT_WEEKS * 7, DateTimeUnit.DAY)
        if (first < plan.startDate || plan.inputs.reshapedFrom.let { it != null && first < it }) return emptyList()
        if (repo.allBreaks(plan.userId).any { it.from < monday && (it.easyUntil ?: it.to) >= first }) return emptyList()
        return (0 until PlanAdvisor.FIT_WEEKS).map { w ->
            val week = first.plus(w * 7, DateTimeUnit.DAY)..first.plus(w * 7 + 6, DateTimeUnit.DAY)
            PlannedAndRun(
                workouts.filter { it.planId == plan.id.toString() && it.scheduledOn in week }.sumOf { it.estimate.durationSeconds ?: 0 },
                activities.filterKeys { it in week }.values.flatten().filter { it.summary.sport == Sport.RUNNING }
                    .sumOf { it.timerS ?: it.summary.elapsedS ?: 0.0 }.roundToInt(),
            )
        }
    }

    /** The subject and everything that would change, with the versions it was worked out from. */
    private fun id(a: Advice): String = (listOf(a.kind.name, a.subject) + a.changes.map { c ->
        val what = when (c) {
            is PlanChange.Move -> "to ${c.to}"
            is PlanChange.Ease -> "easy"
            is PlanChange.Skip -> "skip"
        }
        "${c.workout.id} v${c.workout.version} $what"
    } + listOfNotNull(a.paces?.let { "${it.tempo}/${it.interval}" }, a.reshape?.toString())).joinToString("|")
        .let { UUID.nameUUIDFromBytes(it.toByteArray()).toString() }

    private fun context(plan: PlanRow, time: TrainingSupport.UserTime) = EstimateContext(plan.inputs.zonePacesSecondsPerKm, time.profile.maxHr)

    private fun apply(plan: PlanRow, changes: List<PlanChange>, time: TrainingSupport.UserTime) = changes.forEach { c ->
        val w = c.workout
        val id = UUID.fromString(w.id)
        when (c) {
            is PlanChange.Move -> check(plans.updateWorkout(plan.userId, id, w.version, c.to, w.definition, w.estimate, time.now)) { "changed under the lock" }
            is PlanChange.Ease -> check(
                plans.updateWorkout(plan.userId, id, w.version, w.scheduledOn, c.definition, WorkoutEstimator.estimate(c.definition, context(plan, time)), time.now, WorkoutRole.EASY),
            ) { "changed under the lock" }
            is PlanChange.Skip -> plans.setWorkoutStatus(plan.userId, id, ScheduledWorkoutStatus.SKIPPED, time.now)
        }
    }

    /** Every session still to come aims at the new paces, and so does the plan. */
    private fun repace(plan: PlanRow, new: Paces, time: TrainingSupport.UserTime) {
        val old = PlanAdvisor.pacesOf(plan.inputs)!!
        val inputs = plan.inputs.copy(paces = new.dto(), zonePacesSecondsPerKm = new.zonePaces())
        plans.updateInputs(plan, inputs, time.now)
        val context = EstimateContext(inputs.zonePacesSecondsPerKm, time.profile.maxHr)
        plans.workoutsOfPlan(plan.id)
            .filter { it.status == ScheduledWorkoutStatus.PLANNED && it.scheduledOn >= time.today && it.kind != ScheduledWorkoutKind.RACE }
            .forEach { w ->
                val definition = PlanAdvisor.repaced(w.definition, old, new)
                if (definition != w.definition) {
                    plans.updateWorkout(plan.userId, UUID.fromString(w.id), w.version, w.scheduledOn, definition, WorkoutEstimator.estimate(definition, context), time.now)
                }
            }
    }

    private fun Paces.dto() = PlanPacesDto(easy, tempo, interval)

    companion object {
        const val LOOK_BACK_DAYS = 28
        const val LOOK_AHEAD_DAYS = 14

        /** The runs worth asking about: how an easy one felt says little about the plan. */
        val DEMANDING = setOf(WorkoutRole.LONG, WorkoutRole.THRESHOLD, WorkoutRole.INTERVALS)
    }
}
