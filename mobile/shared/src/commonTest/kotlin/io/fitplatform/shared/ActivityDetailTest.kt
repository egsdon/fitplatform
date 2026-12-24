package io.fitplatform.shared

import io.fitplatform.contracts.api.activity.CadenceUnit
import io.fitplatform.contracts.api.activity.EffortType
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.activity.StreamMetric
import io.fitplatform.contracts.api.profile.Sex
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.domain.ActivityDetail
import io.fitplatform.domain.ActivityDetailBundle
import io.fitplatform.domain.ActivityRepository
import io.fitplatform.domain.ActivityStreams
import io.fitplatform.domain.ActivitySummary
import io.fitplatform.domain.AppError
import io.fitplatform.domain.ImportSummary
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.Profile
import io.fitplatform.domain.ProfileDraft
import io.fitplatform.domain.ProfileRepository
import io.fitplatform.shared.activities.ActivityDetailViewModel
import io.fitplatform.shared.activities.ActivityFormat
import io.fitplatform.shared.activities.ChartMetric
import io.fitplatform.shared.activities.Charts
import io.fitplatform.shared.activities.XAxis
import io.fitplatform.shared.activities.splitsFrom
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

private fun summary(name: String = "Morning Run", sport: Sport = Sport.RUNNING) = ActivitySummary(
    id = "a", sport = sport, subSport = null, name = name, startAt = Instant.parse("2026-12-13T06:30:00Z"),
    utcOffsetS = 3600, elapsedS = 1621.0, movingS = 1560.0, distanceM = 5200.0, avgSpeedMps = 10.0 / 3,
    avgHr = 151, totalAscentM = 52.0, trainingLoad = null, polyline = null,
)

private fun streams(vararg series: Pair<StreamMetric, List<Double?>>) =
    ActivityStreams(originalSampleCount = 4, cadenceUnit = null, series = mapOf(*series))

private val time = StreamMetric.TIME_OFFSET to listOf(0.0, 10.0, 20.0, 30.0)
private val distance = StreamMetric.DISTANCE to listOf(0.0, 30.0, 60.0, 90.0)

class ChartsTest {

    @Test
    fun chartsAreDrawnAgainstDistanceWhenEverySampleHasOne() {
        val data = Charts.build(
            streams(time, distance, StreamMetric.SPEED to listOf(3.0, 3.2, null, 3.4), StreamMetric.HR to listOf(140.0, 150.0, 155.0, 160.0)),
            Sport.RUNNING,
        )!!
        assertEquals(XAxis.DISTANCE, data.xAxis)
        assertEquals(listOf(ChartMetric.PACE, ChartMetric.HEART_RATE), data.series.map { it.metric })
        assertEquals(listOf(3.0, 3.2, null, 3.4), data.series[0].ys, "a gap stays a gap")
        assertEquals(1, data.indexAt(44.0), "nearest sample: 30 m, not 60 m")
        assertEquals(2, data.indexAt(46.0))
        assertEquals(3, data.indexAtFraction(1.0))
        assertEquals(0, data.indexAtFraction(-0.5))
        assertEquals(2.0 / 3, data.fractionOf(2))
    }

    @Test
    fun evenKilometresHaveEvenBars() {
        fun heights(vararg speeds: Double) = splitsFrom(speeds.toList()).let { from -> speeds.map { (it - from) / (speeds.max() - from) } }
        assertTrue(heights(3.279, 3.278, 3.279).min() > 0.98, "a millimetre a second is no difference")
        val real = heights(2.9, 3.6)
        assertEquals(0.23, real[0], 0.01)
        assertEquals(1.0, real[1])
        assertEquals(0.0, splitsFrom(emptyList()))
    }

    @Test
    fun timeIsTheAxisWhenDistanceHasGapsAndRidesShowSpeed() {
        val data = Charts.build(
            streams(time, StreamMetric.DISTANCE to listOf(0.0, null, 60.0, 90.0), StreamMetric.SPEED to listOf(8.0, 8.5, 9.0, 7.0)),
            Sport.CYCLING,
        )!!
        assertEquals(XAxis.TIME, data.xAxis)
        assertEquals(listOf(0.0, 10.0, 20.0, 30.0), data.xs)
        assertEquals(ChartMetric.SPEED, data.series.single().metric)
    }

    @Test
    fun aMetricNeedsTwoRecordedSamplesAndChartsNeedTime() {
        val data = Charts.build(streams(time, distance, StreamMetric.HR to listOf(null, 150.0, null, null)), Sport.RUNNING)!!
        assertTrue(data.series.isEmpty(), "one HR sample is not a chart")
        assertNull(Charts.build(streams(distance), Sport.RUNNING))
    }

