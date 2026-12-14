package io.fitplatform.shared

import io.fitplatform.contracts.api.coach.AthleteSnapshotDto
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
        assertEquals("5:00 /km", CoachFormat.value(pace, FactKind.PACE, UnitSystem.METRIC))
        assertEquals("8:03 /mi", CoachFormat.value(pace, FactKind.PACE, UnitSystem.IMPERIAL))
        assertEquals("12.00 km", CoachFormat.value(measured(12000.0), FactKind.METERS, UnitSystem.METRIC))
        assertEquals("1:00:00", CoachFormat.value(measured(3600.0), FactKind.SECONDS, UnitSystem.METRIC))
        assertEquals("50 %", CoachFormat.value(SnapshotFact(0.5, Provenance.CALCULATED), FactKind.SHARE, UnitSystem.METRIC))
        assertEquals("-12.3", CoachFormat.value(SnapshotFact(-12.34, Provenance.CALCULATED), FactKind.DECIMAL, UnitSystem.METRIC))
        assertEquals("135 lb", CoachFormat.value(SnapshotFact(61.3, Provenance.USER_ENTERED), FactKind.KG, UnitSystem.IMPERIAL))
        // A missing fact has no value to show: never a 0.
        assertNull(CoachFormat.value(missing("Needs your max heart rate."), FactKind.BPM, UnitSystem.METRIC))
    }

    @Test
    fun weeksReadAsOneLine() {
        val s = aSnapshot()
        // A line breaks only between parts: inside one, the spaces do not break.
        assertEquals("3\u00A0runs · 1:50:00 · 18.00\u00A0km · 5:00\u00A0/km", CoachFormat.weekLine(s.running.weeks[0], UnitSystem.METRIC))
        assertEquals("No runs", CoachFormat.weekLine(s.running.weeks[1], UnitSystem.METRIC))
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
            CoachFormat.missingByReason(s),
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
