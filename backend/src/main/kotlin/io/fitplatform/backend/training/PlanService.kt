package io.fitplatform.backend.training

import io.fitplatform.backend.common.ApiException
import io.fitplatform.backend.common.Uuid7
import io.fitplatform.backend.progress.GarminPredictionRepository
import io.fitplatform.backend.training.advice.PlanAdviceRepository
import io.fitplatform.backend.training.advice.PlanAdvisor
import io.fitplatform.backend.training.engine.DayKind
import io.fitplatform.backend.training.engine.GeneratedPlan
import io.fitplatform.backend.training.engine.Paces
import io.fitplatform.backend.training.engine.PlanGenerator
import io.fitplatform.backend.training.engine.PlanGoal
import io.fitplatform.backend.training.engine.PlanInputs
import io.fitplatform.backend.training.engine.PlanLength
import io.fitplatform.backend.training.engine.PlanShape
import io.fitplatform.backend.training.engine.RunLoad
import io.fitplatform.backend.training.engine.RunningFitness
import io.fitplatform.backend.training.engine.StrengthPlanner
import io.fitplatform.backend.training.engine.WeekPhase
import io.fitplatform.backend.training.matching.MatchSuggestions
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.error.ErrorCodes
import io.fitplatform.contracts.api.error.FieldError
import io.fitplatform.contracts.api.plan.CreatePlanDraftRequest
import io.fitplatform.contracts.api.plan.InputSource
import io.fitplatform.contracts.api.plan.PlanDto
import io.fitplatform.contracts.api.plan.PlanInputsDto
import io.fitplatform.contracts.api.plan.PlanLengthDto
import io.fitplatform.contracts.api.plan.PlanListDto
import io.fitplatform.contracts.api.plan.PlanStatus
import io.fitplatform.contracts.api.plan.PlanWarningDto
import io.fitplatform.contracts.api.plan.PlanWeekDto
import io.fitplatform.contracts.api.plan.ReshapePlanRequest
import io.fitplatform.contracts.api.plan.RunningZonesDto
import io.fitplatform.contracts.api.plan.ScheduledWorkoutKind
import io.fitplatform.contracts.api.plan.ScheduledWorkoutStatus
import io.fitplatform.contracts.api.plan.TrainingGoal
import io.fitplatform.contracts.api.plan.TrainingPhase
import io.fitplatform.contracts.api.plan.WorkoutRole
import io.fitplatform.contracts.workout.WorkoutEstimator
import java.util.UUID
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

/**
 * Running plans: a draft from the plan generator, then approve, pause, resume, abandon. A plan's weeks are the calendar
 * weeks from the Monday of its first day to its last day.
 */