    @Test
    fun flatSeriesStayFlatAndStandingStillDoesNotStretchThePaceScale() {
        val data = Charts.build(
            streams(time, distance, StreamMetric.HR to List(4) { 150.0 }, StreamMetric.SPEED to listOf(0.0, 3.0, 3.2, 3.1)),
            Sport.RUNNING,
        )!!
        val hr = data.series.first { it.metric == ChartMetric.HEART_RATE }
        assertTrue(hr.yMax - hr.yMin >= 10.0, "a steady 150 bpm must not fill the chart with noise")
        assertTrue(hr.yMin < 150.0 && hr.yMax > 150.0)
        val pace = data.series.first { it.metric == ChartMetric.PACE }
        assertTrue(pace.yMin >= 1000.0 / (20 * 60), "standing still is drawn at the floor, not as a 0 m/s scale")
        assertEquals(0.0, pace.ys[0], "the recorded value itself is kept")
    }

    @Test
    fun theRouteKeepsGpsGaps() {
        val data = Charts.build(
            streams(time, distance, StreamMetric.LAT to listOf(44.8, 44.801, null, 44.803), StreamMetric.LNG to listOf(20.45, 20.45, null, 20.45)),
            Sport.RUNNING,
        )!!
        assertEquals(listOf(44.8 to 20.45, 44.801 to 20.45, null, 44.803 to 20.45), data.route)
        assertTrue(Charts.build(streams(time, distance), Sport.RUNNING)!!.route.isEmpty())
    }

    @Test
    fun readoutsUseTheUsersUnits() {
        assertEquals("5:00 /km", Charts.format(ChartMetric.PACE, 10.0 / 3, UnitSystem.METRIC, null)?.english())
        assertEquals("171 spm", Charts.format(ChartMetric.CADENCE, 171.2, UnitSystem.METRIC, CadenceUnit.STEPS_PER_MIN)?.english())
        assertEquals("90 rpm", Charts.format(ChartMetric.CADENCE, 90.0, UnitSystem.METRIC, CadenceUnit.RPM)?.english())
        assertEquals("328 ft", Charts.format(ChartMetric.ELEVATION, 100.0, UnitSystem.IMPERIAL, null)?.english())
        assertNull(Charts.format(ChartMetric.HEART_RATE, null, UnitSystem.METRIC, null))
    }
}

class DetailFormatTest {

    @Test
    fun garminsTrainingEffectLabelsReadPlainly() {
        assertEquals(
            listOf("Recovery", "Base", "Tempo", "Threshold", "VO₂max", "Anaerobic", "Sprint", "Aerobic capacity"),
            listOf("RECOVERY", "AEROBIC_BASE", "TEMPO", "LACTATE_THRESHOLD", "VO2MAX", "ANAEROBIC_CAPACITY", "SPEED", "AEROBIC_CAPACITY")
                .map { ActivityFormat.benefit(it)!!.english() },
            "a name Garmin adds later is still said in words",
        )
        assertEquals(null, ActivityFormat.benefit(null))
        assertEquals(null, ActivityFormat.benefit("UNKNOWN"))
    }

