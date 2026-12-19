package io.fitplatform.shared

import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.coach.AthleteSnapshotDto
import io.fitplatform.contracts.api.coach.CoachProposalDto
import io.fitplatform.contracts.api.coach.CoachProposalListDto
import io.fitplatform.contracts.api.coach.ProposalChangeDto
import io.fitplatform.contracts.api.coach.ProposalStatus
import io.fitplatform.contracts.api.coach.ProposedChange
import io.fitplatform.contracts.api.plan.ScheduledWorkoutDto
import io.fitplatform.contracts.api.plan.ScheduledWorkoutKind
import io.fitplatform.contracts.api.plan.ScheduledWorkoutStatus
import io.fitplatform.contracts.workout.StepDuration
import io.fitplatform.contracts.workout.StepIntent
import io.fitplatform.contracts.workout.WorkoutDefinition
import io.fitplatform.contracts.workout.WorkoutEstimate
import io.fitplatform.contracts.workout.WorkoutStep
import io.fitplatform.contracts.api.coach.BodySnapshotDto
import io.fitplatform.contracts.api.coach.ComplianceSnapshotDto
import io.fitplatform.contracts.api.coach.HeartSnapshotDto
import io.fitplatform.contracts.api.coach.LoadSnapshotDto
import io.fitplatform.contracts.api.coach.MissingFactDto
import io.fitplatform.contracts.api.coach.Provenance
import io.fitplatform.contracts.api.coach.RunningSnapshotDto
import io.fitplatform.contracts.api.coach.RunningWeekSnapshotDto
import io.fitplatform.contracts.api.coach.SnapshotFact
import io.fitplatform.contracts.api.profile.Sex
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.domain.AppError
import io.fitplatform.domain.CoachRepository
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.Profile
import io.fitplatform.domain.ProfileDraft
import io.fitplatform.domain.ProfileRepository
import io.fitplatform.domain.userMessage
import io.fitplatform.shared.coach.CoachFormat
import io.fitplatform.shared.coach.CoachViewModel
import io.fitplatform.shared.coach.FactKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.LocalDate
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.time.Instant

private fun missing(why: String) = SnapshotFact(provenance = Provenance.MISSING, note = why)
private fun measured(v: Double) = SnapshotFact(v, Provenance.MEASURED)

private fun week(start: LocalDate, runs: Int, seconds: Double = 0.0, meters: Double = 0.0, pace: SnapshotFact = missing("No runs this week.")) =
    RunningWeekSnapshotDto(start, measured(runs.toDouble()), measured(seconds), measured(meters), pace)

internal fun aSnapshot(missingFacts: List<MissingFactDto> = emptyList()): AthleteSnapshotDto {
    val noHr = missing("Needs your max heart rate.")
    return AthleteSnapshotDto(
        asOf = LocalDate(2026, 12, 15),
        generatedAt = Instant.parse("2026-12-15T10:00:00Z"),
        body = BodySnapshotDto(missing("No birth date in your profile."), missing("No weight in your profile."), missing("No height in your profile."), Sex.UNSPECIFIED),
        heart = HeartSnapshotDto(noHr, missing("No resting heart rate in your profile."), emptyList(), noHr, missing("Comes with Garmin sync.")),
        running = RunningSnapshotDto(
            weeks = listOf(week(LocalDate(2026, 12, 7), 3, 6600.0, 18000.0, SnapshotFact(300.0, Provenance.CALCULATED, "time-over-distance")), week(LocalDate(2026, 12, 14), 0)),
            weeksWithRunning = measured(1.0),
            runsPerWeek = SnapshotFact(3.0, Provenance.CALCULATED, "mean-over-full-weeks"),
            longestRunSeconds = measured(3600.0),
            longestRunMeters = measured(12000.0),
            zone2PaceSecondsPerKm = noHr,
            zone2PacePreviousSecondsPerKm = noHr,
            vo2maxDevice = missing("Comes with Garmin sync."),
            vo2maxEstimate = SnapshotFact(49.8, Provenance.CALCULATED, "daniels-gilbert"),
            thresholdPaceSecondsPerKm = SnapshotFact(255.0, Provenance.CALCULATED, "daniels-gilbert"),
        ),
        load = LoadSnapshotDto(noHr, noHr, noHr, List(4) { noHr }),
        records = emptyList(),
        results = emptyList(),
        compliance = ComplianceSnapshotDto(LocalDate(2026, 11, 17), LocalDate(2026, 12, 14), 0, 0, 0, 0, missing("No workouts were planned in the last 4 weeks.")),
        missing = missingFacts,
    )
}

