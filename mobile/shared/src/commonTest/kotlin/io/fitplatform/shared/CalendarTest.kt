package io.fitplatform.shared

import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.coach.HeartRateZoneDto
import io.fitplatform.contracts.api.integration.IntegrationCapabilitiesDto
import io.fitplatform.contracts.api.integration.IntegrationDto
import io.fitplatform.contracts.api.integration.IntegrationProvider
import io.fitplatform.contracts.api.integration.IntegrationStatus
import io.fitplatform.contracts.api.plan.BreakReason
import io.fitplatform.contracts.api.plan.ComplianceSummaryDto
import io.fitplatform.contracts.api.plan.InputSource
import io.fitplatform.contracts.api.plan.MatchMethod
import io.fitplatform.contracts.api.plan.PlanBreakDto
import io.fitplatform.contracts.api.plan.PlanInputsDto
import io.fitplatform.contracts.api.plan.PlanLengthDto
import io.fitplatform.contracts.api.plan.PlanLengthReason
import io.fitplatform.contracts.api.plan.PlanPacesDto
import io.fitplatform.contracts.api.plan.PlanStatus
import io.fitplatform.contracts.api.plan.PlanWishesDto
import io.fitplatform.contracts.api.plan.ReshapePlanRequest
import io.fitplatform.contracts.api.plan.RunFeeling
import io.fitplatform.contracts.api.plan.RunningZonesDto
import io.fitplatform.contracts.api.plan.ScheduledWorkoutKind
import io.fitplatform.contracts.api.plan.ScheduledWorkoutStatus
import io.fitplatform.contracts.api.plan.StepAlignment
import io.fitplatform.contracts.api.plan.TrainingGoal
import io.fitplatform.contracts.api.plan.WorkoutRole
import io.fitplatform.contracts.api.profile.Sex
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.contracts.api.progress.ConsistencyDto
import io.fitplatform.contracts.api.progress.GarminPredictionDto
import io.fitplatform.contracts.api.progress.NightDto
import io.fitplatform.contracts.api.progress.PredictionDto
import io.fitplatform.contracts.api.progress.ProgressDto
import io.fitplatform.contracts.api.progress.RecoveryDto
import io.fitplatform.contracts.workout.StepDuration
import io.fitplatform.contracts.workout.StepIntent
import io.fitplatform.contracts.workout.StepTarget
import io.fitplatform.contracts.workout.WorkoutDefinition
import io.fitplatform.contracts.workout.WorkoutEstimate
import io.fitplatform.contracts.workout.WorkoutStep
import io.fitplatform.designsystem.DayState
import io.fitplatform.domain.ActivityDetailBundle
import io.fitplatform.domain.ActivityRepository
import io.fitplatform.domain.ActivitySummary
import io.fitplatform.domain.AppError
import io.fitplatform.domain.CalendarDay
import io.fitplatform.domain.CalendarSnapshot
import io.fitplatform.domain.CalendarWeek
import io.fitplatform.domain.ImportSummary
import io.fitplatform.domain.IntegrationRepository
import io.fitplatform.domain.LocalFile
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.Plan
import io.fitplatform.domain.PlanDraftInput
import io.fitplatform.domain.PlanNews
import io.fitplatform.domain.PlanSummary
import io.fitplatform.domain.PlanWeek
import io.fitplatform.domain.PlannedWorkout
import io.fitplatform.domain.Profile
import io.fitplatform.domain.ProfileDraft
import io.fitplatform.domain.ProfileRepository
import io.fitplatform.domain.ProgressRepository
import io.fitplatform.domain.TrainingRepository
import io.fitplatform.domain.Volume
import io.fitplatform.domain.WorkoutComparison
import io.fitplatform.shared.calendar.BlockDraft
import io.fitplatform.shared.calendar.CalendarMode
import io.fitplatform.shared.calendar.CalendarUiState
import io.fitplatform.shared.calendar.CalendarViewModel
import io.fitplatform.shared.calendar.DurationKind
import io.fitplatform.shared.calendar.PaceKind
import io.fitplatform.shared.calendar.PlanDraftViewModel
import io.fitplatform.shared.calendar.PlanStep
import io.fitplatform.shared.calendar.PlanViewModel
import io.fitplatform.shared.calendar.Race
import io.fitplatform.shared.calendar.TargetKind
import io.fitplatform.shared.calendar.TrainingFormat
import io.fitplatform.shared.calendar.WorkoutEditorViewModel
import io.fitplatform.shared.calendar.WorkoutState
import io.fitplatform.shared.calendar.WorkoutViewModel
import io.fitplatform.shared.calendar.WorkoutWords
import io.fitplatform.shared.calendar.asksFeeling
import io.fitplatform.shared.calendar.beforeStart
import io.fitplatform.shared.calendar.dayDescription
import io.fitplatform.shared.calendar.dayGlance
import io.fitplatform.shared.calendar.errorsUnder
import io.fitplatform.shared.calendar.monthState
import io.fitplatform.shared.calendar.upTheRoad
import io.fitplatform.shared.calendar.weekLine
import io.fitplatform.shared.calendar.workoutLine
import io.fitplatform.shared.home.HomeViewModel
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.editor_conflict
import io.fitplatform.shared.resources.editor_not_editable_done
import io.fitplatform.shared.resources.plan_paused
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.plus

class TrainingFormatTest {

    @Test
    fun typedTimes() {
        assertEquals(6300, TrainingFormat.parseTime("1:45:00"))
        assertEquals(1470, TrainingFormat.parseTime(" 24:30 "))
        assertEquals(2700, TrainingFormat.parseTime("45"))
        assertNull(TrainingFormat.parseTime("24:75"))
        assertNull(TrainingFormat.parseTime("1:2:3:4"))
        assertNull(TrainingFormat.parseTime("abc"))
        assertNull(TrainingFormat.parseTime("0:00"))
        assertNull(TrainingFormat.parseTime(""))
    }

    @Test
    fun datesAndSizes() {
        assertEquals("7–13 Dec", TrainingFormat.range(LocalDate(2026, 12, 7), LocalDate(2026, 12, 13)).english())
        assertEquals("28 Dec 2026 – 3 Jan 2027", TrainingFormat.range(LocalDate(2026, 12, 28), LocalDate(2027, 1, 3)).english())
        assertEquals("30 Nov – 6 Dec", TrainingFormat.range(LocalDate(2026, 11, 30), LocalDate(2026, 12, 6)).english())
        assertEquals("Wed 9 Dec", TrainingFormat.date(LocalDate(2026, 12, 9), 2026).english())
        assertEquals("Sun 14 Mar 2027", TrainingFormat.date(LocalDate(2027, 3, 14), 2026).english())
        assertEquals(LocalDate(2026, 12, 7), TrainingFormat.monday(LocalDate(2026, 12, 13)))
        assertEquals("45 min", TrainingFormat.hoursMinutes(2700).english())
        assertEquals("3 h 20 min", TrainingFormat.hoursMinutes(12_010).english())
        assertEquals("2 h", TrainingFormat.hoursMinutes(7200).english())
        assertEquals("8.5 km", TrainingFormat.distance(8450, UnitSystem.METRIC).english())
        assertEquals("5.3 mi", TrainingFormat.distance(8450, UnitSystem.IMPERIAL).english())
        assertEquals("4:30 /km", TrainingFormat.pace(270, UnitSystem.METRIC).english())
    }

    @Test
    fun anUnknownTotalIsNeverShownAsZero() {
        assertEquals("1 h 20 min", TrainingFormat.volumeTime(Volume(seconds = 4800, meters = 0, complete = false))?.english())
        assertNull(TrainingFormat.volumeTime(Volume(0, 0, complete = false)))
        // Nothing run is a measured 0.
        assertEquals("0 min", TrainingFormat.volumeTime(Volume(0, 0, complete = true))?.english())
    }

    @Test
    fun monthsAreWholeWeeksFromMonday() {
        // February 2027 starts on a Monday and ends on a Sunday; August 2027 spans six weeks.
        assertEquals(
            listOf(LocalDate(2027, 2, 1), LocalDate(2027, 2, 8), LocalDate(2027, 2, 15), LocalDate(2027, 2, 22)),
            TrainingFormat.monthMondays(LocalDate(2027, 2, 14)),
        )
        val august = TrainingFormat.monthMondays(LocalDate(2027, 8, 31))
        assertEquals(6, august.size)
        assertEquals(LocalDate(2027, 7, 26), august.first())
        assertEquals(LocalDate(2027, 8, 30), august.last())
        assertEquals(LocalDate(2027, 2, 28), TrainingFormat.lastOfMonth(LocalDate(2027, 2, 3)))
        assertEquals("December 2026", TrainingFormat.monthTitle(LocalDate(2026, 12, 13)).english())
    }