    @Test
    fun splitAndEffortLabels() {
        assertEquals("+3 m", ActivityFormat.elevationDiff(3.4, UnitSystem.METRIC)?.english())
        assertEquals("−3 m", ActivityFormat.elevationDiff(-2.6, UnitSystem.METRIC)?.english())
        assertEquals("0 m", ActivityFormat.elevationDiff(0.2, UnitSystem.METRIC)?.english())
        assertEquals("+33 ft", ActivityFormat.elevationDiff(10.0, UnitSystem.IMPERIAL)?.english())
        assertEquals("2.6 km", ActivityFormat.distanceShort(2600.0, UnitSystem.METRIC).english())
        assertEquals("0.20", ActivityFormat.splitLabel(6, 200.0, 1000.0).english(), "a short last split shows its length")
        assertEquals("1", ActivityFormat.splitLabel(1, 1000.0, 1000.0).english())
        assertEquals("Garmin Forerunner 965", ActivityFormat.deviceName("GARMIN", "FR965"))
        assertEquals("Wahoo Fitness", ActivityFormat.deviceName("WAHOO_FITNESS", null))
        assertEquals("Half marathon", ActivityFormat.effortLabel(EffortType.HALF_MARATHON).english())
        assertEquals("Your best", ActivityFormat.recordLabel(1)?.english())
        assertNull(ActivityFormat.recordLabel(null))
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class ActivityDetailViewModelTest {

    @BeforeTest
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun bundle(name: String) = ActivityDetailBundle(
        ActivityDetail(
            summary = summary(name), timerS = 1560.0, maxSpeedMps = 3.6, maxHr = 160, avgCadence = 171.0, maxCadence = 175.0,
            cadenceUnit = CadenceUnit.STEPS_PER_MIN, avgPower = null, maxPower = null, totalDescentM = 0.0, calories = 400,
            deviceTrainingLoad = null, device = null, laps = emptyList(), splitsKm = emptyList(), splitsMile = emptyList(),
            bestEfforts = emptyList(),
        ),
        streams(time, distance, StreamMetric.HR to listOf(140.0, 150.0, 155.0, 160.0)),
    )

    private class FakeRepo : ActivityRepository {
        var listEntry: ActivitySummary? = null
        var saved: ActivityDetailBundle? = null
        var server = CompletableDeferred<Outcome<ActivityDetailBundle>>()
        var refreshes = 0
        override fun observe(sport: Sport?): Flow<List<ActivitySummary>> = flowOf(emptyList())
        override fun observeSports(): Flow<Set<Sport>> = flowOf(emptySet())
        override suspend fun sync(): Outcome<Int> = Outcome.Success(0)
        override suspend fun fetchFromGarmin() = false
        override suspend fun import(fileName: String, bytes: ByteArray): Outcome<ImportSummary> = error("unused")
        override suspend fun cachedSummary(id: String) = listEntry
        override suspend fun cachedDetail(id: String) = saved
        override suspend fun refreshDetail(id: String): Outcome<ActivityDetailBundle> {
            refreshes++
            return server.await()
        }
    }

    private class FakeProfiles : ProfileRepository {
        override fun observe(): Flow<Profile?> = MutableStateFlow(
            Profile(
                userId = "u1", email = "a@b.c", displayName = "Ada", timezone = "Europe/Belgrade", unitSystem = UnitSystem.IMPERIAL,
                birthDate = null, sex = Sex.UNSPECIFIED, heightCm = null, weightKg = null, maxHr = null, maxHrSource = null,
                restingHr = null, restingHrSource = null, preferredRestDays = emptySet(), version = 1,
                updatedAt = Instant.parse("2026-12-13T06:31:00Z"),
            ),
        )
        override suspend fun refresh(): Outcome<Profile> = error("unused")
        override suspend fun update(draft: ProfileDraft, expectedVersion: Long): Outcome<Profile> = error("unused")
    }

    @Test
    fun opensWithTheSavedCopyThenShowsTheServers() = runTest {
        val repo = FakeRepo().apply { saved = bundle("Saved name") }
        val vm = ActivityDetailViewModel("a", repo, FakeProfiles(), work = Dispatchers.Main)
        with(vm.state.value) {
            assertFalse(loading)
            assertTrue(refreshing)
            assertEquals("Saved name", summary?.name, "the saved copy shows while the server answers")
            assertNotNull(charts)
            assertEquals(UnitSystem.IMPERIAL, units)
        }
        repo.server.complete(Outcome.Success(bundle("Renamed")))
        with(vm.state.value) {
            assertFalse(refreshing)
            assertEquals("Renamed", summary?.name)
            assertEquals(listOf(ChartMetric.HEART_RATE), charts?.series?.map { it.metric })
            assertNull(message)
        }
    }

    @Test
    fun offlineWithASavedCopySaysSoQuietly() = runTest {
        val repo = FakeRepo().apply { saved = bundle("Saved"); server.complete(Outcome.Failure(AppError.Network)) }
        val vm = ActivityDetailViewModel("a", repo, FakeProfiles(), work = Dispatchers.Main)
        assertEquals(ActivityDetailViewModel.OFFLINE_SAVED, vm.state.value.message)
        assertFalse(vm.state.value.messageIsError)
        assertNotNull(vm.state.value.detail)
    }

    @Test
    fun offlineAndNeverOpenedShowsTheListEntry() = runTest {
        val repo = FakeRepo().apply { listEntry = summary("From the list"); server.complete(Outcome.Failure(AppError.Network)) }
        val vm = ActivityDetailViewModel("a", repo, FakeProfiles(), work = Dispatchers.Main)
        with(vm.state.value) {
            assertEquals("From the list", summary?.name)
            assertNull(detail)
            assertNull(charts)
            assertEquals(ActivityDetailViewModel.OFFLINE_SUMMARY_ONLY, message)
        }
    }

    @Test
    fun theMapShowsTheRecordedTrackAndUntilThereIsOneTheListsLine() = runTest {
        val listed = summary().copy(polyline = "_p~iF~ps|U_ulLnnqC_mqNvxq`@")
        val repo = FakeRepo().apply { listEntry = listed }
        val vm = ActivityDetailViewModel("a", repo, FakeProfiles(), work = Dispatchers.Main)
        assertEquals(38.5 to -120.2, vm.state.value.route?.start, "the list's line shows while the server answers")

        val indoor = bundle("No GPS")
        val recorded = streams(time, distance, StreamMetric.LAT to listOf(44.8, 44.801, 44.802, 44.803), StreamMetric.LNG to List(4) { 20.45 })
        repo.server.complete(Outcome.Success(indoor.copy(detail = indoor.detail.copy(summary = listed), streams = recorded)))
        assertEquals(44.8 to 20.45, vm.state.value.route?.start)

        repo.server = CompletableDeferred(Outcome.Success(indoor))
        vm.refresh()
        assertNull(vm.state.value.route, "no track and no line: no map")
    }

    @Test
    fun deletedElsewhereStopsRefreshing() = runTest {
        val repo = FakeRepo().apply { listEntry = summary(); server.complete(Outcome.Failure(AppError.NotFound)) }
        val vm = ActivityDetailViewModel("a", repo, FakeProfiles(), work = Dispatchers.Main)
        assertTrue(vm.state.value.deleted)
        vm.refresh()
        assertEquals(1, repo.refreshes, "nothing left to refresh")
    }
}