class CoachFormatTest {
    @Test
    fun valuesAreShownInYourUnits() {
        val pace = SnapshotFact(300.0, Provenance.CALCULATED)
        assertEquals("5:00 /km", CoachFormat.value(pace, FactKind.PACE, UnitSystem.METRIC)?.english())
        assertEquals("8:03 /mi", CoachFormat.value(pace, FactKind.PACE, UnitSystem.IMPERIAL)?.english())
        assertEquals("12.00 km", CoachFormat.value(measured(12000.0), FactKind.METERS, UnitSystem.METRIC)?.english())
        assertEquals("1:00:00", CoachFormat.value(measured(3600.0), FactKind.SECONDS, UnitSystem.METRIC)?.english())
        assertEquals("50 %", CoachFormat.value(SnapshotFact(0.5, Provenance.CALCULATED), FactKind.SHARE, UnitSystem.METRIC)?.english())
        assertEquals("-12.3", CoachFormat.value(SnapshotFact(-12.34, Provenance.CALCULATED), FactKind.DECIMAL, UnitSystem.METRIC)?.english())
        assertEquals("135 lb", CoachFormat.value(SnapshotFact(61.3, Provenance.USER_ENTERED), FactKind.KG, UnitSystem.IMPERIAL)?.english())
        // A missing fact has no value to show: never a 0.
        assertNull(CoachFormat.value(missing("Needs your max heart rate."), FactKind.BPM, UnitSystem.METRIC))
    }

    @Test
    fun weeksReadAsOneLine() {
        val s = aSnapshot()
        // A line breaks only between parts: inside one, the spaces do not break.
        assertEquals("3\u00A0runs · 1:50:00 · 18.00\u00A0km · 5:00\u00A0/km", CoachFormat.weekLine(s.running.weeks[0], UnitSystem.METRIC).english())
        assertEquals("No runs", CoachFormat.weekLine(s.running.weeks[1], UnitSystem.METRIC).english())
    }