@Service
class PlanService(
    private val plans: PlanRepository,
    private val support: TrainingSupport,
    private val suggestions: MatchSuggestions,
    private val runningNow: RunningNow,
    private val garminPredictions: GarminPredictionRepository,
    private val advice: PlanAdviceRepository,
) {

    /** How long to train for [goal], by what the last weeks of running show ([PlanLength]). */
    @Transactional(readOnly = true)
    fun length(userId: UUID, goal: TrainingGoal, targetTimeSeconds: Int?): PlanLengthDto {
        val planGoal = PlanGoal.valueOf(goal.name)
        val meters = planGoal.raceMeters
            ?: throw ApiException.validation(listOf(FieldError("goal", "NOT_A_RACE", "Pick the weeks yourself without a race")))
        val time = support.userTime(userId)
        val measured = measure(userId, time)
        val now = if (targetTimeSeconds == null) null else levelNow(userId, meters, time)
        return PlanLength.of(planGoal, targetTimeSeconds, now, measured.weeklySeconds, measured.longestSeconds)
    }

    /**
     * How fast the runner is now: Garmin's own time for the race where it was set lately, otherwise the best effort of
     * the last six weeks ([RunningNow]).
     */
    private fun levelNow(userId: UUID, meters: Int, time: TrainingSupport.UserTime): RunningFitness? {
        val lately = time.today.minus(RunningNow.DAYS, DateTimeUnit.DAY)
        garminPredictions.all(userId).firstOrNull { abs(it.distanceMeters - meters) < 60 && it.on >= lately }
            ?.let { RunningFitness.fromPerformance(it.distanceMeters, it.seconds.toDouble()) }?.let { return it }
        return runningNow.best(userId, time)
    }

    /** Generates a plan and keeps it as a draft: nothing is on the calendar until it is approved. */
    @Transactional
    fun createDraft(userId: UUID, req: CreatePlanDraftRequest): PlanDto {
        val time = support.userTime(userId)
        val today = time.today
        val profile = time.profile

        val errors = mutableListOf<FieldError>()
        val startDate = req.startDate ?: today
        if (startDate < today) errors += FieldError("startDate", "IN_PAST", "Start today or later")
        if (startDate > today.plus(MAX_START_AHEAD_DAYS, DateTimeUnit.DAY)) errors += FieldError("startDate", "TOO_FAR", "Start within a year")
        val restDays = req.restDays ?: profile.preferredRestDays
        if (restDays.any { it !in 1..7 }) errors += FieldError("restDays", "OUT_OF_RANGE", "Use days 1 (Monday) to 7 (Sunday)")
        if (req.longRunDay !in 1..7) errors += FieldError("longRunDay", "OUT_OF_RANGE", "Use a day from 1 (Monday) to 7 (Sunday)")
        val chosen = req.paces
        if (chosen != null) {
            val all = listOf(chosen.easySecondsPerKm, chosen.tempoSecondsPerKm, chosen.intervalSecondsPerKm)
            if (all.any { it !in Paces.RANGE }) {
                errors += FieldError("paces", "OUT_OF_RANGE", "Choose paces from 2:30 to 15:00 a km")
            } else if (chosen.intervalSecondsPerKm > chosen.tempoSecondsPerKm || chosen.tempoSecondsPerKm > chosen.easySecondsPerKm) {
                errors += FieldError("paces", "OUT_OF_ORDER", "Intervals are the fastest, then tempo, then easy")
            }
        }
        // Older apps send a result to work the paces out from.
        val result = req.recentResult.takeIf { chosen == null }
        val fitness = result?.let { RunningFitness.fromPerformance(it.distanceMeters.toDouble(), it.durationSeconds.toDouble()) }
        if (result != null && fitness == null) {
            errors += FieldError("recentResult", "OUT_OF_RANGE", "Use a result from 1.5 km to a marathon, run in 3.5 minutes to 5 hours")
        }
        val paces = chosen?.let { Paces(it.easySecondsPerKm, it.tempoSecondsPerKm, it.intervalSecondsPerKm) } ?: fitness?.let(Paces::of)
        if (req.strengthPerWeek !in StrengthPlanner.PER_WEEK) errors += strengthError("strengthPerWeek")
        if (errors.isNotEmpty()) throw ApiException.validation(errors)
        // By heart rate: the paces of recent runs only turn time into distance.
        val fromRuns = if (paces == null) runningNow.zones(userId).paces?.let { Paces(it.easySecondsPerKm, it.tempoSecondsPerKm, it.intervalSecondsPerKm) } else null

        val measured = if (req.currentWeeklySeconds == null || req.longestRecentRunSeconds == null) measure(userId, time) else null
        val inputs = PlanInputs(
            goal = PlanGoal.valueOf(req.goal.name),
            startDate = startDate,
            raceDate = req.raceDate,
            weeks = req.weeks,
            currentWeeklySeconds = req.currentWeeklySeconds ?: measured!!.weeklySeconds,
            longestRecentRunSeconds = req.longestRecentRunSeconds ?: measured!!.longestSeconds,
            runDaysPerWeek = req.runDaysPerWeek,
            restDays = restDays.map { DayOfWeek(it) }.toSet(),
            longRunDay = DayOfWeek(req.longRunDay),
            targetTimeSeconds = req.targetTimeSeconds,
            paces = paces,
            zonePaces = if (chosen != null) paces!!.zonePaces() else (fitness?.zonePaces() ?: fromRuns?.zonePaces()).orEmpty(),
            maxHr = profile.maxHr,
            focus = req.focus,
            wishes = req.wishes,
            away = req.away,
            usualWeeklySeconds = req.usualWeeklySeconds,
        )
        PlanGenerator.validate(inputs).takeIf { it.isNotEmpty() }?.let { throw ApiException.validation(it) }
        val generated = PlanGenerator.generate(inputs)

        val plan = PlanRow(
            id = Uuid7.next(),
            userId = userId,
            status = PlanStatus.DRAFT,
            goal = req.goal,
            raceDate = req.raceDate,
            targetTimeSeconds = req.targetTimeSeconds,
            goalPaceSecondsPerKm = generated.goalPaceSecondsPerKm,
            startDate = generated.startDate,
            endDate = generated.endDate,
            inputs = PlanInputsDto(
                runDaysPerWeek = inputs.runDaysPerWeek,
                restDays = restDays.distinct().sorted(),
                restDaysSource = if (req.restDays != null) InputSource.ENTERED else InputSource.PROFILE,
                longRunDay = req.longRunDay,
                currentWeeklySeconds = inputs.currentWeeklySeconds,
                currentWeeklySource = if (req.currentWeeklySeconds != null) InputSource.ENTERED else InputSource.ACTIVITIES,
                longestRecentRunSeconds = inputs.longestRecentRunSeconds,
                longestRecentRunSource = if (req.longestRecentRunSeconds != null) InputSource.ENTERED else InputSource.ACTIVITIES,
                recentResult = result,
                paces = chosen,
                vo2max = fitness?.let { (it.vo2max * 10).roundToInt() / 10.0 },
                zonePacesSecondsPerKm = inputs.zonePaces,
                paceMethod = if (fromRuns != null) RunningZonesDto.METHOD else fitness?.let { RunningFitness.METHOD },
                maxHr = inputs.maxHr,
                strengthPerWeek = req.strengthPerWeek,
                focus = req.focus,
                wishes = req.wishes,
                away = req.away,
                usualWeeklySeconds = req.usualWeeklySeconds,
            ),
            warnings = generated.warnings.map { PlanWarningDto(it.code, it.message) },
            generator = GeneratedPlan.GENERATOR,
            generatorVersion = GeneratedPlan.VERSION,
            pausedOn = null,
            approvedAt = null,
            createdAt = time.now,
            version = 0,
        )
        val runs = workoutsOf(generated)
        val strength = strengthOf(
            plan, generated.weeks.map { it.startsOn to it.phase }, runs.associate { it.scheduledOn to loadOf(it.kind, it.role) }, req.strengthPerWeek, startDate,
        )
        plans.insertPlan(plan, weeksOf(generated), runs + strength, time.now)
        return assemble(plan, time)
    }

    @Transactional(readOnly = true)
    fun list(userId: UUID): PlanListDto {
        val today = support.userTime(userId).today
        return PlanListDto(plans.listPlans(userId).map { it.summaryOn(today) })
    }

    @Transactional(readOnly = true)
    fun get(userId: UUID, id: UUID): PlanDto {
        val time = support.userTime(userId)
        return assemble(plans.findPlan(userId, id) ?: throw notFound("Plan"), time)
    }

    /** Puts a draft on the calendar. Other drafts are deleted: they were alternatives to this one. */
    @Transactional
    fun approve(userId: UUID, id: UUID): PlanDto {
        val time = support.userTime(userId)
        plans.completeEnded(userId, time.today, time.now)
        val plan = plans.findPlan(userId, id, forUpdate = true) ?: throw notFound("Plan")
        if (plan.status != PlanStatus.DRAFT) throw invalidState("Not a draft", "Only a draft can be approved; this plan is ${plan.status}.")
        if (plan.startDate < time.today) {
            throw invalidState("Draft out of date", "This draft starts on ${plan.startDate}, which has passed. Create a new draft.")
        }
        plans.currentPlan(userId)?.let {
            throw ApiException(
                HttpStatus.CONFLICT,
                ErrorCodes.PLAN_ALREADY_ACTIVE,
                "Another plan is active",
                "Abandon the current plan (${it.id}) before approving a new one.",
            )
        }
        plans.updateStatus(plan, PlanStatus.ACTIVE, time.now, approved = true)
        plans.deleteDrafts(userId)
        return get(userId, id)
    }

    /** Plans strength anew from today on, around the runs as they are now. What was done or skipped stays. */
    @Transactional
    fun setStrength(userId: UUID, id: UUID, perWeek: Int): PlanDto {
        if (perWeek !in StrengthPlanner.PER_WEEK) throw ApiException.validation(listOf(strengthError("perWeek")))
        val time = support.userTime(userId)
        val plan = current(userId, id, time)
        if (plan.status != PlanStatus.DRAFT && plan.status != PlanStatus.ACTIVE) {
            throw invalidState("Not active", "Only a draft or an active plan can change; this plan is ${plan.status}.")
        }
        val from = maxOf(time.today, plan.startDate)
        plans.deleteStrengthFrom(plan, from, time.now)
        insertStrength(plan, perWeek, from, time)
        plans.updateInputs(plan, plan.inputs.copy(strengthPerWeek = perWeek), time.now)
        return get(userId, id)
    }

    /** Strength around the runs as they are now, from [from] on. */
    private fun insertStrength(plan: PlanRow, perWeek: Int, from: LocalDate, time: TrainingSupport.UserTime) {
        val (strength, others) = plans.workoutsOfPlan(plan.id).partition { it.definition.sport == Sport.STRENGTH }
        val runs = others.filter { it.status != ScheduledWorkoutStatus.SKIPPED }.groupBy { it.scheduledOn }.mapValues { (_, day) -> day.maxOf { loadOf(it.kind, it.role) } }
        val weeks = plans.weeksOf(plan.id).map { it.startsOn to WeekPhase.valueOf(it.phase.name) }
        strengthOf(plan, weeks, runs, perWeek, from, strength.map { it.scheduledOn }).forEach { plans.insertWorkout(Uuid7.next(), plan.userId, plan.id, it, time.now) }
    }

    /**
     * The Monday the rest of an active [plan] can be built anew from: today's while nothing was run yet, otherwise the
     * next one. Null when no week of it is left, or for a first 5 km, whose sessions are the same for everyone.
     */
    fun reshapeFrom(plan: PlanRow, time: TrainingSupport.UserTime): LocalDate? {
        if (plan.goal == TrainingGoal.FIRST_FIVE_K) return null
        val monday = monday(time.today)
        val ran = support.activitiesByDay(plan.userId, time.zone, time.today, time.today).values.flatten().any { it.summary.sport == Sport.RUNNING }
        val next = if (monday == time.today && !ran) monday else monday.plus(7, DateTimeUnit.DAY)
        return maxOf(next, monday(plan.startDate)).takeIf { from -> plans.weeksOf(plan.id).any { it.startsOn == from } }
    }

    /**
     * The rest of an active plan built anew by the same engine: its weeks, phases and last day stay, and it starts from
     * what was run lately. [share] below 1 starts from that part of it.
     */
    @Transactional
    fun reshape(userId: UUID, id: UUID, req: ReshapePlanRequest, share: Double = 1.0): PlanDto {
        val time = support.userTime(userId)
        val plan = current(userId, id, time)
        if (plan.status != PlanStatus.ACTIVE) throw invalidState("Not active", "Only an active plan can change; this plan is ${plan.status}.")
        val from = reshapeFrom(plan, time) ?: throw invalidState("Nothing left to change", "No week of this plan is still to come.")
        if (advice.openBreaks(userId, id, time.today).isNotEmpty()) throw invalidState("On a break", "End the break first.")
        val rows = plans.weeksOf(id)
        val week = rows.single { it.startsOn == from }.index
        val old = plan.inputs
        val wishes = req.wishes ?: old.wishes
        // Something that started to hurt gets its quiet weeks from here on.
        val quietUntil = if (wishes.hurts && !old.wishes.hurts) from.plus(PlanShape.HURTS_WEEKS * 7, DateTimeUnit.DAY) else old.quietUntil.takeIf { wishes.hurts }
        val (weekly, longest) = runNow(plan, time)
        val restDays = req.restDays ?: old.restDays
        val longRunDay = req.longRunDay ?: old.longRunDay
        val errors = mutableListOf<FieldError>()
        if (restDays.any { it !in 1..7 }) errors += FieldError("restDays", "OUT_OF_RANGE", "Use days 1 (Monday) to 7 (Sunday)")
        if (longRunDay !in 1..7) errors += FieldError("longRunDay", "OUT_OF_RANGE", "Use a day from 1 (Monday) to 7 (Sunday)")
        if (errors.isNotEmpty()) throw ApiException.validation(errors)
        val inputs = PlanInputs(
            goal = PlanGoal.valueOf(plan.goal.name),
            // A plan that was paused has a gap: counted back from this week, its weeks follow each other again.
            startDate = if (week == 0) plan.startDate else from.minus(week * 7, DateTimeUnit.DAY),
            raceDate = plan.raceDate,
            weeks = if (plan.raceDate == null) rows.maxOf { it.index } + 1 else null,
            currentWeeklySeconds = (weekly * share).roundToInt(),
            longestRecentRunSeconds = longest,
            runDaysPerWeek = req.runDaysPerWeek ?: old.runDaysPerWeek,
            restDays = restDays.map { DayOfWeek(it) }.toSet(),
            longRunDay = DayOfWeek(longRunDay),
            targetTimeSeconds = plan.targetTimeSeconds,
            paces = PlanAdvisor.pacesOf(old),
            zonePaces = old.zonePacesSecondsPerKm,
            maxHr = time.profile.maxHr,
            focus = old.focus,
            wishes = wishes,
            away = old.away,
            usualWeeklySeconds = old.usualWeeklySeconds,
            fromWeek = week,
            quietUntil = quietUntil,
        )
        PlanGenerator.validate(inputs).takeIf { it.isNotEmpty() }?.let { throw ApiException.validation(it) }
        val generated = PlanGenerator.generate(inputs)
        // A run of next week that was done early has its place already.
        val done = plans.workoutsOfPlan(id).filter { it.status == ScheduledWorkoutStatus.COMPLETED && it.scheduledOn >= from }.map { it.scheduledOn }
        val workouts = workoutsOf(generated).filter { it.kind != ScheduledWorkoutKind.RACE && it.scheduledOn !in done }
        plans.replaceFrom(plan, from, weeksOf(generated), workouts, time.now)
        val now = old.copy(
            runDaysPerWeek = inputs.runDaysPerWeek,
            restDays = restDays.distinct().sorted(),
            restDaysSource = if (req.restDays != null) InputSource.ENTERED else old.restDaysSource,
            longRunDay = longRunDay,
            currentWeeklySeconds = inputs.currentWeeklySeconds,
            currentWeeklySource = InputSource.ACTIVITIES,
            longestRecentRunSeconds = longest,
            longestRecentRunSource = InputSource.ACTIVITIES,
            maxHr = inputs.maxHr,
            wishes = wishes,
            reshapedFrom = from,
            quietUntil = quietUntil,
        )
        plans.updateInputs(plan, now, time.now, generated.warnings.map { PlanWarningDto(it.code, it.message) }, GeneratedPlan.VERSION)
        val current = plans.findPlan(userId, id)!!
        insertStrength(current, now.strengthPerWeek, from, time)
        return get(userId, id)
    }

    /**
     * What the rest of a plan starts from: the bigger of the last two whole weeks, as one of them may have been an
     * easier one, or the average of four weeks where that is more. A plan younger than that still counts what it
     * was built from: the runs before it may not be in the app.
     */
    private fun runNow(plan: PlanRow, time: TrainingSupport.UserTime): Pair<Int, Int> {
        val habits = runningNow.habits(plan.userId, time)
        val young = plan.startDate.daysUntil(time.today) < YOUNG_DAYS
        val weekly = maxOf(habits?.weeklySeconds ?: 0, runningNow.weeks(plan.userId, time, 2).max(), if (young) plan.inputs.currentWeeklySeconds else 0)
        val longest = maxOf(habits?.longestRunSeconds ?: 0, if (young) plan.inputs.longestRecentRunSeconds else 0)
        return weekly.coerceAtMost(PlanGenerator.MAX_WEEKLY) to longest.coerceAtMost(PlanGenerator.MAX_LONGEST)
    }

    private fun strengthError(field: String) = FieldError(field, "OUT_OF_RANGE", "Choose 0, 1 or 2 times a week")

    private fun loadOf(kind: ScheduledWorkoutKind, role: WorkoutRole?): RunLoad = when {
        kind == ScheduledWorkoutKind.RACE || role == WorkoutRole.RACE -> RunLoad.RACE
        role == WorkoutRole.LONG -> RunLoad.LONG
        role == WorkoutRole.THRESHOLD || role == WorkoutRole.INTERVALS -> RunLoad.HARD
        else -> RunLoad.EASY
    }

    private fun strengthOf(
        plan: PlanRow, weeks: List<Pair<LocalDate, WeekPhase>>, runs: Map<LocalDate, RunLoad>, perWeek: Int, from: LocalDate, kept: List<LocalDate> = emptyList(),
    ): List<NewWorkout> =
        StrengthPlanner.plan(weeks, runs, plan.inputs.restDays.toSet(), perWeek, from, plan.endDate, plan.raceDate, kept)
            .map { NewWorkout(it.date, ScheduledWorkoutKind.WORKOUT, null, it.workout, WorkoutEstimator.estimate(it.workout)) }

    @Transactional
    fun pause(userId: UUID, id: UUID): PlanDto {
        val time = support.userTime(userId)
        val plan = current(userId, id, time)
        if (plan.status != PlanStatus.ACTIVE) throw invalidState("Not active", "Only an active plan can be paused; this plan is ${plan.status}.")
        plans.updateStatus(plan, PlanStatus.PAUSED, time.now, pausedOn = time.today)
        return get(userId, id)
    }

    /**
     * A race plan carries on as it was: the race day does not move, and workouts planned during the pause were missed.
     * A plan without a race moves its weeks that had not started when it was paused to start on the first Monday from
     * today, so none of them is lost; the days between are a gap with no plan week.
     */
    @Transactional
    fun resume(userId: UUID, id: UUID): PlanDto {
        val time = support.userTime(userId)
        val plan = current(userId, id, time)
        if (plan.status != PlanStatus.PAUSED) throw invalidState("Not paused", "Only a paused plan can be resumed; this plan is ${plan.status}.")
        if (!plan.goal.isRace) {
            val nextWeek = monday(plan.pausedOn!!).plus(7, DateTimeUnit.DAY)
            val restart = monday(time.today.plus(6, DateTimeUnit.DAY))
            val days = nextWeek.daysUntil(restart)
            if (days > 0 && nextWeek <= plan.endDate) plans.shiftPlan(plan, nextWeek, nextWeek, days, time.now)
        }
        plans.updateStatus(plan, PlanStatus.ACTIVE, time.now)
        return get(userId, id)
    }

    /** A draft is deleted. An active or paused plan is abandoned: its planned workouts from today on are removed. */
    @Transactional
    fun delete(userId: UUID, id: UUID) {
        val time = support.userTime(userId)
        plans.completeEnded(userId, time.today, time.now)
        val plan = plans.findPlan(userId, id, forUpdate = true) ?: throw notFound("Plan")
        when (plan.status) {
            PlanStatus.DRAFT -> plans.deleteDraft(userId, id)
            PlanStatus.ACTIVE, PlanStatus.PAUSED -> {
                plans.deletePlannedFrom(plan, time.today, time.now)
                plans.updateStatus(plan, PlanStatus.ABANDONED, time.now, ended = true)
            }
            PlanStatus.COMPLETED, PlanStatus.ABANDONED -> throw invalidState("Plan has ended", "This plan is ${plan.status}; there is nothing to stop.")
        }
    }

    /** Deletes a plan that is over, for good, with its workouts. The runs that were matched to them stay. */
    @Transactional
    fun deletePast(userId: UUID, id: UUID) {
        val time = support.userTime(userId)
        val plan = current(userId, id, time)
        if (plan.status != PlanStatus.COMPLETED && plan.status != PlanStatus.ABANDONED) {
            throw invalidState("Plan hasn't ended", "This plan is ${plan.status}; stop it first.")
        }
        plans.deletePast(userId, id)
    }

    private fun current(userId: UUID, id: UUID, time: TrainingSupport.UserTime): PlanRow {
        plans.completeEnded(userId, time.today, time.now)
        return plans.findPlan(userId, id, forUpdate = true) ?: throw notFound("Plan")
    }

    /** The plan with every calendar week from its first Monday to its last day, its workouts and what was run. */
    private fun assemble(plan: PlanRow, time: TrainingSupport.UserTime): PlanDto {
        val rows = plans.weeksOf(plan.id).associateBy { it.startsOn }
        val first = monday(plan.startDate)
        val mondays = generateSequence(first) { it.plus(7, DateTimeUnit.DAY) }.takeWhile { it <= plan.endDate }.toList()
        // A day either side, for suggestions.
        val runs = support.activitiesByDay(plan.userId, time.zone, first.minus(1, DateTimeUnit.DAY), mondays.last().plus(7, DateTimeUnit.DAY))
        val workouts = plans.workoutsOfPlan(plan.id)
            .let { if (plan.status == PlanStatus.DRAFT) it else suggestions.apply(plan.userId, time.today, it, runs) }
            .groupBy { monday(it.scheduledOn) }
        val weeks = mondays.map { start ->
            val row = rows[start]
            val days = generateSequence(start) { it.plus(1, DateTimeUnit.DAY) }.take(7).toList()
            val inWeek = workouts[start].orEmpty()
            PlanWeekDto(
                index = row?.index,
                startsOn = start,
                phase = row?.phase,
                planned = plannedVolume(inWeek),
                actual = actualVolume(days.flatMap { runs[it].orEmpty() }),
                workouts = inWeek,
            )
        }
        return PlanDto(plan.summaryOn(time.today), plan.inputs, plan.warnings, plan.generator, plan.generatorVersion, weeks)
    }

    /** Running time a week over the last 4 weeks, and the longest run in them, from the user's activities. */
    private fun measure(userId: UUID, time: TrainingSupport.UserTime): Measured =
        runningNow.habits(userId, time).let { Measured(it?.weeklySeconds ?: 0, it?.longestRunSeconds ?: 0) }

    private class Measured(val weeklySeconds: Int, val longestSeconds: Int)

    private fun weeksOf(plan: GeneratedPlan) = plan.weeks.map {
        NewWeek(it.index, it.startsOn, TrainingPhase.valueOf(it.phase.name), it.trainingSeconds, it.trainingMeters, it.trainingLoad)
    }

    private fun workoutsOf(plan: GeneratedPlan) = plan.days.filter { it.kind != DayKind.REST }.map {
        NewWorkout(
            scheduledOn = it.date,
            kind = if (it.kind == DayKind.RACE) ScheduledWorkoutKind.RACE else ScheduledWorkoutKind.WORKOUT,
            role = it.role?.let { role -> WorkoutRole.valueOf(role.name) },
            definition = it.workout!!,
            estimate = it.estimate!!,
        )
    }

    companion object {
        /** How long a plan counts what it was built from as running now. */
        const val YOUNG_DAYS = 14
        const val MAX_START_AHEAD_DAYS = 365
    }
}