    @Test
    fun aDayOfTheMonthShowsAndSaysWhatIsOnIt() {
        val today = LocalDate(2026, 12, 9)
        val done = workout("d", today, ScheduledWorkoutStatus.COMPLETED).copy(completedActivityId = "a1")
        val day = CalendarDay(
            today,
            listOf(done, workout("p", today)),
            listOf(aRun("a1", "2026-12-09T06:00:00Z"), aRun("a2", "2026-12-09T17:00:00Z")),
            restDay = false,
        )
        val matched = setOf("a1")
        assertEquals(DayState.TODAY, monthState(day, today, UnitSystem.METRIC), "one run is still to come")
        assertEquals(DayState.DONE, monthState(day.copy(workouts = listOf(done)), today, UnitSystem.METRIC))
        assertEquals("Wed 9 Dec, today: Easy run, done. Easy run, planned. Run a2", dayDescription(today, day, today, matched).english())

        val missed = CalendarDay(LocalDate(2026, 12, 8), listOf(workout("m", LocalDate(2026, 12, 8))), emptyList(), restDay = false)
        assertEquals(DayState.MISSED, monthState(missed, today, UnitSystem.METRIC))
        assertEquals(DayState.DONE, monthState(missed.copy(activities = listOf(aRun("a3", "2026-12-08T06:00:00Z"))), today, UnitSystem.METRIC))
        assertEquals(
            DayState.OTHER,
            monthState(CalendarDay(missed.date, emptyList(), listOf(aRun("s", "2026-12-08T06:00:00Z", Sport.STRENGTH)), restDay = false), today, UnitSystem.METRIC),
        )
        val rest = CalendarDay(LocalDate(2026, 12, 10), emptyList(), emptyList(), restDay = true)
        assertNull(monthState(rest, today, UnitSystem.METRIC))
        assertNull(monthState(null, today, UnitSystem.METRIC))
        assertEquals("Thu 10 Dec: Rest day", dayDescription(rest.date, rest, today, emptySet()).english())
        assertEquals("Sat 2 Jan 2027", dayDescription(LocalDate(2027, 1, 2), null, today, emptySet()).english())
    }

    @Test
    fun aWeekOfTheMonthIsDoneAgainstPlannedOrOnlyPlannedAhead() {
        val today = LocalDate(2026, 12, 9)
        val thisWeek = LocalDate(2026, 12, 7)
        val nextWeek = LocalDate(2026, 12, 14)
        fun line(week: CalendarWeek?, monday: LocalDate) = weekLine(week, monday, today, UnitSystem.METRIC).english()
        val planned = week(thisWeek, workout("a", LocalDate(2026, 12, 9))).copy(planned = Volume(12_000, 38_000, true))
        assertEquals("0 of 38 km", line(planned, thisWeek))
        assertEquals("23 of 38 km", line(planned.copy(actual = Volume(7_000, 22_900, true)), thisWeek))
        assertEquals("38 km planned", line(planned.copy(startsOn = nextWeek), nextWeek))
        // Without paces the plan's distance isn't known: its time is.
        val byTime = planned.copy(planned = Volume(12_000, 0, complete = false))
        assertEquals("0 min of 3 h 20 min", line(byTime, thisWeek))
        assertEquals("3 h 20 min planned", line(byTime, nextWeek))
        assertEquals("Nothing planned", line(week(nextWeek), nextWeek))
        assertEquals("No running", line(week(LocalDate(2026, 11, 30)), LocalDate(2026, 11, 30)))
        assertEquals("8.4 km", line(week(LocalDate(2026, 11, 30)).copy(actual = Volume(2_700, 8_400, true)), LocalDate(2026, 11, 30)))
        assertEquals("Not saved here", line(null, nextWeek))
    }

    @Test
    fun aPlannedWorkoutFromAnEarlierDayWasMissed() {
        val today = LocalDate(2026, 12, 9)
        assertEquals(WorkoutState.MISSED, TrainingFormat.state(workout("a", LocalDate(2026, 12, 8)), today))
        assertEquals(WorkoutState.PLANNED, TrainingFormat.state(workout("a", today), today))
        assertEquals(WorkoutState.SKIPPED, TrainingFormat.state(workout("a", today, ScheduledWorkoutStatus.SKIPPED), today))
        assertEquals(WorkoutState.DONE, TrainingFormat.state(workout("a", LocalDate(2026, 12, 1), ScheduledWorkoutStatus.COMPLETED), today))
    }

    @Test
    fun aPlannedWorkoutShowsItsEstimateAndADoneOneWhatWasMeasured() {
        assertEquals("5.4 km, about 30 min", workoutLine(workout("a", LocalDate(2026, 12, 9)), UnitSystem.METRIC).english())
        val named = workout("b", LocalDate(2026, 12, 9)).let { it.copy(definition = it.definition.copy(name = "Hill reps")) }
        assertEquals("Easy, 5.4 km, about 30 min", workoutLine(named, UnitSystem.METRIC).english())
        val done = workout("a", LocalDate(2026, 12, 9), ScheduledWorkoutStatus.COMPLETED)
            .copy(compliance = ComplianceSummaryDto(StepAlignment.LAPS, 10, 9, 87, 2340.0, 7300.0))
        assertEquals("7.3 km in 39:00", workoutLine(done, UnitSystem.METRIC).english())
    }
}

internal fun workout(id: String, on: LocalDate, status: ScheduledWorkoutStatus = ScheduledWorkoutStatus.PLANNED) = PlannedWorkout(
    id = id,
    planId = "plan",
    scheduledOn = on,
    kind = ScheduledWorkoutKind.WORKOUT,
    role = WorkoutRole.EASY,
    definition = WorkoutDefinition(sport = Sport.RUNNING, name = "Easy run", steps = listOf(WorkoutStep.Single(StepIntent.ACTIVE, StepDuration.Time(1800)))),
    estimate = WorkoutEstimate(1800, 5400, 40, emptySet()),
    status = status,
    completedActivityId = null,
    matchedBy = null,
    compliance = null,
    suggestedActivityId = null,
    version = 1,
)

internal fun week(monday: LocalDate, vararg workouts: PlannedWorkout, activities: List<ActivitySummary> = emptyList()) = CalendarWeek(
    startsOn = monday,
    planId = "plan",
    phase = null,
    planned = Volume(workouts.sumOf { it.estimate.durationSeconds ?: 0 }, 0, true),
    actual = Volume(0, 0, true),
    days = (0 until 7).map { i ->
        val date = monday.plus(DatePeriod(days = i))
        CalendarDay(date, workouts.filter { it.scheduledOn == date }, activities.filter { i == 0 }, restDay = false)
    },
)

internal fun aRun(id: String, startAt: String, sport: Sport = Sport.RUNNING) = ActivitySummary(
    id = id, sport = sport, subSport = null, name = "Run $id", startAt = Instant.parse(startAt), utcOffsetS = 3600,
    elapsedS = 1900.0, movingS = 1850.0, distanceM = 5600.0, avgSpeedMps = 3.0, avgHr = 150, totalAscentM = null,
    trainingLoad = null, polyline = null,
)

internal val planSummary = PlanSummary(
    id = "plan", status = PlanStatus.ACTIVE, goal = TrainingGoal.TEN_K, raceDate = LocalDate(2027, 3, 14), targetTimeSeconds = null,
    goalPaceSecondsPerKm = null, startDate = LocalDate(2026, 12, 7), endDate = LocalDate(2027, 3, 14), pausedOn = null, version = 1,
)

/** Wednesday 9 December 2026, 10:00 UTC. */
private object FixedClock : Clock {
    override fun now() = Instant.parse("2026-12-09T10:00:00Z")
}

internal class FakeProfiles(restDays: Set<Int> = emptySet(), units: UnitSystem = UnitSystem.METRIC) : ProfileRepository {
    val cache = MutableStateFlow<Profile?>(
        Profile(
            userId = "u1", email = "a@b.c", displayName = "Ada", timezone = "Europe/Belgrade", unitSystem = units,
            birthDate = null, sex = Sex.UNSPECIFIED, heightCm = null, weightKg = null, maxHr = null, maxHrSource = null,
            restingHr = null, restingHrSource = null, preferredRestDays = restDays, version = 1,
            updatedAt = Instant.parse("2026-12-01T00:00:00Z"),
        ),
    )
    override fun observe(): Flow<Profile?> = cache
    override suspend fun refresh(): Outcome<Profile> = Outcome.Success(cache.value!!)
    override suspend fun update(draft: ProfileDraft, expectedVersion: Long): Outcome<Profile> = error("unused")
}

internal class FakeIntegrations : IntegrationRepository {
    var result: Outcome<IntegrationDto> = Outcome.Success(
        IntegrationDto(
            IntegrationProvider.GARMIN, configured = true, status = IntegrationStatus.CONNECTED,
            capabilities = IntegrationCapabilitiesDto(activityImport = false, workoutPublish = false),
        ),
    )
    override suspend fun garmin() = result
    override suspend fun startGarminConnect(): Outcome<String> = error("unused")
    override suspend fun setGarminKey(apiKey: String): Outcome<IntegrationDto> = error("unused")
    override suspend fun disconnectGarmin(): Outcome<Unit> = error("unused")
}

