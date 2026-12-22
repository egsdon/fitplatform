package io.fitplatform.shared

import io.fitplatform.contracts.api.progress.EasyPaceDto
import io.fitplatform.contracts.api.progress.EasyPaceMonthDto
import io.fitplatform.shared.progress.EasyPaceMonths
import io.fitplatform.shared.progress.RecoveryMeasure
import io.fitplatform.shared.progress.RecoveryFormat
import io.fitplatform.contracts.api.progress.NightDto
import io.fitplatform.contracts.api.progress.RecoveryDto
import io.fitplatform.contracts.api.activity.EffortType
import io.fitplatform.contracts.api.activity.PersonalRecordDto
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.contracts.api.progress.ConsistencyDto
import io.fitplatform.contracts.api.progress.LoadPointDto
import io.fitplatform.contracts.api.progress.ProgressDto
import io.fitplatform.contracts.api.progress.ProgressWeekDto
import io.fitplatform.domain.AppError
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.Profile
import io.fitplatform.domain.ProfileDraft
import io.fitplatform.domain.ProfileRepository
import io.fitplatform.domain.ProgressRepository
import io.fitplatform.domain.userMessage
import io.fitplatform.shared.activities.RouteGeometry
import io.fitplatform.shared.progress.ProgressFormat
import io.fitplatform.shared.progress.ProgressViewModel
import io.fitplatform.shared.progress.VolumeMeasure
import io.fitplatform.shared.progress.nearby
import io.fitplatform.shared.progress.weekAt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

private val aWeek = ProgressWeekDto(LocalDate(2026, 12, 7), runs = 3, seconds = 7800.0, meters = 24_100.0, paceSecondsPerKm = 324.0)

private fun aProgress(weeks: Int = 12) = ProgressDto(
    asOf = LocalDate(2026, 12, 15),
    weeks = List(weeks) { aWeek },
    consistency = ConsistencyDto(1, weeks - 1, 1, 1),
    load = emptyList(), vo2max = emptyList(), predictions = emptyList(), records = emptyList(),
)

class ProgressFormatTest {
    @Test
    fun aHardNightSaysTakeItEasyOnceAndOnlyAboutToday() {
        val today = LocalDate(2026, 12, 15)
        fun night(sleep: Int? = 27_000, hrv: String? = "BALANCED", on: LocalDate = today) = NightDto(on, sleepSeconds = sleep, hrvStatus = hrv)
        fun hint(r: RecoveryDto) = RecoveryFormat.hint(r, today)?.english()
        assertEquals(null, hint(RecoveryDto(lastNight = night(), bodyBatteryHigh = 80)))
        assertEquals("HRV is low. Take it easy today.", hint(RecoveryDto(lastNight = night(sleep = 18_000, hrv = "LOW"), bodyBatteryHigh = 20)), "one line, not three")
        assertEquals("Short night. Take it easy today.", hint(RecoveryDto(lastNight = night(sleep = 18_000))))
        assertEquals("Body Battery is low. Take it easy today.", hint(RecoveryDto(lastNight = night(), bodyBatteryHigh = 35)))
        assertEquals(null, hint(RecoveryDto(lastNight = night(sleep = 18_000, on = LocalDate(2026, 12, 14)))), "yesterday's night is old news")
    }

    @Test
    fun stepsAreGroupedAndTodaysBodyIsWhatGarminSent() {
        assertEquals(listOf("950", "8\u202F412", "12\u202F000"), listOf(950, 8412, 12_000).map(RecoveryFormat::grouped))
        assertEquals(
            listOf("8\u202F412 / Steps / Goal 10\u202F000", "48 / Resting HR / ", "72.4 kg / Weight / "),
            RecoveryFormat.body(RecoveryDto(steps = 8412, stepGoal = 10_000, restingHr = 48, weightKg = 72.4), UnitSystem.METRIC).map { (v, l, n) -> "${v.english()} / ${l.english()} / ${n?.english().orEmpty()}" },
        )
        assertEquals("31", RecoveryFormat.value(RecoveryMeasure.STRESS, 30.6).english())
    }

    @Test
    fun intensityMinutesAreThisWeeksAgainstGarminsGoal() {
        assertEquals(
            listOf("8 412 / Steps / ", "95 / Intensity minutes / Of 150 this week"),
            RecoveryFormat.body(RecoveryDto(steps = 8412, intensityMinutes = 95, intensityGoal = 150), UnitSystem.METRIC).map { (v, l, n) -> "${v.english()} / ${l.english()} / ${n?.english().orEmpty()}" },
        )
        assertEquals(
            listOf("0 / Intensity minutes / This week"),
            RecoveryFormat.body(RecoveryDto(intensityMinutes = 0), UnitSystem.METRIC).map { (v, l, n) -> "${v.english()} / ${l.english()} / ${n?.english().orEmpty()}" },
            "none yet is 0 when Garmin said so",
        )
        assertEquals("140 min", RecoveryFormat.value(RecoveryMeasure.INTENSITY, 140.0).english())
        assertEquals("Intensity", RecoveryFormat.label(RecoveryMeasure.INTENSITY).english())
    }

