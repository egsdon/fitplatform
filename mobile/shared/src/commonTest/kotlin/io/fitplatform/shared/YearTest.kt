package io.fitplatform.shared

import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.profile.Sex
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.domain.ActivityDetailBundle
import io.fitplatform.domain.ActivityRepository
import io.fitplatform.domain.ActivitySummary
import io.fitplatform.domain.ImportSummary
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.Profile
import io.fitplatform.domain.ProfileDraft
import io.fitplatform.domain.ProfileRepository
import io.fitplatform.shared.progress.YearFormat
import io.fitplatform.shared.progress.YearMath
import io.fitplatform.shared.progress.YearPeriod
import io.fitplatform.shared.progress.YearViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.LocalDate
import kotlinx.datetime.Month
import kotlinx.datetime.TimeZone
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Clock
import kotlin.time.Instant

private val UTC = TimeZone.UTC

/** A route of two points in Belgrade, a little apart for each [n]. */
private fun route(n: Int) = encodePolyline(listOf(44.80 + n * 0.001 to 20.46, 44.81 + n * 0.001 to 20.47))

private fun run(
    id: String, at: String, km: Double, offsetS: Int? = null, sport: Sport = Sport.RUNNING, subSport: String? = null,
    movingS: Double? = km * 330, climbed: Double? = null, polyline: String? = route(id.hashCode() % 50),
) = ActivitySummary(
    id = id, sport = sport, subSport = subSport, name = id, startAt = Instant.parse(at), utcOffsetS = offsetS,
    elapsedS = km * 360, movingS = movingS, distanceM = km * 1000, avgSpeedMps = 3.0, avgHr = null,
    totalAscentM = climbed, trainingLoad = null, polyline = polyline,
)

class YearMathTest {
    private val runs = listOf(
        run("jan", "2026-01-10T07:00:00Z", 10.0, climbed = 80.0),
        // 31 December at 23:30 in UTC, but 00:30 on New Year's Day where it was run: 2026.
        run("newyear", "2025-12-31T23:30:00Z", 5.0, offsetS = 3600),
        run("mar", "2026-03-02T07:00:00Z", 21.1, movingS = null, climbed = 120.0),
        run("mar2", "2026-03-02T17:00:00Z", 4.0),
        run("treadmill", "2026-03-05T07:00:00Z", 8.0, subSport = "TREADMILL"),
        run("old", "2024-06-01T07:00:00Z", 12.0),
        run("walk", "2026-02-01T07:00:00Z", 6.0, sport = Sport.WALKING),
    )
    private val today = LocalDate(2026, 3, 15)

    @Test
    fun yearsWithARunNewestFirst() = assertEquals(listOf(2026, 2024), YearMath.years(runs, UTC))

    @Test
    fun aYearAddsUpItsRunsByWhereTheyWereRun() {
        val y = YearMath.running(runs, 2026, UTC, today)!!
        assertEquals(5, y.runs)
        assertEquals(48_100.0, y.meters, 0.001)
        // Moving time, or the whole time where moving time isn't known (the half marathon).
        assertEquals(10 * 330.0 + 5 * 330.0 + 21.1 * 360 + 4 * 330.0 + 8 * 330.0, y.seconds, 0.001)
        assertEquals(200.0, y.climbedM)
        assertEquals(4, y.days)
        assertEquals("mar", y.longest?.id)
        assertEquals(2024, y.since)
        // January to this month, this one going on.
        assertEquals(listOf(Month.JANUARY, Month.FEBRUARY, Month.MARCH), y.periods.map { it.month })
        assertEquals(listOf(2, 0, 3), y.periods.map { it.runs })
        assertEquals(2, y.ongoing)
    }

    @Test
    fun aYearThatIsOverHasTwelveMonthsAndNoneGoingOn() {
        val y = YearMath.running(runs, 2024, UTC, today)!!
        assertEquals(12, y.periods.size)
        assertNull(y.ongoing)
        assertEquals(1, y.periods[5].runs)
        assertNull(y.climbedM)
    }

    @Test
    fun everyYearHasABarForEachYearSinceTheFirst() {
        val y = YearMath.running(runs, null, UTC, today)!!
        assertEquals(6, y.runs)
        assertEquals(listOf(2024, 2025, 2026), y.periods.map { it.year })
        assertEquals(listOf(1, 0, 5), y.periods.map { it.runs })
        assertEquals(2, y.ongoing)
    }

    @Test
    fun noRunsNoYear() = assertNull(YearMath.running(listOf(run("walk", "2026-02-01T07:00:00Z", 6.0, sport = Sport.WALKING)), 2026, UTC, today))

    @Test
    fun theMapHasTheYearsOutdoorRunsNewestFirst() {
        val shown = YearMath.routes(runs + run("nogps", "2026-03-03T07:00:00Z", 5.0, polyline = null), 2026, UTC)
        // Not the treadmill run, the walk, 2024's run or the one without GPS.
        assertEquals(4, shown.size)
        assertEquals(2, YearMath.routes(runs, 2026, UTC, most = 2).size)
        assertEquals(5, YearMath.routes(runs, null, UTC).size)
    }