internal class FakeActivities(vararg runs: ActivitySummary) : ActivityRepository {
    val cache = MutableStateFlow(runs.toList())
    var syncs = 0
    var garminChecks = 0
    var newFromGarmin = false
    var newFromSync = 0
    override suspend fun fetchFromGarmin(): Boolean {
        garminChecks++
        return newFromGarmin
    }
    override fun observe(sport: Sport?): Flow<List<ActivitySummary>> = cache.map { l -> l.filter { sport == null || it.sport == sport } }
    override fun observeSports(): Flow<Set<Sport>> = cache.map { l -> l.map { it.sport }.toSet() }
    override suspend fun sync(): Outcome<Int> {
        syncs++
        return Outcome.Success(newFromSync)
    }
    override suspend fun import(fileName: String, bytes: ByteArray): Outcome<ImportSummary> = error("unused")
    override suspend fun cachedSummary(id: String) = cache.value.firstOrNull { it.id == id }
    override suspend fun cachedDetail(id: String): ActivityDetailBundle? = null
    override suspend fun refreshDetail(id: String): Outcome<ActivityDetailBundle> = error("unused")
}

internal open class FakeTraining : TrainingRepository {
    val saved = mutableMapOf<LocalDate, CalendarWeek>()
    var server: (LocalDate, LocalDate) -> Outcome<CalendarSnapshot> = { _, _ -> Outcome.Failure(AppError.Network) }
    val fetches = mutableListOf<Pair<LocalDate, LocalDate>>()
    val calls = mutableListOf<String>()
    var workout: PlannedWorkout? = null
    var onWorkoutCall: (String) -> Outcome<PlannedWorkout> = { Outcome.Success(workout!!) }
    var comparison: Outcome<WorkoutComparison> = Outcome.Failure(AppError.Network)
    var plan: Outcome<Plan> = Outcome.Failure(AppError.Network)
    var draft: Outcome<Plan> = Outcome.Failure(AppError.Network)
    val drafts = mutableListOf<PlanDraftInput>()

    override suspend fun cachedCalendar(from: LocalDate, to: LocalDate): CalendarSnapshot? {
        val weeks = saved.values.filter { it.startsOn >= TrainingFormat.monday(from) && it.startsOn <= TrainingFormat.monday(to) }.sortedBy { it.startsOn }
        return weeks.takeIf { it.isNotEmpty() }?.let { CalendarSnapshot(null, planSummary, it, Instant.parse("2026-12-08T00:00:00Z")) }
    }
    override suspend fun refreshCalendar(from: LocalDate, to: LocalDate): Outcome<CalendarSnapshot> {
        fetches += from to to
        return server(from, to)
    }
    override suspend fun cachedWorkout(id: String) = workout
    override suspend fun workout(id: String) = call("get")
    override suspend fun skip(id: String) = call("skip")
    override suspend fun unskip(id: String) = call("unskip")
    override suspend fun setFeeling(id: String, feeling: RunFeeling) = call("feel $id $feeling")
    val reshaped = mutableListOf<ReshapePlanRequest>()
    override suspend fun reshape(id: String, change: ReshapePlanRequest) = plan.also { reshaped += change }
    override suspend fun move(id: String, to: LocalDate, expectedVersion: Long) = call("move $to v$expectedVersion")
    val sent = mutableListOf<WorkoutDefinition>()
    override suspend fun create(on: LocalDate, definition: WorkoutDefinition, requestKey: String): Outcome<PlannedWorkout> {
        sent += definition
        return call("create $on $requestKey")
    }
    override suspend fun edit(id: String, definition: WorkoutDefinition, expectedVersion: Long): Outcome<PlannedWorkout> {
        sent += definition
        return call("edit v$expectedVersion")
    }
    override suspend fun delete(id: String): Outcome<Unit> {
        calls += "delete"
        return Outcome.Success(Unit)
    }
    override suspend fun match(id: String, activityId: String) = call("match $activityId")
    override suspend fun unmatch(id: String) = call("unmatch")
    var watchFile: Outcome<LocalFile> = Outcome.Failure(AppError.Network)
    override suspend fun watchFile(workout: PlannedWorkout) = watchFile.also { calls += "watchFile ${workout.id}" }
    override suspend fun decline(id: String, activityId: String) = call("decline $activityId")
    override suspend fun cachedComparison(id: String): WorkoutComparison? = null
    override suspend fun comparison(id: String): Outcome<WorkoutComparison> {
        calls += "comparison"
        return comparison
    }
    var allPlans = listOf(planSummary)
    override suspend fun plans(): Outcome<List<PlanSummary>> = Outcome.Success(allPlans)
    override suspend fun plan(id: String) = plan.also { calls += "plan" }
    override suspend fun createDraft(input: PlanDraftInput): Outcome<Plan> {
        drafts += input
        return draft
    }
    var news: Outcome<PlanNews> = Outcome.Success(PlanNews())
    var length: Outcome<PlanLengthDto> = Outcome.Failure(AppError.Network)
    val lengths = mutableListOf<Pair<TrainingGoal, Int?>>()
    var zones: Outcome<RunningZonesDto> = Outcome.Failure(AppError.Network)
    override suspend fun runningZones() = zones
    override suspend fun planLength(goal: TrainingGoal, targetTimeSeconds: Int?) = length.also { lengths += goal to targetTimeSeconds }
    override suspend fun planNews() = news.also { calls += "news" }
    override suspend fun answerAdvice(id: String, accept: Boolean): Outcome<PlanNews> {
        calls += "answer $id $accept"
        return news
    }
    override suspend fun startBreak(reason: BreakReason, from: LocalDate, to: LocalDate): Outcome<PlanBreakDto> {
        calls += "break $reason $from $to"
        return Outcome.Success(PlanBreakDto("b", reason, from, to))
    }
    override suspend fun endBreak(id: String): Outcome<Unit> {
        calls += "endBreak $id"
        return Outcome.Success(Unit)
    }
    override suspend fun approve(id: String) = plan.also { calls += "approve" }
    override suspend fun pause(id: String) = plan.also { calls += "pause" }
    override suspend fun resume(id: String) = plan.also { calls += "resume" }
    override suspend fun setStrength(id: String, perWeek: Int) = plan.also { calls += "strength $perWeek" }
    var deleting: Outcome<Unit> = Outcome.Success(Unit)
    override suspend fun deletePast(id: String): Outcome<Unit> {
        calls += "deletePast $id"
        if (deleting is Outcome.Success) allPlans = allPlans.filter { it.id != id }
        return deleting
    }
    override suspend fun stop(id: String): Outcome<Unit> {
        calls += "stop"
        return Outcome.Success(Unit)
    }