    @Test
    fun missingFactsAreNamedAndOneReasonIsSaidOnce() {
        val s = aSnapshot(
            listOf(
                MissingFactDto("load.fitness", "Needs your max heart rate."),
                MissingFactDto("load.weekly[3]", "Needs your max heart rate."),
                MissingFactDto("load.weekly[1]", "Needs your max heart rate."),
                MissingFactDto("running.weeks[1].paceSecondsPerKm", "No run this week has both time and distance."),
                MissingFactDto("heart.lactateThresholdHr", "Comes with Garmin sync."),
            ),
        )
        assertEquals(
            listOf(
                "Needs your max heart rate." to listOf("Fitness", "Load this week", "Load 2 weeks ago"),
                "No run this week has both time and distance." to listOf("Pace, week of 14 Dec"),
                "Comes with Garmin sync." to listOf("Lactate threshold heart rate"),
            ),
            CoachFormat.missingByReason(s).map { (reason, names) -> reason to names.map { it.english() } },
        )
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class CoachViewModelTest {
    @BeforeTest
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private class FakeCoach : CoachRepository {
        var result: Outcome<AthleteSnapshotDto> = Outcome.Success(aSnapshot())
        var calls = 0

        override suspend fun snapshot(): Outcome<AthleteSnapshotDto> {
            calls++
            return result
        }

        override suspend fun proposals(): Outcome<CoachProposalListDto> = Outcome.Success(CoachProposalListDto(emptyList(), modelConnected = false))
        override suspend fun review(): Outcome<CoachProposalDto> = error("unused")
        override suspend fun apply(id: String): Outcome<CoachProposalDto> = error("unused")
        override suspend fun dismiss(id: String): Outcome<CoachProposalDto> = error("unused")
    }

    private class ImperialProfiles : ProfileRepository {
        override fun observe(): Flow<Profile?> = MutableStateFlow(
            Profile(
                userId = "u1", email = "a@b.c", displayName = "Ada", timezone = "Europe/Belgrade", unitSystem = UnitSystem.IMPERIAL,
                birthDate = null, sex = Sex.UNSPECIFIED, heightCm = null, weightKg = null, maxHr = null, maxHrSource = null,
                restingHr = null, restingHrSource = null, preferredRestDays = emptySet(), version = 1,
                updatedAt = Instant.parse("2026-12-01T00:00:00Z"),
            ),
        )
        override suspend fun refresh(): Outcome<Profile> = error("unused")
        override suspend fun update(draft: ProfileDraft, expectedVersion: Long): Outcome<Profile> = error("unused")
    }

    @Test
    fun theSnapshotLoadsInYourUnitsAndAFailureKeepsTheLastOne() = runTest {
        val coach = FakeCoach()
        val vm = CoachViewModel(coach, ImperialProfiles())
        val loaded = vm.state.value
        assertFalse(loaded.loading)
        assertEquals(aSnapshot(), loaded.snapshot)
        assertEquals(UnitSystem.IMPERIAL, loaded.units)

        coach.result = Outcome.Failure(AppError.Network)
        vm.refresh()
        assertEquals(2, coach.calls)
        assertEquals(aSnapshot(), vm.state.value.snapshot, "the last snapshot stays shown")
        assertEquals(AppError.Network.userMessage(), vm.state.value.error)
    }
}

internal fun aProposal(id: String, status: ProposalStatus = ProposalStatus.PENDING, changes: List<ProposalChangeDto> = emptyList()) = CoachProposalDto(
    id = id, status = status, summary = "Rest more.", changes = changes, citations = emptyList(), unknowns = emptyList(),
    basedOn = LocalDate(2026, 12, 15), model = "test/scripted", promptVersion = "weekly-review-1", createdAt = Instant.parse("2026-12-15T08:00:00Z"),
)

class CoachProposalTest {
    @BeforeTest
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun workout(name: String, on: LocalDate, minutes: Int) = ScheduledWorkoutDto(
        id = "w-$name", scheduledOn = on, kind = ScheduledWorkoutKind.WORKOUT, definition = run(name, minutes),
        estimate = WorkoutEstimate(minutes * 60, null, null, emptySet()), status = ScheduledWorkoutStatus.PLANNED, version = 1,
        updatedAt = Instant.parse("2026-12-01T00:00:00Z"),
    )

    private fun run(name: String, minutes: Int) =
        WorkoutDefinition(sport = Sport.RUNNING, name = name, steps = listOf(WorkoutStep.Single(StepIntent.ACTIVE, StepDuration.Time(minutes * 60))))

    @Test
    fun changesReadAsOneLineEach() {
        val tempo = workout("Tempo", LocalDate(2026, 12, 16), 45)
        val line = { c: ProposedChange, estimate: Int? -> CoachFormat.change(ProposalChangeDto(c, tempo.takeIf { c !is ProposedChange.Add }, estimate?.let { WorkoutEstimate(it, null, null, emptySet()) }), 2026) }
        assertEquals("Move “Tempo” from Wed 16 Dec to Fri 18 Dec", line(ProposedChange.Move(tempo.id, LocalDate(2026, 12, 18), "r"), null).english())
        assertEquals("Skip “Tempo” on Wed 16 Dec", line(ProposedChange.Skip(tempo.id, "r"), null).english())
        assertEquals("Change “Tempo” on Wed 16 Dec to “Easy run”, 30 min", line(ProposedChange.Replace(tempo.id, run("Easy run", 30), "r"), 1800).english())
        assertEquals("Add “Easy run”, 20 min, on Thu 17 Dec 2026", CoachFormat.change(ProposalChangeDto(ProposedChange.Add(LocalDate(2026, 12, 17), run("Easy run", 20), "r"), null, WorkoutEstimate(1200, null, null, emptySet())), 2025).english())

        assertEquals("Proposed Tue 15 Dec: nothing changes until you apply it.", CoachFormat.status(aProposal("p"), 2026).english())
        assertEquals("Proposed Tue 15 Dec; out of date: It was changed.", CoachFormat.status(aProposal("p", ProposalStatus.STALE).copy(staleReason = "It was changed."), 2026).english())
    }

    @Test
    fun citedFactsAreNamedAndShownAsWhatTheyAre() {
        val s = aSnapshot()
        assertEquals("Running time, week of 14 Dec", CoachFormat.name("running.weeks[1].seconds", s).english())
        assertEquals(FactKind.SECONDS, CoachFormat.kind("running.weeks[1].seconds"))
        assertEquals(FactKind.PACE, CoachFormat.kind("running.zone2PaceSecondsPerKm"))
        assertEquals(FactKind.PACE, CoachFormat.kind("running.weeks[0].paceSecondsPerKm"))
        assertEquals(FactKind.BPM, CoachFormat.kind("heart.maxHr"))
        assertEquals(FactKind.LOAD, CoachFormat.kind("load.weekly[3]"))
        assertEquals(FactKind.COUNT, CoachFormat.kind("running.weeksWithRunning"))
        assertEquals(FactKind.DECIMAL, CoachFormat.kind("load.form"))
    }

    @Test
    fun aReviewComesFirstAndApplyingOrDismissingUpdatesIt() = runTest {
        val coach = FakeCoachForProposals()
        coach.list = Outcome.Success(CoachProposalListDto(listOf(aProposal("p1")), modelConnected = true))
        val vm = CoachViewModel(coach, NoProfiles())
        assertEquals(true, vm.state.value.modelConnected)
        assertEquals("p1", vm.state.value.latest?.id)

        vm.review()
        assertEquals(listOf("p2" to ProposalStatus.PENDING, "p1" to ProposalStatus.STALE), vm.state.value.proposals.map { it.id to it.status })
        assertFalse(vm.state.value.reviewing)

        vm.apply("p2")
        assertEquals(ProposalStatus.APPLIED, vm.state.value.latest?.status)
        assertNull(vm.state.value.acting)

        // It went out of date meanwhile: say why, and show it as it is now.
        coach.acted = Outcome.Failure(AppError.Server(409, "“Tempo” was changed since."))
        coach.list = Outcome.Success(CoachProposalListDto(listOf(aProposal("p3", ProposalStatus.STALE)), modelConnected = true))
        vm.dismiss("p3")
        assertEquals("“Tempo” was changed since.", vm.state.value.reviewError)
        assertEquals(ProposalStatus.STALE, vm.state.value.latest?.status)

        // Not connected: said by the server, kept as it is.
        coach.reviewed = Outcome.Failure(AppError.Server(503, "The AI coach isn't connected yet, so it can't review your week."))
        vm.review()
        assertEquals("The AI coach isn't connected yet, so it can't review your week.", vm.state.value.reviewError)
    }

    private class FakeCoachForProposals : CoachRepository {
        var list: Outcome<CoachProposalListDto> = Outcome.Success(CoachProposalListDto(emptyList(), modelConnected = true))
        var reviewed: Outcome<CoachProposalDto> = Outcome.Success(aProposal("p2"))
        var acted: Outcome<CoachProposalDto>? = null
        override suspend fun snapshot(): Outcome<AthleteSnapshotDto> = Outcome.Success(aSnapshot())
        override suspend fun proposals() = list
        override suspend fun review() = reviewed
        override suspend fun apply(id: String) = acted ?: Outcome.Success(aProposal(id, ProposalStatus.APPLIED))
        override suspend fun dismiss(id: String) = acted ?: Outcome.Success(aProposal(id, ProposalStatus.DISMISSED))
    }

    private class NoProfiles : ProfileRepository {
        override fun observe(): Flow<Profile?> = MutableStateFlow(null)
        override suspend fun refresh(): Outcome<Profile> = error("unused")
        override suspend fun update(draft: ProfileDraft, expectedVersion: Long): Outcome<Profile> = error("unused")
    }
}