    @Test
    fun lastNightReadsAsGarminSentIt() {
        val r = RecoveryDto(lastNight = NightDto(LocalDate(2026, 12, 15), sleepSeconds = 26_100, sleepScore = 82, hrv = 52, hrvStatus = "BALANCED"), bodyBattery = 75)
        assertEquals(
            listOf("7 h 15 / Sleep / Score 82", "52 / HRV / Balanced", "75 / Body Battery / "),
            RecoveryFormat.night(r).map { (v, l, n) -> "${v.english()} / ${l.english()} / ${n?.english().orEmpty()}" },
        )
        assertEquals(emptyList(), RecoveryFormat.night(RecoveryDto(restingHr = 48)), "nothing of last night or today")
        assertEquals(null, RecoveryFormat.hrvStatus("NONE"))
        assertEquals("7 h 12", RecoveryFormat.value(RecoveryMeasure.SLEEP, 7.2).english())
        assertEquals("52 ms", RecoveryFormat.value(RecoveryMeasure.HRV, 52.4).english())
        assertEquals("48 bpm", RecoveryFormat.value(RecoveryMeasure.RESTING, 48.0).english())
        assertEquals("72.4 kg", RecoveryFormat.value(RecoveryMeasure.WEIGHT, 72.4).english())
        assertEquals("159.6 lb", RecoveryFormat.value(RecoveryMeasure.WEIGHT, 72.4, UnitSystem.IMPERIAL).english())
    }

    @Test
    fun weeksReadAsOneLineInYourUnits() {
        assertEquals("3 runs · 2:10:00 · 24.10 km · 5:24 /km", ProgressFormat.weekLine(aWeek, UnitSystem.METRIC).english())
        assertEquals("7–13 Dec: 3 runs · 2:10:00 · 24.10 km · 5:24 /km", ProgressFormat.weekDescription(aWeek, UnitSystem.METRIC, thisWeek = false).english())
        assertEquals("This week, so far: No runs", ProgressFormat.weekDescription(aWeek.copy(runs = 0, seconds = 0.0, meters = 0.0), UnitSystem.METRIC, thisWeek = true).english())
        assertEquals(15.0, ProgressFormat.volume(aWeek, VolumeMeasure.DISTANCE, UnitSystem.IMPERIAL), 0.1)
        assertEquals(2.1667, ProgressFormat.volume(aWeek, VolumeMeasure.TIME, UnitSystem.METRIC), 0.001)
        assertEquals("1 h 30 min", ProgressFormat.volumeTick(1.5, VolumeMeasure.TIME, UnitSystem.METRIC).english())
        assertEquals("20 mi", ProgressFormat.volumeTick(20.0, VolumeMeasure.DISTANCE, UnitSystem.IMPERIAL).english())
    }

    @Test
    fun loadPredictionsAndRecordsSayWhatTheyAre() {
        assertEquals("Fitness 48.2 · Fatigue 50.0 · Form −1.8", ProgressFormat.loadLine(LoadPointDto(LocalDate(2026, 12, 15), 48.2, 50.0, -1.8)).english())
        assertEquals("5 km", ProgressFormat.raceName(5_000.0, UnitSystem.METRIC).english())
        assertEquals("Half marathon", ProgressFormat.raceName(21_097.5, UnitSystem.METRIC).english())
        val record = PersonalRecordDto(EffortType.KM_5, 1330.0, "a1", "Morning run", Instant.parse("2026-12-13T07:00:00Z"))
        assertEquals("22:10 · Morning run · 13 Dec 2026", ProgressFormat.record(record, TimeZone.of("Europe/Belgrade")).english())
    }

    @Test
    fun aFingerOnTheMountainPicksTheWeekUnderIt() {
        assertEquals(listOf(0, 6, 11, 11), listOf(0f, 0.5f, 0.96f, 1f).map { weekAt(it, 12) })
        assertEquals(0, weekAt(-0.1f, 2))
    }

    @Test
    fun vo2maxShowsTheDecimalsItCameWithAndNoOthers() {
        assertEquals("50.3", ProgressFormat.preciseText(50.3).english())
        assertEquals("47.12", ProgressFormat.preciseText(47.12).english())
        assertEquals("51.0", ProgressFormat.preciseText(51.0).english())
        assertEquals("51", ProgressFormat.asSentText(51.0).english(), "a week's value may have come whole")
        assertEquals("50.3", ProgressFormat.asSentText(50.3).english())
    }