    private fun call(name: String): Outcome<PlannedWorkout> {
        calls += name
        return onWorkoutCall(name)
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class CalendarViewModelTest {
    @BeforeTest
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private val thisMonday = LocalDate(2026, 12, 7)

    private fun snapshot(from: LocalDate, to: LocalDate, plan: PlanSummary? = planSummary): Outcome<CalendarSnapshot> {
        val weeks = generateSequence(TrainingFormat.monday(from)) { it.plus(DatePeriod(days = 7)) }
            .takeWhile { it <= to }
            .map { week(it, workout("w-$it", it.plus(DatePeriod(days = 2)))) }
            .toList()
        return Outcome.Success(CalendarSnapshot(LocalDate(2026, 12, 9), plan, weeks, FixedClock.now()))
    }

    @Test
    fun theSavedWeekShowsAtOnceAndTheFetchBringsTheWeeksAroundIt() = runTest {
        val training = FakeTraining()
        training.saved[thisMonday] = week(thisMonday, workout("saved", LocalDate(2026, 12, 8)))
        val vm = CalendarViewModel(training, FakeProfiles(), FixedClock)

        val first = vm.state.value
        assertTrue(first.loaded)
        assertEquals(thisMonday, first.weekStart)
        assertEquals(listOf("saved"), first.week?.days?.flatMap { d -> d.workouts.map { it.id } })
        assertEquals("plan", first.currentPlan?.id)
        assertTrue(training.fetches.isEmpty(), "the screen asks for the fetch when it appears")

        training.server = { from, to -> snapshot(from, to, plan = null) }
        vm.refresh()
        assertEquals(listOf(LocalDate(2026, 11, 23) to LocalDate(2027, 1, 24)), training.fetches)
        val s = vm.state.value
        assertFalse(s.refreshing)
        assertEquals(LocalDate(2026, 12, 9), s.today)
        assertNull(s.currentPlan, "the server says there is no plan any more")
        assertTrue(s.withoutPlan)
        assertEquals(listOf("2026-12-09", "2026-12-16", "2026-12-23"), s.coming.map { it.date.toString() }.take(3))
        assertEquals(listOf("w-2026-12-07"), s.week?.days?.flatMap { d -> d.workouts.map { it.id } })
        assertTrue(s.isThisWeek)

        // Fetched with the week on screen: paging to it costs nothing.
        vm.nextWeek()
        assertEquals(LocalDate(2026, 12, 14), vm.state.value.weekStart)
        assertEquals(1, training.fetches.size)
        assertFalse(vm.state.value.isThisWeek)

        // Past the fetched weeks: fetched around the new one, which also covers the week after.
        repeat(6) { vm.nextWeek() }
        assertEquals(LocalDate(2027, 1, 25), vm.state.value.weekStart)
        assertEquals(LocalDate(2027, 1, 11) to LocalDate(2027, 3, 28), training.fetches.last(), "without a plan, your own workouts further ahead")
        vm.nextWeek()
        assertEquals(2, training.fetches.size)

        vm.thisWeek()
        assertEquals(thisMonday, vm.state.value.weekStart)
    }

    @Test
    fun aPlanThatStartsLaterOpensOnItsFirstWeek() = runTest {
        val training = FakeTraining()
        val later = planSummary.copy(id = "later", startDate = LocalDate(2027, 1, 1))
        training.server = { from, to -> snapshot(from, to, plan = later) }
        val vm = CalendarViewModel(training, FakeProfiles(), FixedClock)
        vm.refresh()

        val s = vm.state.value
        assertEquals(LocalDate(2026, 12, 28), s.weekStart)
        assertTrue(s.isCurrent)
        assertEquals(2, training.fetches.size, "the weeks up its road are further ahead than the first fetch")
        assertEquals(4, upTheRoad(s).size)
        assertTrue(s.week != null)
        val empty = CalendarDay(LocalDate(2026, 12, 31), restDay = false, workouts = emptyList(), activities = emptyList())
        assertTrue(empty.beforeStart(later))
        assertFalse(empty.copy(date = LocalDate(2027, 1, 1)).beforeStart(later))

        // A look at this week stays there when it is fetched again, and the way back is the plan's start.
        vm.thisWeek()
        vm.refresh()
        assertEquals(thisMonday, vm.state.value.weekStart)
        assertFalse(vm.state.value.isCurrent)
        vm.current()
        assertEquals(LocalDate(2026, 12, 28), vm.state.value.weekStart)
        vm.setMode(CalendarMode.MONTH)
        assertEquals(LocalDate(2027, 1, 1), vm.state.value.month)
        vm.setMode(CalendarMode.WEEK)
        assertEquals(LocalDate(2026, 12, 28), vm.state.value.weekStart)
    }

    @Test
    fun aMonthFetchesItsWeeksAndADayOpensItsWeek() = runTest {
        val training = FakeTraining()
        training.server = { from, to -> snapshot(from, to) }
        val vm = CalendarViewModel(training, FakeProfiles(), FixedClock)
        vm.refresh()

        // The month holding most of the week on screen, which came with that week.
        vm.setMode(CalendarMode.MONTH)
        val s = vm.state.value
        assertEquals(CalendarMode.MONTH, s.mode)
        assertEquals(LocalDate(2026, 12, 1), s.month)
        assertEquals(LocalDate(2026, 11, 30), s.monthMondays.first())
        assertEquals(LocalDate(2026, 12, 28), s.monthMondays.last())
        assertTrue(s.isCurrent)
        assertEquals(1, training.fetches.size)

        // Another one, with a week either side of its grid.
        vm.next()
        assertEquals(LocalDate(2027, 1, 1), vm.state.value.month)
        assertEquals(LocalDate(2026, 12, 21) to LocalDate(2027, 2, 7), training.fetches.last())
        assertFalse(vm.state.value.isCurrent)

        // Back to a month already fetched: nothing to fetch.
        val fetches = training.fetches.size
        vm.previous()
        assertEquals(LocalDate(2026, 12, 1), vm.state.value.month)
        assertEquals(fetches, training.fetches.size)

        // A day opens its week.
        vm.openDay(LocalDate(2026, 12, 16))
        assertEquals(CalendarMode.WEEK, vm.state.value.mode)
        assertEquals(LocalDate(2026, 12, 14), vm.state.value.weekStart)
        assertEquals(fetches, training.fetches.size)

        // A week across two months opens the month holding most of it; this month's week view opens on this week.
        vm.showWeek(LocalDate(2026, 11, 30))
        vm.setMode(CalendarMode.MONTH)
        assertEquals(LocalDate(2026, 12, 1), vm.state.value.month)
        vm.setMode(CalendarMode.WEEK)
        assertEquals(LocalDate(2026, 12, 7), vm.state.value.weekStart)

        // Another month's week view opens on its first week; Today in a month goes to this month.
        vm.showMonth(LocalDate(2027, 2, 10))
        vm.setMode(CalendarMode.WEEK)
        assertEquals(LocalDate(2027, 2, 1), vm.state.value.weekStart)
        vm.setMode(CalendarMode.MONTH)
        vm.current()
        assertEquals(LocalDate(2026, 12, 1), vm.state.value.month)
    }

    @Test
    fun aStoppedPlanTakesItsWeekWithIt() = runTest {
        val training = FakeTraining()
        training.server = { from, to -> snapshot(from, to) }
        val vm = CalendarViewModel(training, FakeProfiles(), FixedClock)
        vm.refresh()
        assertFalse(vm.state.value.withoutPlan)
        vm.nextWeek()
        vm.setMode(CalendarMode.MONTH)
        training.server = { from, to -> snapshot(from, to, plan = null) }
        vm.refresh()
        assertTrue(vm.state.value.withoutPlan)
        assertEquals(CalendarMode.WEEK, vm.state.value.mode)
        assertTrue(vm.state.value.isThisWeek)
    }

    @Test
    fun offlineKeepsTheSavedWeeksAndSaysSo() = runTest {
        val training = FakeTraining()
        training.saved[thisMonday] = week(thisMonday, workout("saved", LocalDate(2026, 12, 8)))
        val vm = CalendarViewModel(training, FakeProfiles(), FixedClock)
        vm.refresh()
        val s = vm.state.value
        assertEquals(CalendarViewModel.OFFLINE, s.message)
        assertTrue(s.messageIsError)
        assertNotNull(s.week)

        // A week never opened has nothing to show.
        vm.previousWeek()
        assertNull(vm.state.value.week)
        assertFalse(vm.state.value.refreshing)

        // Back online: the error goes.
        training.server = { from, to -> snapshot(from, to) }
        vm.refresh()
        assertNull(vm.state.value.message)
        assertNotNull(vm.state.value.week)
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class WorkoutViewModelTest {
    @BeforeTest
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private val wed = LocalDate(2026, 12, 9)

    private fun comparison() = WorkoutComparison(
        workoutId = "w", activityId = "near", matchedBy = MatchMethod.MANUAL, matchedAt = FixedClock.now(),
        summary = ComplianceSummaryDto(StepAlignment.WHOLE, 1, 1, 95, 1850.0, 5600.0), steps = emptyList(), repeats = emptyList(), notes = emptyList(),
    )

    @Test
    fun aSuggestedRunCanBeMatchedAndThenCompared() = runTest {
        val training = FakeTraining()
        training.workout = workout("w", wed).copy(suggestedActivityId = "near")
        training.comparison = Outcome.Success(comparison())
        val activities = FakeActivities(aRun("near", "2026-12-09T06:00:00Z"))
        val vm = WorkoutViewModel("w", training, activities, FakeProfiles(), FixedClock)

        assertEquals("near", vm.state.value.suggested?.id)
        assertEquals(listOf("get"), training.calls)

        training.onWorkoutCall = { name ->
            assertEquals("match near", name)
            Outcome.Success(workout("w", wed, ScheduledWorkoutStatus.COMPLETED).copy(completedActivityId = "near", matchedBy = MatchMethod.MANUAL))
        }
        vm.matchSuggested()
        val s = vm.state.value
        assertEquals(ScheduledWorkoutStatus.COMPLETED, s.workout?.status)
        assertNull(s.suggested)
        assertEquals("near", s.matched?.id)
        assertEquals(95, s.comparison?.summary?.inTargetPercent)
        assertFalse(s.messageIsError)
        assertEquals(listOf("get", "match near", "comparison"), training.calls)
    }

    @Test
    fun declineMoveAndConflicts() = runTest {
        val training = FakeTraining()
        training.workout = workout("w", wed).copy(suggestedActivityId = "near")
        val vm = WorkoutViewModel("w", training, FakeActivities(aRun("near", "2026-12-09T06:00:00Z")), FakeProfiles(), FixedClock)

        training.onWorkoutCall = { Outcome.Success(workout("w", wed)) }
        vm.declineSuggested()
        assertEquals("decline near", training.calls.last())
        assertNull(vm.state.value.suggested)

        // Changed on another device: the error shows and the workout is fetched again.
        training.onWorkoutCall = { name ->
            if (name.startsWith("move")) Outcome.Failure(AppError.Conflict("Changed elsewhere")) else Outcome.Success(workout("w", wed))
        }
        vm.move(LocalDate(2026, 12, 11))
        assertEquals(listOf("move 2026-12-11 v1", "get"), training.calls.takeLast(2))
        assertEquals(UiText.Plain("Changed elsewhere"), vm.state.value.message)

        // Moving to the same day sends nothing.
        val before = training.calls.size
        vm.move(wed)
        assertEquals(before, training.calls.size)
    }

    @Test
    fun aWorkoutIsSavedForTheWatchWhereTheUserPicks() = runTest {
        val training = FakeTraining()
        training.workout = workout("w", wed)
        val vm = WorkoutViewModel("w", training, FakeActivities(), FakeProfiles(), FixedClock)

        // Offline: says so, and nothing waits to be saved.
        vm.saveForWatch()
        assertNull(vm.state.value.watchFile)
        assertTrue(vm.state.value.messageIsError)

        training.watchFile = Outcome.Success(LocalFile("/tmp/x.fit", "workout-2026-12-09.fit", "application/vnd.ant.fit"))
        vm.saveForWatch()
        assertEquals("workout-2026-12-09.fit", vm.state.value.watchFile?.name)
        assertNull(vm.state.value.message)
        assertFalse(vm.state.value.busy)
        vm.watchFileHandled(saved = true)
        assertNull(vm.state.value.watchFile)
        assertTrue(vm.state.value.message!!.english().startsWith("Saved: workout-2026-12-09.fit. Connect the watch"))

        // Cancelled: no message.
        vm.dismissMessage()
        vm.saveForWatch()
        vm.watchFileHandled(saved = false)
        assertNull(vm.state.value.message)
        assertNull(vm.state.value.watchFile)
    }

    @Test
    fun runsToPickAreTheSameSportWithinAWeekClosestFirst() = runTest {
        val training = FakeTraining()
        training.workout = workout("w", wed)
        val activities = FakeActivities(
            aRun("far", "2026-12-20T06:00:00Z"),
            aRun("tue", "2026-12-08T06:00:00Z"),
            aRun("ride", "2026-12-09T06:00:00Z", Sport.CYCLING),
            aRun("wed", "2026-12-09T17:00:00Z"),
            aRun("week-before", "2026-12-02T06:00:00Z"),
        )
        val vm = WorkoutViewModel("w", training, activities, FakeProfiles(), FixedClock)
        vm.loadCandidates()
        assertEquals(listOf("wed", "tue", "week-before"), vm.state.value.candidates?.map { it.id })
        assertEquals(1, activities.syncs)
    }

    @Test
    fun howItFeltIsAskedForHardAndLongRunsOfThePlan() = runTest {
        val done = workout("w", wed, ScheduledWorkoutStatus.COMPLETED)
        assertFalse(done.asksFeeling, "an easy run")
        assertTrue(done.copy(role = WorkoutRole.INTERVALS).asksFeeling)
        assertFalse(done.copy(role = WorkoutRole.LONG, planId = null).asksFeeling)
        assertFalse(workout("w", wed).copy(role = WorkoutRole.LONG).asksFeeling, "not run yet")

        val training = FakeTraining()
        training.workout = done.copy(role = WorkoutRole.LONG)
        training.onWorkoutCall = { call -> Outcome.Success(training.workout!!.copy(feeling = RunFeeling.HARD.takeIf { call.startsWith("feel") })) }
        val vm = WorkoutViewModel("w", training, FakeActivities(), FakeProfiles(), FixedClock)
        vm.setFeeling(RunFeeling.HARD)
        assertEquals("feel w HARD", training.calls.last { it.startsWith("feel") })
        assertEquals(RunFeeling.HARD, vm.state.value.workout?.feeling)
    }

    @Test
    fun todayHasWhatIsStillToDoFirstAndARunBeforeStrength() = runTest {
        val monday = LocalDate(2026, 12, 7)
        val squats = workout("squats", wed).let { it.copy(definition = it.definition.copy(sport = Sport.STRENGTH)) }
        val done = workout("done", wed, ScheduledWorkoutStatus.COMPLETED)
        val s = CalendarUiState(today = wed, weekStart = monday, weeks = mapOf(monday to week(monday, done, squats, workout("run", wed))))
        assertEquals(listOf("run", "squats", "done"), s.todays.map { it.id })
        assertEquals("run", s.toDo?.id)
        assertNull(s.copy(weeks = mapOf(monday to week(monday, done))).toDo, "all done")
    }

    @Test
    fun thePlanTabAsksAboutTheLastHardRunForThreeDays() = runTest {
        val monday = LocalDate(2026, 12, 7)
        val hard = workout("hard", LocalDate(2026, 12, 8), ScheduledWorkoutStatus.COMPLETED).copy(role = WorkoutRole.THRESHOLD)
        val s = CalendarUiState(today = wed, weekStart = monday, currentPlan = planSummary, weeks = mapOf(monday to week(monday, workout("easy", wed, ScheduledWorkoutStatus.COMPLETED), hard)))
        assertEquals("hard", s.toFeel?.id)
        assertNull(s.copy(today = LocalDate(2026, 12, 11)).toFeel, "too long ago to say")
        assertNull(s.copy(weeks = mapOf(monday to week(monday, hard.copy(feeling = RunFeeling.RIGHT)))).toFeel, "said")
        assertNull(s.copy(currentPlan = null).toFeel)

        val training = FakeTraining()
        training.server = { _, _ -> Outcome.Success(CalendarSnapshot(wed, planSummary, s.weeks.values.toList(), FixedClock.now())) }
        training.onWorkoutCall = { Outcome.Success(hard.copy(feeling = RunFeeling.EASY)) }
        val vm = CalendarViewModel(training, FakeProfiles(), FixedClock)
        vm.refresh()
        var told = 0
        vm.setFeeling("hard", RunFeeling.EASY) { told++ }
        assertEquals(listOf("feel hard EASY"), training.calls)
        assertNull(vm.state.value.toFeel)
        assertEquals(1, told, "what the plan suggests may be another thing now")
    }

    @Test
    fun deletedHereOrElsewhereIsGone() = runTest {
        val training = FakeTraining()
        training.workout = workout("w", wed)
        training.onWorkoutCall = { Outcome.Failure(AppError.NotFound) }
        val vm = WorkoutViewModel("w", training, FakeActivities(), FakeProfiles(), FixedClock)
        assertTrue(vm.state.value.gone)

        training.onWorkoutCall = { Outcome.Success(workout("w", wed)) }
        val vm2 = WorkoutViewModel("w", training, FakeActivities(), FakeProfiles(), FixedClock)
        assertFalse(vm2.state.value.gone)
        vm2.delete()
        assertTrue(vm2.state.value.gone)
        assertEquals("delete", training.calls.last())
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class PlanViewModelsTest {
    @BeforeTest
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun plan(status: PlanStatus) = Plan(
        summary = planSummary.copy(status = status),
        inputs = PlanInputsDto(
            runDaysPerWeek = 4, restDays = listOf(1, 5), restDaysSource = InputSource.PROFILE, longRunDay = 7,
            currentWeeklySeconds = 10_800, currentWeeklySource = InputSource.ACTIVITIES, longestRecentRunSeconds = 4200,
            longestRecentRunSource = InputSource.ACTIVITIES,
        ),
        warnings = emptyList(),
        weeks = emptyList(),
    )

    @Test
    fun aChangedPlanSaysFromWhen() = runTest {
        val training = FakeTraining()
        training.plan = Outcome.Success(plan(PlanStatus.ACTIVE).let { it.copy(inputs = it.inputs.copy(reshapedFrom = LocalDate(2026, 12, 14))) })
        val vm = PlanViewModel("plan", training, FakeProfiles(), FixedClock)
        vm.reshape(ReshapePlanRequest(runDaysPerWeek = 3))
        assertEquals(listOf(ReshapePlanRequest(runDaysPerWeek = 3)), training.reshaped)
        assertEquals("Changed from 14 December.", vm.state.value.message?.english())
        assertFalse(vm.state.value.messageIsError || vm.state.value.busy)
    }

    @Test
    fun strengthIsAskedForAndShownAtOnce() = runTest {
        val training = FakeTraining()
        training.plan = Outcome.Success(plan(PlanStatus.ACTIVE))
        val vm = PlanViewModel("plan", training, FakeProfiles(), FixedClock)
        vm.setStrength(0)
        assertEquals(listOf("plan"), training.calls, "as it is already")
        vm.setStrength(2)
        assertEquals("strength 2", training.calls.last())
        training.plan = Outcome.Failure(AppError.Network)
        vm.setStrength(1)
        assertTrue(vm.state.value.messageIsError && vm.state.value.strengthAsked == null && !vm.state.value.busy)
    }

    @Test
    fun strengthIsNoRunAndNamesItsExercises() {
        val wed = LocalDate(2026, 12, 9)
        val steps = listOf("Squats", "Split squats, each leg", "Squats").map { WorkoutStep.Single(StepIntent.ACTIVE, StepDuration.Reps(6), notes = it) }
        val strength = workout("s", wed).copy(
            role = null, estimate = WorkoutEstimate(null, 0, null, emptySet()),
            definition = WorkoutDefinition(sport = Sport.STRENGTH, name = "Strength: squats", steps = steps),
        )
        assertEquals("Squats, Split squats", workoutLine(strength, UnitSystem.METRIC).english())
        assertEquals("Strength: squats", WorkoutWords.nameAndSize(strength, UnitSystem.METRIC).english())
        val run = workout("r", wed)
        val both = dayGlance(CalendarDay(wed, listOf(run, strength), emptyList(), false), wed, UnitSystem.METRIC)
        assertEquals(dayGlance(CalendarDay(wed, listOf(run), emptyList(), false), wed, UnitSystem.METRIC), both, "only the run counts")

        val race = wed.plus(DatePeriod(days = 1))
        val plan = plan(PlanStatus.ACTIVE).copy(
            summary = planSummary.copy(raceDate = race),
            weeks = listOf(PlanWeek(0, TrainingFormat.monday(wed), null, Volume(0, 0, true), Volume(0, 0, true), listOf(run, strength))),
        )
        assertEquals(listOf(run), Race.toDo(plan, wed))
        val week = Race.week(plan, race)
        assertEquals(race.minus(DatePeriod(days = 6)) to race, week.first().first to week.last().first)
        assertEquals(listOf(run, strength), week[5].second)
    }

    @Test
    fun aNewPlanStartsWithThePacesYourRunsShowUntilYouPickOthers() = runTest {
        val training = FakeTraining()
        val runs = PlanPacesDto(easySecondsPerKm = 365, tempoSecondsPerKm = 280, intervalSecondsPerKm = 260)
        val zones = listOf(HeartRateZoneDto(2, 150, 165))
        training.zones = Outcome.Success(RunningZonesDto(zones, runs))
        val vm = PlanDraftViewModel(training, FakeProfiles())
        assertEquals(runs, vm.state.value.paces)
        assertTrue(vm.state.value.pacesOn && vm.state.value.pacesFromRuns)
        assertEquals(zones, vm.state.value.zones)
        vm.setPace(PaceKind.EASY, 350)
        assertEquals(runs.copy(easySecondsPerKm = 350), vm.state.value.paces)
        assertFalse(vm.state.value.pacesFromRuns, "yours now")

        training.zones = Outcome.Success(RunningZonesDto(zones))
        val unknown = PlanDraftViewModel(training, FakeProfiles()).state.value
        assertFalse(unknown.pacesOn || unknown.pacesFromRuns, "no recent runs: heart rate, as before")
        assertEquals(zones, unknown.zones)
    }

    @Test
    fun aZonesBeatsAreSaidWhereTheyAreKnown() {
        val zones = listOf(HeartRateZoneDto(2, 150, 165))
        assertEquals("150 to 165 bpm", WorkoutWords.beats(StepTarget.HeartRateZone(2), zones)?.english())
        assertNull(WorkoutWords.beats(StepTarget.HeartRateZone(3), zones))
        assertNull(WorkoutWords.beats(StepTarget.Open, zones))
    }

    @Test
    fun theRaceDayStartsAtWhatYourRunsSayTheTargetTakes() = runTest {
        val training = FakeTraining()
        val today = LocalDate(2026, 12, 22)
        val vm = PlanDraftViewModel(training, FakeProfiles())
        assertEquals(LocalDate(2027, 3, 21), vm.state.value.suggestedRaceDay(today), "offline: twelve whole weeks")
        training.length = Outcome.Success(PlanLengthDto(35, PlanLengthReason.TARGET))
        vm.pickGoal(TrainingGoal.HALF_MARATHON)
        vm.update { it.copy(targetTime = "1:30:00") }
        assertEquals(listOf(TrainingGoal.TEN_K to null, TrainingGoal.HALF_MARATHON to null, TrainingGoal.HALF_MARATHON to 5400), training.lengths)
        assertEquals(LocalDate(2027, 8, 29), vm.state.value.suggestedRaceDay(today))
        vm.update { it.copy(startDate = LocalDate(2027, 1, 4)) }
        assertEquals(LocalDate(2027, 9, 5), vm.state.value.suggestedRaceDay(today), "counted from the first day")
        assertEquals(3, training.lengths.size, "asked again only for another race or target")
        vm.pickGoal(TrainingGoal.GENERAL_FITNESS)
        assertNull(vm.state.value.length)
    }

    @Test
    fun aGoalPickedOnPlanIsAnsweredOnce() = runTest {
        val vm = PlanDraftViewModel(FakeTraining(), FakeProfiles())
        vm.startWith(TrainingGoal.MARATHON)
        assertEquals(PlanStep.NOW to TrainingGoal.MARATHON, vm.state.value.step to vm.state.value.goal)
        assertTrue(vm.back(), "the goal can still be changed")
        vm.pickGoal(TrainingGoal.FIVE_K)
        vm.startWith(TrainingGoal.MARATHON)
        assertEquals(PlanStep.GOAL to TrainingGoal.FIVE_K, vm.state.value.step to vm.state.value.goal, "coming back to the page changes nothing")
    }

    @Test
    fun aFirstFiveKAsksOnlyForItsDaysAndSendsNoPaces() = runTest {
        val training = FakeTraining()
        val vm = PlanDraftViewModel(training, FakeProfiles(restDays = setOf(1, 7)))
        vm.startWith(TrainingGoal.FIRST_FIVE_K)
        assertEquals(PlanStep.WHEN, vm.state.value.step)
        vm.next()
        assertEquals(PlanStep.WEEK, vm.state.value.step)
        assertEquals(PlanStep.WEEK, vm.state.value.steps.last())
        vm.usePaces(true)
        vm.submit()
        val draft = training.drafts.single()
        assertEquals(TrainingGoal.FIRST_FIVE_K, draft.goal)
        assertEquals(3, draft.runDaysPerWeek)
        assertEquals(6, draft.longRunDay, "not on a rest day")
        assertNull(draft.weeks)
        assertNull(draft.paces)
    }

    @Test
    fun theBuilderAsksOneQuestionAtATimeAndChecksEachBeforeMovingOn() = runTest {
        val training = FakeTraining()
        val vm = PlanDraftViewModel(training, FakeProfiles(restDays = setOf(1)))
        assertEquals(setOf(1), vm.state.value.shownRestDays)
        assertEquals(PlanStep.GOAL, vm.state.value.step)
        assertFalse(vm.back(), "back from the first question leaves")

        vm.next()
        assertEquals(PlanStep.NOW, vm.state.value.step)
        vm.next()
        assertEquals(PlanStep.WHEN, vm.state.value.step)
        vm.next()
        assertEquals(PlanStep.WHEN, vm.state.value.step, "a race needs its day")
        assertEquals(setOf("raceDate"), vm.state.value.errors.keys)
        vm.update { it.copy(raceDate = LocalDate(2027, 3, 14)) }
        vm.next()
        assertEquals(PlanStep.WEEK, vm.state.value.step)
        assertTrue(vm.state.value.errors.isEmpty())
        vm.next()
        assertEquals(PlanStep.EFFORT, vm.state.value.step)
        vm.next()
        assertEquals(PlanStep.EXTRAS, vm.state.value.step)
        vm.next()
        assertEquals(PlanStep.PACES, vm.state.value.step)

        // Paces are picked, and they have to make sense together.
        vm.usePaces(true)
        vm.setPace(PaceKind.EASY, 280)
        vm.next()
        assertEquals(PlanStep.PACES, vm.state.value.step)
        assertEquals(setOf("paces"), vm.state.value.errors.keys)
        vm.setPace(PaceKind.EASY, 330)
        vm.next()
        assertEquals(PlanStep.SUMMARY, vm.state.value.step)
        assertTrue(vm.back())
        assertEquals(PlanStep.PACES, vm.state.value.step)
        assertTrue(training.drafts.isEmpty())
    }

    @Test
    fun aMistakeFoundWhenSendingGoesBackToItsQuestion() = runTest {
        val training = FakeTraining()
        val vm = PlanDraftViewModel(training, FakeProfiles())
        vm.goTo(PlanStep.SUMMARY)
        vm.update { it.copy(targetTime = "1:75") }
        vm.submit()
        assertEquals(setOf("raceDate", "targetTimeSeconds"), vm.state.value.errors.keys)
        assertEquals(PlanStep.WHEN, vm.state.value.step)
        assertTrue(training.drafts.isEmpty())
    }

    @Test
    fun aDraftSendsOnlyWhatWasPickedAndOpensWhenCreated() = runTest {
        val training = FakeTraining()
        training.draft = Outcome.Success(plan(PlanStatus.DRAFT))
        val vm = PlanDraftViewModel(training, FakeProfiles(restDays = setOf(1)))
        vm.update { it.copy(raceDate = LocalDate(2027, 3, 14), targetTime = "45:00") }
        vm.usePaces(true)
        vm.setPace(PaceKind.TEMPO, 285)
        vm.submit()
        val sent = training.drafts.single()
        assertEquals(TrainingGoal.TEN_K, sent.goal)
        assertEquals(2700, sent.targetTimeSeconds)
        assertEquals(PlanPacesDto(easySecondsPerKm = 360, tempoSecondsPerKm = 285, intervalSecondsPerKm = 270), sent.paces)
        assertNull(sent.restDays, "untouched rest days are the profile's: left to the server")
        assertNull(sent.currentWeeklySeconds)
        assertNull(sent.weeks)
        assertEquals("plan", vm.state.value.createdPlanId)

        vm.opened()
        vm.toggleRestDay(5)
        assertEquals(PlanWishesDto(), sent.wishes, "nothing wished for")
        vm.usePaces(false)
        vm.update { it.copy(goal = TrainingGoal.GENERAL_FITNESS, weeklyMinutes = "180") }
        vm.submit()
        val second = training.drafts.last()
        assertEquals(setOf(1, 5), second.restDays)
        assertNull(second.raceDate)
        assertNull(second.targetTimeSeconds)
        assertNull(second.paces, "heart rate: no paces")
        assertEquals(12, second.weeks)
        assertEquals(10_800, second.currentWeeklySeconds)
    }

    @Test
    fun onlyGarminsOwnTimesAreKnownNothingIsPredicted() = runTest {
        val progress = object : ProgressRepository {
            override suspend fun cached(weeks: Int) = error("unused")
            override suspend fun progress(weeks: Int): Outcome<ProgressDto> = Outcome.Success(
                ProgressDto(
                    asOf = LocalDate(2026, 12, 9), weeks = emptyList(), consistency = ConsistencyDto(0, 0, 0, 0), load = emptyList(), vo2max = emptyList(),
                    // An older server's own estimate: not used.
                    predictions = listOf(PredictionDto(5_000.0, 1290), PredictionDto(21_097.5, 6050)),
                    garminPredictions = listOf(GarminPredictionDto(10_000.0, 2730, LocalDate(2026, 12, 8))),
                    records = emptyList(),
                ),
            )
        }
        val vm = PlanDraftViewModel(FakeTraining(), FakeProfiles(), progress)
        assertEquals(mapOf(10_000 to 2730), vm.state.value.garminTimes)
        assertFalse(vm.state.value.pacesOn, "heart rate until paces are picked")
    }

    @Test
    fun theServersFieldErrorsShowOnTheirFields() = runTest {
        val training = FakeTraining()
        training.draft = Outcome.Failure(AppError.Validation(mapOf("longRunDay" to "The long run day is one of your rest days"), "Check the plan"))
        val vm = PlanDraftViewModel(training, FakeProfiles())
        vm.update { it.copy(raceDate = LocalDate(2027, 3, 14)) }
        vm.goTo(PlanStep.SUMMARY)
        vm.submit()
        assertEquals(UiText.Plain("The long run day is one of your rest days"), vm.state.value.errors["longRunDay"])
        assertEquals(PlanStep.WEEK, vm.state.value.step, "back to the question it is about")
        assertEquals(UiText.Plain("Check the plan"), vm.state.value.message)
        assertNull(vm.state.value.createdPlanId)
    }

    @Test
    fun discardingADraftLeavesNothingAndStoppingAPlanReloadsIt() = runTest {
        val training = FakeTraining()
        training.plan = Outcome.Success(plan(PlanStatus.DRAFT))
        val draft = PlanViewModel("plan", training, FakeProfiles(), FixedClock)
        assertEquals(PlanStatus.DRAFT, draft.state.value.plan?.summary?.status)
        draft.stop()
        assertTrue(draft.state.value.gone)

        training.plan = Outcome.Success(plan(PlanStatus.ACTIVE))
        val active = PlanViewModel("plan", training, FakeProfiles(), FixedClock)
        training.calls.clear()
        active.stop()
        assertFalse(active.state.value.gone)
        assertEquals(listOf("stop", "plan"), training.calls)
        assertFalse(active.state.value.messageIsError)

        active.pause()
        assertEquals("pause", training.calls.last())
        assertEquals(uiText(Res.string.plan_paused), active.state.value.message)
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class WorkoutEditorTest {
    @BeforeTest
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private val fri = LocalDate(2026, 12, 11)

    private fun created(on: LocalDate) = workout("new", on).copy(planId = null)

    @Test
    fun aNewWorkoutIsBuiltFromTheFormAndSentOnce() = runTest {
        val training = FakeTraining()
        training.onWorkoutCall = { Outcome.Success(created(fri)) }
        val vm = WorkoutEditorViewModel(null, fri, training, FakeProfiles(), FixedClock, requestKey = "k1")
        val form = assertNotNull(vm.state.value.form)
        assertEquals(fri, form.date)
        assertTrue(vm.state.value.isNew)

        vm.update { it.copy(name = "Hill reps") }
        vm.addRepeat()
        val repeat = vm.state.value.form!!.blocks[1] as BlockDraft.Repeat
        vm.setRepeatCount(repeat.key, "6x")
        vm.updateStep(repeat.steps[0].key) {
            it.copy(durationKind = DurationKind.DISTANCE, duration = "0,2", targetKind = TargetKind.PACE, pace = "4:00", tolerance = "5")
        }
        assertNotNull(vm.state.value.preview, "a valid form previews the workout")

        vm.save()
        assertEquals(listOf("create 2026-12-11 k1"), training.calls)
        val sent = training.sent.single()
        assertEquals("Hill reps", sent.name)
        assertEquals(WorkoutStep.Single(StepIntent.ACTIVE, StepDuration.Time(1800)), sent.steps[0])
        val sentRepeat = sent.steps[1] as WorkoutStep.Repeat
        assertEquals(6, sentRepeat.count)
        assertEquals(
            WorkoutStep.Single(StepIntent.ACTIVE, StepDuration.Distance(200), StepTarget.Pace(240, 5)),
            sentRepeat.steps[0],
        )
        assertEquals(WorkoutStep.Single(StepIntent.RECOVERY, StepDuration.Time(120)), sentRepeat.steps[1])
        assertEquals("new", vm.state.value.savedId)
    }

    @Test
    fun stepsMoveInsideTheirRepeatAndTheNameFollowsUntilItIsYours() = runTest {
        val vm = WorkoutEditorViewModel(null, fri, FakeTraining(), FakeProfiles(), FixedClock, requestKey = "k1")
        vm.addRepeat()
        fun repeat() = vm.state.value.form!!.blocks[1] as BlockDraft.Repeat
        val (first, second) = repeat().steps.map { it.key }
        vm.move(first, 1)
        assertEquals(listOf(second, first), repeat().steps.map { it.key })
        vm.move(first, 1)
        assertEquals(listOf(second, first), repeat().steps.map { it.key }, "already last")
        vm.move(repeat().key, -1)
        assertTrue(vm.state.value.form!!.blocks[0] is BlockDraft.Repeat)

        vm.suggestName("4 × 400 m")
        assertEquals("4 × 400 m", vm.state.value.form?.name)
        vm.rename("Track night", "")
        vm.suggestName("5 × 400 m")
        assertEquals("Track night", vm.state.value.form?.name)
        vm.rename("", "")
        vm.suggestName("5 × 400 m")
        assertEquals("5 × 400 m", vm.state.value.form?.name)
    }

    @Test
    fun valuesThatCantBeReadAndBrokenRulesShowOnTheirSteps() = runTest {
        val training = FakeTraining()
        val vm = WorkoutEditorViewModel(null, fri, training, FakeProfiles(), FixedClock)
        val first = (vm.state.value.form!!.blocks[0] as BlockDraft.Step).key
        vm.updateStep(first) { it.copy(duration = "ten") }
        vm.addStep()
        val second = (vm.state.value.form!!.blocks[1] as BlockDraft.Step).key
        vm.updateStep(second) { it.copy(targetKind = TargetKind.PACE, pace = "fast", tolerance = "5") }
        vm.save()

        val errors = vm.state.value.errors
        assertEquals(setOf("steps[0].duration.seconds", "steps[1].target.secondsPerKm", "name"), errors.keys)
        assertTrue(training.calls.isEmpty())
        assertEquals(listOf(errors.getValue("steps[1].target.secondsPerKm")), errorsUnder(errors, "steps[1]"))

        // Once a save has been tried, errors follow every change.
        vm.update { it.copy(name = "Tempo") }
        vm.updateStep(first) { it.copy(duration = "15") }
        vm.updateStep(second) { it.copy(pace = "4:10") }
        assertTrue(vm.state.value.errors.isEmpty())

        // The server's errors land on the same steps.
        training.onWorkoutCall = {
            Outcome.Failure(AppError.Validation(mapOf("definition.steps[1].target.secondsPerKm" to "Too fast to be real"), "Check the workout"))
        }
        vm.save()
        assertEquals(mapOf("steps[1].target.secondsPerKm" to UiText.Plain("Too fast to be real")), vm.state.value.errors)
        assertEquals(UiText.Plain("Check the workout"), vm.state.value.message)
        assertFalse(vm.state.value.busy)
    }

    @Test
    fun anEditKeepsWhatWasNotChangedExactly() = runTest {
        val definition = WorkoutDefinition(
            sport = Sport.RUNNING,
            name = "800s",
            steps = listOf(
                WorkoutStep.Single(StepIntent.WARMUP, StepDuration.Distance(805)),
                WorkoutStep.Repeat(
                    6,
                    listOf(
                        WorkoutStep.Single(StepIntent.ACTIVE, StepDuration.Distance(800), StepTarget.Pace(262, 3)),
                        WorkoutStep.Single(StepIntent.RECOVERY, StepDuration.Time(90), StepTarget.HeartRateZone(1)),
                    ),
                ),
                // An end by heart rate: not editable here, kept as it is.
                WorkoutStep.Single(StepIntent.COOLDOWN, StepDuration.HeartRateBelow(120)),
            ),
        )
        val training = FakeTraining()
        training.workout = workout("w", fri).copy(definition = definition)
        val vm = WorkoutEditorViewModel("w", null, training, FakeProfiles(units = UnitSystem.IMPERIAL), FixedClock)

        val blocks = assertNotNull(vm.state.value.form).blocks
        assertEquals(listOf(BlockDraft.Step::class, BlockDraft.Repeat::class, BlockDraft.Kept::class), blocks.map { it::class })
        val repeat = blocks[1] as BlockDraft.Repeat
        assertEquals("0.5", repeat.steps[0].duration, "800 m in miles")
        assertEquals("7:02", repeat.steps[0].pace, "262 s/km per mile")

        vm.update { it.copy(name = "Half-mile repeats") }
        vm.save()
        assertEquals(definition.copy(name = "Half-mile repeats"), training.sent.single(), "nothing else rounded through miles")
        assertEquals("edit v1", training.calls.last())

        // A value changed is read in miles.
        vm.updateStep(repeat.steps[0].key) { it.copy(duration = "1") }
        vm.save()
        val rep = training.sent.last().steps[1] as WorkoutStep.Repeat
        assertEquals(StepDuration.Distance(1609), (rep.steps[0] as WorkoutStep.Single).duration)
        assertEquals(StepTarget.Pace(262, 3), (rep.steps[0] as WorkoutStep.Single).target)
    }

    @Test
    fun onlyAPlannedWorkoutCanBeChanged() = runTest {
        val training = FakeTraining()
        training.workout = workout("w", fri, ScheduledWorkoutStatus.COMPLETED)
        val vm = WorkoutEditorViewModel("w", null, training, FakeProfiles(), FixedClock)
        assertEquals(uiText(Res.string.editor_not_editable_done), vm.state.value.notEditable)
    }

    @Test
    fun aChangeFromAnotherDeviceKeepsTheEditsAndTakesTheNewVersion() = runTest {
        val training = FakeTraining()
        training.workout = workout("w", fri)
        var serverVersion = 1L
        training.onWorkoutCall = { name ->
            when {
                name == "get" -> Outcome.Success(workout("w", fri).copy(version = serverVersion))
                name == "edit v1" -> Outcome.Failure(AppError.Conflict("Changed"))
                else -> Outcome.Success(workout("w", fri).copy(version = 3))
            }
        }
        val vm = WorkoutEditorViewModel("w", null, training, FakeProfiles(), FixedClock)
        serverVersion = 2
        vm.update { it.copy(name = "Mine") }
        vm.save()
        assertEquals(uiText(Res.string.editor_conflict), vm.state.value.message)
        assertEquals("Mine", vm.state.value.form?.name)
        assertNull(vm.state.value.savedId)

        vm.save()
        assertEquals("edit v2", training.calls.last())
        assertEquals("w", vm.state.value.savedId)
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModelTest {
    @BeforeTest
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private val monday = LocalDate(2026, 12, 7)

    @Test
    fun todayAndThisWeekShowFromTheSavedCopyThenTheServer() = runTest {
        val training = FakeTraining()
        training.saved[monday] = week(monday, workout("today", LocalDate(2026, 12, 9)), workout("friday", LocalDate(2026, 12, 11)))
        val vm = HomeViewModel(FakeProfiles(), training, FakeIntegrations(), FakeActivities(), FixedClock)
        val saved = vm.state.value
        assertTrue(saved.loaded)
        assertEquals(LocalDate(2026, 12, 9), saved.today)
        assertEquals(listOf("today"), saved.todayDay?.workouts?.map { it.id })
        assertEquals("friday", saved.next?.id)
        assertEquals("plan", saved.currentPlan?.id)

        // Offline: the saved copy stays, and says so.
        vm.refresh()
        assertEquals(listOf(LocalDate(2026, 11, 30) to LocalDate(2026, 12, 20)), training.fetches, "this week, the next for what comes after Sunday, and the last to look back on")
        assertTrue(vm.state.value.offline)
        assertEquals("friday", vm.state.value.next?.id)

        // The server's copy replaces it: the plan ended, Friday's workout was done.
        training.server = { _, _ ->
            Outcome.Success(
                CalendarSnapshot(
                    LocalDate(2026, 12, 9), null,
                    listOf(week(monday, workout("friday", LocalDate(2026, 12, 11), ScheduledWorkoutStatus.COMPLETED))), null,
                ),
            )
        }
        vm.refresh()
        val fetched = vm.state.value
        assertFalse(fetched.offline)
        assertNull(fetched.currentPlan)
        assertEquals(emptyList(), fetched.todayDay?.workouts)
        assertNull(fetched.next, "a done workout isn't next")
    }

    @Test
    fun garminsConnectionIsReadOnRefreshAndKeptWhenItCantBe() = runTest {
        val integrations = FakeIntegrations()
        val activities = FakeActivities()
        val vm = HomeViewModel(FakeProfiles(), FakeTraining(), integrations, activities, FixedClock)
        assertNull(vm.state.value.garmin, "unknown until read")

        vm.refresh()
        assertEquals(IntegrationStatus.CONNECTED, vm.state.value.garmin?.status)

        // Offline: what was read stays.
        integrations.result = Outcome.Failure(AppError.Network)
        vm.refresh()
        assertEquals(IntegrationStatus.CONNECTED, vm.state.value.garmin?.status)
        assertEquals(0, activities.garminChecks, "a connection that imports nothing isn't asked")
    }

    @Test
    fun openingTheAppChecksGarminAndShowsWhatANewRunCompleted() = runTest {
        val integrations = FakeIntegrations()
        val connected = (integrations.result as Outcome.Success).value.copy(capabilities = IntegrationCapabilitiesDto(activityImport = true, workoutPublish = false))
        integrations.result = Outcome.Success(connected)
        val training = FakeTraining()
        val activities = FakeActivities()
        val vm = HomeViewModel(FakeProfiles(), training, integrations, activities, FixedClock)

        vm.refresh()
        assertEquals(1, activities.garminChecks)
        assertEquals(1, training.fetches.size, "nothing new: the calendar is read once")

        activities.newFromGarmin = true
        vm.refresh()
        assertEquals(2, activities.garminChecks)
        assertEquals(3, training.fetches.size, "read again for the workout the new run may have completed")

        integrations.result = Outcome.Success(connected.copy(status = IntegrationStatus.NOT_CONNECTED))
        vm.refresh()
        assertEquals(2, activities.garminChecks)
    }

    @Test
    fun aRunThatCameInIsLookedForInTheCalendarOrLeftToThePageWithItsOwn() = runTest {
        val training = FakeTraining()
        val activities = FakeActivities()
        val vm = HomeViewModel(FakeProfiles(), training, FakeIntegrations(), activities, FixedClock)
        vm.refresh(calendar = false)
        assertEquals(0 to 0, training.fetches.size to vm.state.value.brought)
        activities.newFromSync = 1
        vm.refresh(calendar = false)
        assertEquals(0 to 1, training.fetches.size to vm.state.value.brought)
        vm.refresh()
        assertEquals(2 to 2, training.fetches.size to vm.state.value.brought, "read, and again for the run")
    }

    @Test
    fun lastNightShowsAsSavedAndIsFetchedAgainAtMostEveryFewMinutes() = runTest {
        val night = RecoveryDto(lastNight = NightDto(LocalDate(2026, 12, 9), sleepSeconds = 26_100), bodyBattery = 75)
        fun progressOf(r: RecoveryDto) = ProgressDto(
            asOf = LocalDate(2026, 12, 9), weeks = emptyList(), consistency = ConsistencyDto(0, 0, 0, 0), load = emptyList(),
            vo2max = emptyList(), predictions = emptyList(), records = emptyList(), recovery = r,
        )
        val asked = mutableListOf<Int>()
        val progress = object : ProgressRepository {
            override suspend fun cached(weeks: Int) = progressOf(night.copy(bodyBattery = 40))
            override suspend fun progress(weeks: Int): Outcome<ProgressDto> {
                asked += weeks
                return Outcome.Success(progressOf(night))
            }
        }
        val vm = HomeViewModel(FakeProfiles(), FakeTraining(), FakeIntegrations(), FakeActivities(), FixedClock, progress = progress)
        assertEquals(40, vm.state.value.recovery?.bodyBattery, "as saved, at once")

        vm.refresh()
        assertEquals(75, vm.state.value.recovery?.bodyBattery)
        vm.refresh()
        assertEquals(listOf(12), asked, "not again within minutes")
    }
}