    @Test
    fun yearsReadPlainly() {
        assertEquals("1\u202F234 km", YearFormat.distance(1_234_400.0, UnitSystem.METRIC).english())
        assertEquals("84.2 km", YearFormat.distance(84_200.0, UnitSystem.METRIC).english())
        assertEquals("112 h", YearFormat.hours(112 * 3600.0 + 20 * 60).english())
        assertEquals("3 h 20 min", YearFormat.hours(3 * 3600.0 + 20 * 60).english())
        assertEquals("8\u202F400 m", YearFormat.climbed(8_400.0, UnitSystem.METRIC).english())
        assertEquals("Every year", YearFormat.name(null).english())
        val october = YearPeriod(2026, Month.OCTOBER, runs = 16, meters = 182_000.0, seconds = 14 * 3600.0 + 2 * 60)
        assertEquals("October: 16 runs · 14 h · 182 km", YearFormat.periodLine(october, ongoing = false, UnitSystem.METRIC).english())
        assertEquals("December, so far: No runs", YearFormat.periodLine(october.copy(month = Month.DECEMBER, runs = 0), ongoing = true, UnitSystem.METRIC).english())
        assertEquals(
            listOf("Jan", "Apr", "Jul", "Oct"),
            YearFormat.labels(Month.entries.map { YearPeriod(2026, it, 0, 0.0, 0.0) }).values.map { it.english() },
        )
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class YearViewModelTest {
    @BeforeTest
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private object March : Clock {
        override fun now() = Instant.parse("2026-03-15T10:00:00Z")
    }

    @Test
    fun opensOnTheNewestYearAndPicksAnotherOrAll() = runTest {
        val vm = YearViewModel(
            YearActivities(run("a", "2026-01-10T07:00:00Z", 10.0), run("b", "2025-05-10T07:00:00Z", 7.0)),
            YearProfiles(), March, UTC,
        )
        var s = vm.state.first { !it.loading }
        assertEquals(listOf(2026, 2025), s.years)
        assertEquals(2026, s.year)
        assertEquals(10_000.0, s.running!!.meters, 0.001)
        assertEquals(1, s.routes.size)

        vm.select(0)
        vm.choose(2025)
        s = vm.state.first { it.year == 2025 }
        assertEquals(7_000.0, s.running!!.meters, 0.001)
        // A chart of other bars: what was picked on the last one is let go.
        assertNull(s.selected)

        vm.choose(null)
        s = vm.state.first { it.year == null && it.running?.year == null }
        assertEquals(17_000.0, s.running!!.meters, 0.001)
        assertEquals(2, s.routes.size)
    }
}

private class YearActivities(vararg runs: ActivitySummary) : ActivityRepository {
    val cache = MutableStateFlow(runs.toList())
    override fun observe(sport: Sport?): Flow<List<ActivitySummary>> = cache.map { l -> l.filter { sport == null || it.sport == sport } }
    override fun observeSports(): Flow<Set<Sport>> = cache.map { l -> l.map { it.sport }.toSet() }
    override suspend fun sync(): Outcome<Int> = Outcome.Success(0)
    override suspend fun fetchFromGarmin(): Boolean = false
    override suspend fun import(fileName: String, bytes: ByteArray): Outcome<ImportSummary> = error("unused")
    override suspend fun cachedSummary(id: String) = cache.value.firstOrNull { it.id == id }
    override suspend fun cachedDetail(id: String): ActivityDetailBundle? = null
    override suspend fun refreshDetail(id: String): Outcome<ActivityDetailBundle> = error("unused")
}

internal class YearProfiles : ProfileRepository {
    val cache = MutableStateFlow<Profile?>(
        Profile(
            userId = "u1", email = "a@b.c", displayName = "Ada", timezone = "UTC", unitSystem = UnitSystem.METRIC,
            birthDate = null, sex = Sex.UNSPECIFIED, heightCm = null, weightKg = null, maxHr = null, maxHrSource = null,
            restingHr = null, restingHrSource = null, preferredRestDays = emptySet(), version = 1,
            updatedAt = Instant.parse("2026-01-01T00:00:00Z"),
        ),
    )
    override fun observe(): Flow<Profile?> = cache
    override suspend fun refresh(): Outcome<Profile> = Outcome.Success(cache.value!!)
    override suspend fun update(draft: ProfileDraft, expectedVersion: Long): Outcome<Profile> = error("unused")
}

/** Google's encoded polyline, precision 5, as the server sends routes. */
internal fun encodePolyline(points: List<Pair<Double, Double>>): String = buildString {
    var lastLat = 0L
    var lastLng = 0L
    fun put(v: Long) {
        var n = if (v < 0) (v shl 1).inv() else v shl 1
        while (n >= 0x20) {
            append(((0x20 or (n and 0x1f).toInt()) + 63).toChar())
            n = n shr 5
        }
        append((n + 63).toInt().toChar())
    }
    for ((lat, lng) in points) {
        val a = kotlin.math.round(lat * 1e5).toLong()
        val b = kotlin.math.round(lng * 1e5).toLong()
        put(a - lastLat)
        put(b - lastLng)
        lastLat = a
        lastLng = b
    }
}