    @Test
    fun theMapShowsTheRunsAroundWhereMostBegin() {
        fun from(latitude: Double, longitude: Double) = RouteGeometry.of(listOf(latitude to longitude, latitude + 0.01 to longitude))!!
        val home = listOf(from(42.66, 21.16), from(42.67, 21.17), from(42.65, 21.15))
        assertEquals(home, nearby(home + from(41.33, 19.82)), "not the one on a trip")
        assertEquals(emptyList(), nearby(emptyList()))
    }

    private fun assertEquals(expected: Double, actual: Double, tolerance: Double) =
        kotlin.test.assertTrue(kotlin.math.abs(expected - actual) <= tolerance, "$actual is not $expected ± $tolerance")
}

@OptIn(ExperimentalCoroutinesApi::class)
class ProgressViewModelTest {
    @BeforeTest
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private class FakeProgress : ProgressRepository {
        val asked = mutableListOf<Int>()
        val saved = mutableMapOf<Int, ProgressDto>()
        var result: (Int) -> Outcome<ProgressDto> = { Outcome.Success(aProgress(it)) }
        override suspend fun cached(weeks: Int) = saved[weeks]
        override suspend fun progress(weeks: Int): Outcome<ProgressDto> {
            asked += weeks
            return result(weeks)
        }
    }

    private class NoProfiles : ProfileRepository {
        override fun observe(): Flow<Profile?> = MutableStateFlow(null)
        override suspend fun refresh(): Outcome<Profile> = error("unused")
        override suspend fun update(draft: ProfileDraft, expectedVersion: Long): Outcome<Profile> = error("unused")
    }

    @Test
    fun aRangeFetchesItsWeeksAndAFailureKeepsWhatWasShown() = runTest {
        val repo = FakeProgress()
        val vm = ProgressViewModel(repo, NoProfiles())
        assertEquals(12, vm.state.value.progress?.weeks?.size)

        vm.selectWeek(3)
        vm.setRange(26)
        assertEquals(listOf(12, 26), repo.asked)
        assertEquals(26, vm.state.value.progress?.weeks?.size)
        assertNull(vm.state.value.selectedWeek, "a new range starts on its last week")

        vm.setRange(7)
        assertEquals(listOf(12, 26), repo.asked, "only 12, 26 or 52")

        repo.result = { Outcome.Failure(AppError.Network) }
        vm.setRange(52)
        assertEquals(26, vm.state.value.progress?.weeks?.size, "the last one stays shown")
        assertEquals(AppError.Network.userMessage(), vm.state.value.error)
    }

    @Test
    fun withoutAConnectionTheSavedCopyShowsAndSaysSo() = runTest {
        val repo = FakeProgress().apply {
            saved[12] = aProgress(12)
            result = { Outcome.Failure(AppError.Network) }
        }
        val vm = ProgressViewModel(repo, NoProfiles())
        assertEquals(12, vm.state.value.progress?.weeks?.size)
        assertTrue(vm.state.value.offline)
        assertNull(vm.state.value.error)

        vm.selectWeek(3)
        repo.result = { Outcome.Success(aProgress(it)) }
        vm.refresh()
        assertFalse(vm.state.value.offline)
        assertEquals(3, vm.state.value.selectedWeek, "the same weeks again: what was picked stays")

        repo.result = { Outcome.Failure(AppError.NotFound) }
        vm.refresh()
        assertFalse(vm.state.value.offline, "only a missing connection is offline")
        assertEquals(AppError.NotFound.userMessage(), vm.state.value.error)
    }
}

class EasyPaceMonthsTest {
    private val march = EasyPaceMonthDto(LocalDate(2026, 3, 1), 380, 6)
    private val may = EasyPaceMonthDto(LocalDate(2026, 5, 1), 365, 4)

    @Test
    fun everyMonthHasItsPlaceAlsoTheOnesWithoutAPace() {
        val months = EasyPaceMonths.of(EasyPaceDto(150, 165, listOf(march, may)), LocalDate(2026, 6, 20))
        assertEquals(listOf(march, null, may, null), months.map { it.second })
        assertEquals(LocalDate(2026, 6, 1), months.last().first)
    }

    @Test
    fun fasterIsTheDifferenceOfThePacesShown() {
        assertEquals(15, EasyPaceMonths.faster(380, 365, UnitSystem.METRIC))
        assertEquals(-15, EasyPaceMonths.faster(365, 380, UnitSystem.METRIC))
        assertEquals(25, EasyPaceMonths.faster(380, 365, UnitSystem.IMPERIAL)) // 10:12 to 9:47 a mile
    }
}
