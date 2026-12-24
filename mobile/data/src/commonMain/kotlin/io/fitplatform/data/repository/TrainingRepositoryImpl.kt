package io.fitplatform.data.repository

import io.fitplatform.contracts.api.ContractsJson
import io.fitplatform.contracts.api.plan.AdviceDto
import io.fitplatform.contracts.api.plan.BreakReason
import io.fitplatform.contracts.api.plan.CalendarDayDto
import io.fitplatform.contracts.api.plan.CalendarWeekDto
import io.fitplatform.contracts.api.plan.CreatePlanBreakRequest
import io.fitplatform.contracts.api.plan.CreatePlanDraftRequest
import io.fitplatform.contracts.api.plan.CreateScheduledWorkoutRequest
import io.fitplatform.contracts.api.plan.PlanAdviceDto
import io.fitplatform.contracts.api.plan.PlanBreakDto
import io.fitplatform.contracts.api.plan.PlanDto
import io.fitplatform.contracts.api.plan.PlanLengthDto
import io.fitplatform.contracts.api.plan.PlanSummaryDto
import io.fitplatform.contracts.api.plan.PlanWeekDto
import io.fitplatform.contracts.api.plan.ReshapePlanRequest
import io.fitplatform.contracts.api.plan.RunFeeling
import io.fitplatform.contracts.api.plan.RunningZonesDto
import io.fitplatform.contracts.api.plan.ScheduledWorkoutDto
import io.fitplatform.contracts.api.plan.TrainingGoal
import io.fitplatform.contracts.api.plan.UpdateScheduledWorkoutRequest
import io.fitplatform.contracts.api.plan.VolumeDto
import io.fitplatform.contracts.api.plan.WorkoutComparisonDto
import io.fitplatform.contracts.api.plan.WorkoutRole
import io.fitplatform.contracts.workout.WorkoutDefinition
import io.fitplatform.data.api.FitApi
import io.fitplatform.data.auth.SessionManager
import io.fitplatform.data.db.FitDatabase
import io.fitplatform.domain.AdviceChange
import io.fitplatform.domain.AppError
import io.fitplatform.domain.CalendarDay
import io.fitplatform.domain.CalendarSnapshot
import io.fitplatform.domain.CalendarWeek
import io.fitplatform.domain.LocalFile
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.Plan
import io.fitplatform.domain.PlanAdvice
import io.fitplatform.domain.PlanDraftInput
import io.fitplatform.domain.PlanNews
import io.fitplatform.domain.PlanSummary
import io.fitplatform.domain.PlanWeek
import io.fitplatform.domain.PlannedWorkout
import io.fitplatform.domain.ServerClock
import io.fitplatform.domain.TrainingRepository
import io.fitplatform.domain.Volume
import io.fitplatform.domain.WorkoutComparison
import io.fitplatform.domain.map
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.minus
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.files.SystemTemporaryDirectory
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException

class TrainingRepositoryImpl(
    private val api: FitApi,
    private val db: FitDatabase,
    private val session: SessionManager,
    private val io: CoroutineDispatcher,
    private val clock: Clock = ServerClock,
    private val folder: Path = SystemTemporaryDirectory,
) : TrainingRepository {

    private val queries get() = db.cachedCalendarQueries

    override suspend fun cachedCalendar(from: LocalDate, to: LocalDate): CalendarSnapshot? {
        val userId = session.currentUserId ?: return null
        val (rows, state) = withContext(io) {
            queries.selectWeeks(userId, monday(from).toString(), monday(to).toString()).executeAsList() to
                queries.selectState(userId).executeAsOneOrNull()
        }
        val weeks = rows.mapNotNull { row -> decode(CalendarWeekDto.serializer(), row.json)?.let { it to row.fetched_at_epoch_ms } }
        if (weeks.isEmpty()) return null
        return CalendarSnapshot(
            today = null,
            currentPlan = state?.current_plan_json?.let { decode(PlanSummaryDto.serializer(), it) }?.toDomain(),
            weeks = weeks.map { it.first.toDomain() },
            fetchedAt = Instant.fromEpochMilliseconds(weeks.minOf { it.second }),
        )
    }

    override suspend fun refreshCalendar(from: LocalDate, to: LocalDate): Outcome<CalendarSnapshot> {
        val userId = session.currentUserId ?: return Outcome.Failure(AppError.SessionExpired)
        val dto = when (val r = apiCall { api.calendar(from, to) }) {
            is Outcome.Success -> r.value
            is Outcome.Failure -> return r
        }
        val now = clock.now()
        val stored = withContext(io) {
            db.transactionWithResult {
                // A sign-out while the request was in flight already emptied the tables: write nothing.
                if (session.currentUserId != userId) return@transactionWithResult false
                for (week in dto.weeks) {
                    queries.upsertWeek(userId, week.startsOn.toString(), encode(CalendarWeekDto.serializer(), week), now.toEpochMilliseconds())
                }
                queries.upsertState(userId, dto.currentPlan?.let { encode(PlanSummaryDto.serializer(), it) }, now.toEpochMilliseconds())
                queries.deleteWeeksFetchedBefore(userId, (now - KEEP_WEEKS_FOR).toEpochMilliseconds())
                true
            }
        }
        if (!stored) return Outcome.Failure(AppError.SessionExpired)
        return Outcome.Success(CalendarSnapshot(dto.today, dto.currentPlan?.toDomain(), dto.weeks.map { it.toDomain() }, now))
    }

    override suspend fun cachedWorkout(id: String): PlannedWorkout? {
        val userId = session.currentUserId ?: return null
        val rows = withContext(io) { queries.selectWeeksContaining(userId, "\"$id\"").executeAsList() }
        return rows.firstNotNullOfOrNull { row ->
            decode(CalendarWeekDto.serializer(), row.json)?.days?.flatMap { it.workouts }?.firstOrNull { it.id == id }
        }?.toDomain()
    }

    override suspend fun workout(id: String) = workoutCall(id) { api.scheduledWorkout(id) }

    override suspend fun skip(id: String) = workoutCall(id) { api.skipWorkout(id) }

    override suspend fun unskip(id: String) = workoutCall(id) { api.unskipWorkout(id) }

    override suspend fun setFeeling(id: String, feeling: RunFeeling) = workoutCall(id) { api.setWorkoutFeeling(id, feeling) }

    override suspend fun move(id: String, to: LocalDate, expectedVersion: Long) =
        workoutCall(id) { api.updateScheduledWorkout(id, UpdateScheduledWorkoutRequest(scheduledOn = to), expectedVersion) }

    override suspend fun create(on: LocalDate, definition: WorkoutDefinition, requestKey: String): Outcome<PlannedWorkout> {
        val userId = session.currentUserId ?: return Outcome.Failure(AppError.SessionExpired)
        val result = apiCall { api.createScheduledWorkout(CreateScheduledWorkoutRequest(on, definition), requestKey) }
        // Into its day in the saved weeks, if that week is saved.
        if (result is Outcome.Success) replaceSaved(userId, result.value.id, result.value)
        return result.map { it.toDomain() }
    }

    override suspend fun edit(id: String, definition: WorkoutDefinition, expectedVersion: Long) =
        workoutCall(id) { api.updateScheduledWorkout(id, UpdateScheduledWorkoutRequest(definition = definition), expectedVersion) }

    override suspend fun delete(id: String): Outcome<Unit> {
        val userId = session.currentUserId ?: return Outcome.Failure(AppError.SessionExpired)
        val result = apiCall { api.deleteScheduledWorkout(id) }
        if (result is Outcome.Success || (result as? Outcome.Failure)?.error == AppError.NotFound) {
            replaceSaved(userId, id, null)
        }
        return result
    }

    override suspend fun match(id: String, activityId: String) = workoutCall(id, comparisonChanged = true) { api.matchWorkout(id, activityId) }

    override suspend fun unmatch(id: String) = workoutCall(id, comparisonChanged = true) { api.unmatchWorkout(id) }

    override suspend fun decline(id: String, activityId: String) = workoutCall(id) { api.declineMatch(id, activityId) }

    override suspend fun watchFile(workout: PlannedWorkout): Outcome<LocalFile> = withContext(io) {
        val name = "workout-${workout.scheduledOn}.fit"
        val path = Path(folder, name)
        val result = apiCall { api.workoutWatchFile(workout.id, path) }
        if (result is Outcome.Failure) runCatching { SystemFileSystem.delete(path, mustExist = false) }
        result.map { LocalFile(path.toString(), name, "application/vnd.ant.fit") }
    }

    override suspend fun cachedComparison(id: String): WorkoutComparison? {
        val userId = session.currentUserId ?: return null
        val json = withContext(io) { queries.selectComparison(id, userId).executeAsOneOrNull() } ?: return null
        return decode(WorkoutComparisonDto.serializer(), json)?.toDomain()
    }

    override suspend fun comparison(id: String): Outcome<WorkoutComparison> {
        val userId = session.currentUserId ?: return Outcome.Failure(AppError.SessionExpired)
        val result = apiCall { api.workoutComparison(id) }
        withContext(io) {
            db.transaction {
                if (session.currentUserId != userId) return@transaction
                when {
                    result is Outcome.Success -> queries.upsertComparison(id, userId, encode(WorkoutComparisonDto.serializer(), result.value))
                    // Unmatched or deleted elsewhere.
                    result is Outcome.Failure && result.error.isGone() -> queries.deleteComparison(id, userId)
                }
            }
        }
        return result.map { it.toDomain() }
    }

    override suspend fun plans(): Outcome<List<PlanSummary>> = apiCall { api.plans() }.map { list -> list.items.map { it.toDomain() } }

    override suspend fun plan(id: String): Outcome<Plan> = apiCall { api.plan(id) }.map { it.toDomain() }

    override suspend fun createDraft(input: PlanDraftInput): Outcome<Plan> = apiCall {
        api.createPlanDraft(
            CreatePlanDraftRequest(
                goal = input.goal,
                strengthPerWeek = input.strengthPerWeek,
                raceDate = input.raceDate,
                weeks = input.weeks,
                targetTimeSeconds = input.targetTimeSeconds,
                startDate = input.startDate,
                runDaysPerWeek = input.runDaysPerWeek,
                restDays = input.restDays?.sorted(),
                longRunDay = input.longRunDay,
                currentWeeklySeconds = input.currentWeeklySeconds,
                longestRecentRunSeconds = input.longestRecentRunSeconds,
                paces = input.paces,
                focus = input.focus,
                wishes = input.wishes,
                away = input.away,
                usualWeeklySeconds = input.usualWeeklySeconds,
            ),
        )
    }.map { it.toDomain() }

    override suspend fun approve(id: String): Outcome<Plan> = apiCall { api.approvePlan(id) }.map { it.toDomain() }

    override suspend fun pause(id: String): Outcome<Plan> = apiCall { api.pausePlan(id) }.map { it.toDomain() }

    override suspend fun resume(id: String): Outcome<Plan> = apiCall { api.resumePlan(id) }.map { it.toDomain() }

    override suspend fun setStrength(id: String, perWeek: Int): Outcome<Plan> = apiCall { api.setPlanStrength(id, perWeek) }.map { it.toDomain() }

    override suspend fun reshape(id: String, change: ReshapePlanRequest): Outcome<Plan> = apiCall { api.reshapePlan(id, change) }.map { it.toDomain() }

    override suspend fun runningZones(): Outcome<RunningZonesDto> = apiCall { api.runningZones() }

    override suspend fun planLength(goal: TrainingGoal, targetTimeSeconds: Int?): Outcome<PlanLengthDto> = apiCall { api.planLength(goal, targetTimeSeconds) }

    override suspend fun planNews(): Outcome<PlanNews> = apiCall { api.planAdvice() }.map { it.toDomain() }

    override suspend fun answerAdvice(id: String, accept: Boolean): Outcome<PlanNews> = apiCall { api.answerAdvice(id, accept) }.map { it.toDomain() }

    override suspend fun startBreak(reason: BreakReason, from: LocalDate, to: LocalDate): Outcome<PlanBreakDto> =
        apiCall { api.startBreak(CreatePlanBreakRequest(reason, from, to)) }

    override suspend fun endBreak(id: String): Outcome<Unit> = apiCall { api.endBreak(id) }

    override suspend fun deletePast(id: String): Outcome<Unit> = apiCall { api.deletePastPlan(id) }

    override suspend fun stop(id: String): Outcome<Unit> = apiCall { api.deletePlan(id) }

    /** Runs a call that returns the workout, and keeps the saved calendar in step with the answer. */
    private suspend fun workoutCall(
        id: String,
        comparisonChanged: Boolean = false,
        call: suspend () -> ScheduledWorkoutDto,
    ): Outcome<PlannedWorkout> {
        val userId = session.currentUserId ?: return Outcome.Failure(AppError.SessionExpired)
        val result = apiCall { call() }
        when {
            result is Outcome.Success -> replaceSaved(userId, id, result.value, dropComparison = comparisonChanged)
            // Deleted elsewhere: drop it here too.
            result is Outcome.Failure && result.error == AppError.NotFound -> replaceSaved(userId, id, null, dropComparison = true)
        }
        return result.map { it.toDomain() }
    }

    /**
     * Puts [replacement] where the saved weeks have workout [id] (on its new day, if that week is saved), or removes it
     * when [replacement] is null. The weeks' totals and rest days wait for the next fetch.
     */
    private suspend fun replaceSaved(userId: String, id: String, replacement: ScheduledWorkoutDto?, dropComparison: Boolean = false) {
        withContext(io) {
            db.transaction {
                if (session.currentUserId != userId) return@transaction
                if (dropComparison || replacement == null) queries.deleteComparison(id, userId)
                val rows = queries.selectWeeksContaining(userId, "\"$id\"").executeAsList()
                    .map { Triple(it.starts_on, it.json, it.fetched_at_epoch_ms) }
                    .toMutableList()
                val target = replacement?.let { monday(it.scheduledOn).toString() }
                if (target != null && rows.none { it.first == target }) {
                    queries.selectWeeks(userId, target, target).executeAsOneOrNull()?.let { rows += Triple(it.starts_on, it.json, it.fetched_at_epoch_ms) }
                }
                for ((startsOn, json, fetchedAt) in rows) {
                    val week = decode(CalendarWeekDto.serializer(), json) ?: continue
                    val days = week.days.map { day -> day.copy(workouts = day.withReplaced(id, replacement)) }
                    queries.upsertWeek(userId, startsOn, encode(CalendarWeekDto.serializer(), week.copy(days = days)), fetchedAt)
                }
            }
        }
    }

    private fun CalendarDayDto.withReplaced(id: String, replacement: ScheduledWorkoutDto?): List<ScheduledWorkoutDto> {
        val here = replacement != null && replacement.scheduledOn == date
        return when {
            here && workouts.any { it.id == id } -> workouts.map { if (it.id == id) replacement!! else it }
            here -> workouts + replacement!!
            else -> workouts.filterNot { it.id == id }
        }
    }

    private fun AppError.isGone() = this == AppError.NotFound || (this is AppError.Server && status == 409)

    private fun <T> encode(serializer: KSerializer<T>, value: T) = ContractsJson.encodeToString(serializer, value)

    /** Null for something saved by an older app version in a shape this one can't read: it is fetched again. */
    private fun <T> decode(serializer: KSerializer<T>, json: String): T? = try {
        ContractsJson.decodeFromString(serializer, json)
    } catch (_: SerializationException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

    private companion object {
        /** Weeks not fetched for this long are dropped from the device. */
        val KEEP_WEEKS_FOR = 180.days

        fun monday(date: LocalDate) = date.minus(DatePeriod(days = date.dayOfWeek.isoDayNumber - 1))
    }
}

internal fun PlanAdviceDto.toDomain() = PlanNews(advice?.toDomain(), currentBreak)

private fun AdviceDto.toDomain() = PlanAdvice(
    id = id,
    kind = kind,
    changes = changes.map { c ->
        val before = c.workout.toDomain()
        val definition = c.definition
        val after = when {
            c.skipped -> null
            definition != null -> before.copy(definition = definition, estimate = c.estimate ?: before.estimate, role = WorkoutRole.EASY)
            else -> before.copy(scheduledOn = c.to ?: before.scheduledOn)
        }
        AdviceChange(before, after)
    },
    night = night,
    pacesNow = pacesNow,
    pacesNew = pacesNew,
    plannedSeconds = plannedSeconds,
    ranSeconds = ranSeconds,
    from = from,
)

internal fun VolumeDto.toDomain() = Volume(seconds, meters, complete)

internal fun ScheduledWorkoutDto.toDomain() = PlannedWorkout(
    id = id,
    planId = planId,
    scheduledOn = scheduledOn,
    kind = kind,
    role = role,
    definition = definition,
    estimate = estimate,
    status = status,
    completedActivityId = completedActivityId,
    matchedBy = matchedBy,
    compliance = compliance,
    suggestedActivityId = suggestedActivityId,
    version = version,
    feeling = feeling,
)

internal fun CalendarWeekDto.toDomain() = CalendarWeek(
    startsOn = startsOn,
    planId = planId,
    phase = phase,
    planned = planned.toDomain(),
    actual = actual.toDomain(),
    days = days.map { d -> CalendarDay(d.date, d.workouts.map { it.toDomain() }, d.activities.map { it.toDomain() }, d.restDay) },
)

internal fun PlanSummaryDto.toDomain() = PlanSummary(
    id = id,
    status = status,
    goal = goal,
    raceDate = raceDate,
    targetTimeSeconds = targetTimeSeconds,
    goalPaceSecondsPerKm = goalPaceSecondsPerKm,
    startDate = startDate,
    endDate = endDate,
    pausedOn = pausedOn,
    version = version,
    focus = focus,
)

internal fun PlanWeekDto.toDomain() = PlanWeek(index, startsOn, phase, planned.toDomain(), actual.toDomain(), workouts.map { it.toDomain() })

internal fun PlanDto.toDomain() = Plan(summary.toDomain(), inputs, warnings, weeks.map { it.toDomain() })

internal fun WorkoutComparisonDto.toDomain() = WorkoutComparison(workoutId, activityId, matchedBy, matchedAt, summary, steps, repeats, notes)
