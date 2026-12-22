package io.fitplatform.shared

import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.profile.Sex
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.domain.ActivityDetailBundle
import io.fitplatform.domain.ActivityRepository
import io.fitplatform.domain.ActivitySummary
import io.fitplatform.domain.AppError
import io.fitplatform.domain.ImportProblem
import io.fitplatform.domain.ImportSummary
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.Profile
import io.fitplatform.domain.ProfileDraft
import io.fitplatform.domain.ProfileRepository
import io.fitplatform.shared.activities.ActivitiesViewModel
import io.fitplatform.shared.activities.ActivityFormat
import io.fitplatform.shared.activities.ImportViewModel
import io.fitplatform.shared.activities.PickedFile
import io.fitplatform.shared.activities.decodePolyline
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.import_duplicates
import io.fitplatform.shared.resources.import_failed
import io.fitplatform.shared.resources.import_imported
import io.fitplatform.shared.resources.import_nothing
import io.fitplatform.shared.resources.import_skipped
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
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

class ActivityFormatTest {

    @Test
    fun distanceInTheUsersUnits() {
        assertEquals("5.20 km", ActivityFormat.distance(5200.0, UnitSystem.METRIC)?.english())
        assertEquals("3.23 mi", ActivityFormat.distance(5200.0, UnitSystem.IMPERIAL)?.english())
        assertEquals("0.00 km", ActivityFormat.distance(0.0, UnitSystem.METRIC)?.english())
        assertNull(ActivityFormat.distance(null, UnitSystem.METRIC))
    }

    @Test
    fun durationsUseHoursOnlyWhenNeeded() {
        assertEquals("26:00", ActivityFormat.duration(1560.0))
        assertEquals("0:59", ActivityFormat.duration(59.4))
        assertEquals("1:02:03", ActivityFormat.duration(3723.0))
        assertNull(ActivityFormat.duration(null))
    }

    @Test
    fun paceForFootSportsAndSpeedForTheRest() {
        assertEquals("5:00 /km", ActivityFormat.paceOrSpeed(Sport.RUNNING, 10.0 / 3, UnitSystem.METRIC)?.english())
        assertEquals("8:03 /mi", ActivityFormat.paceOrSpeed(Sport.RUNNING, 10.0 / 3, UnitSystem.IMPERIAL)?.english())
        assertEquals("28.8 km/h", ActivityFormat.paceOrSpeed(Sport.CYCLING, 8.0, UnitSystem.METRIC)?.english())
        assertEquals("17.9 mph", ActivityFormat.paceOrSpeed(Sport.CYCLING, 8.0, UnitSystem.IMPERIAL)?.english())
        assertNull(ActivityFormat.pace(0.0, UnitSystem.METRIC), "not moving has no pace")
        assertNull(ActivityFormat.pace(0.1, UnitSystem.METRIC), "standing still is not a pace")
        assertNull(ActivityFormat.paceOrSpeed(Sport.RUNNING, null, UnitSystem.METRIC))
    }

    @Test
    fun startTimeIsLocalToWhereTheActivityHappened() {
        val start = Instant.parse("2026-12-13T06:30:00Z")
        val berlin = TimeZone.of("Europe/Berlin")
        val today = LocalDate(2026, 12, 13)
        // Recorded in New York (UTC-5): the device's offset wins over the profile zone.
        assertEquals("Today · 01:30", ActivityFormat.startLabel(start, -5 * 3600, berlin, today).english())
        // No offset in the file: fall back to the profile zone.
        assertEquals("Today · 07:30", ActivityFormat.startLabel(start, null, berlin, today).english())
        assertEquals("Yesterday · 07:30", ActivityFormat.startLabel(start, 3600, berlin, LocalDate(2026, 12, 14)).english())
        assertEquals("Sun 13 Dec · 07:30", ActivityFormat.startLabel(start, 3600, berlin, LocalDate(2026, 12, 20)).english())
        assertEquals("Sun 13 Dec 2026 · 07:30", ActivityFormat.startLabel(start, 3600, berlin, LocalDate(2027, 1, 2)).english())
        assertEquals("December 2026", Dates.monthYear(LocalDate(2026, 12, 1)).english())
    }

    @Test
    fun decodesTheReferencePolyline() {
        // The example from Google's polyline algorithm documentation.
        val points = decodePolyline("_p~iF~ps|U_ulLnnqC_mqNvxq`@")
        assertEquals(listOf(38.5 to -120.2, 40.7 to -120.95, 43.252 to -126.453), points)
        assertTrue(decodePolyline("").isEmpty())
        assertTrue(decodePolyline("_p~iF").isEmpty(), "a truncated point is dropped, not invented")
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class ActivitiesViewModelTest {

    @BeforeTest
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun activity(id: String, sport: Sport) = ActivitySummary(
        id = id, sport = sport, subSport = null, name = id, startAt = Instant.parse("2026-12-13T06:30:00Z"),
        utcOffsetS = 3600, elapsedS = 1621.0, movingS = 1560.0, distanceM = 5200.0, avgSpeedMps = 3.33,
        avgHr = 150, totalAscentM = null, trainingLoad = null, polyline = null,
    )

    private class FakeActivities : ActivityRepository {
        val cache = MutableStateFlow<List<ActivitySummary>>(emptyList())
        var syncResult: Outcome<Int> = Outcome.Success(0)
        var importResult: Outcome<ImportSummary> = Outcome.Success(ImportSummary(1, 0, 0, 0, emptyList()))
        val imported = mutableListOf<String>()
        override fun observe(sport: Sport?): Flow<List<ActivitySummary>> =
            cache.map { list -> list.filter { sport == null || it.sport == sport } }
        override fun observeSports(): Flow<Set<Sport>> = cache.map { list -> list.map { it.sport }.toSet() }
        val calls = mutableListOf<String>()
        override suspend fun sync(): Outcome<Int> {
            calls += "sync"
            return syncResult
        }
        override suspend fun fetchFromGarmin(): Boolean {
            calls += "garmin"
            return true
        }
        override suspend fun import(fileName: String, bytes: ByteArray): Outcome<ImportSummary> {
            imported += fileName
            return importResult
        }
        override suspend fun cachedSummary(id: String): ActivitySummary? = null
        override suspend fun cachedDetail(id: String): ActivityDetailBundle? = null
        override suspend fun refreshDetail(id: String): Outcome<ActivityDetailBundle> = error("unused")
    }

    private class FakeProfiles(units: UnitSystem) : ProfileRepository {
        val cache = MutableStateFlow<Profile?>(
            Profile(
                userId = "u1", email = "a@b.c", displayName = "Ada", timezone = "Europe/Belgrade", unitSystem = units,
                birthDate = null, sex = Sex.UNSPECIFIED, heightCm = null, weightKg = null, maxHr = null, maxHrSource = null,
                restingHr = null, restingHrSource = null, preferredRestDays = emptySet(), version = 1,
                updatedAt = Instant.parse("2026-12-13T06:31:00Z"),
            ),
        )
        override fun observe(): Flow<Profile?> = cache
        override suspend fun refresh(): Outcome<Profile> = Outcome.Success(cache.value!!)
        override suspend fun update(draft: ProfileDraft, expectedVersion: Long): Outcome<Profile> = error("unused")
    }

    @Test
    fun showsCachedActivitiesWithFiltersAndTheProfileUnits() = runTest {
        val repo = FakeActivities()
        repo.cache.value = listOf(activity("run", Sport.RUNNING), activity("ride", Sport.CYCLING))
        val vm = ActivitiesViewModel(repo, FakeProfiles(UnitSystem.IMPERIAL), work = Dispatchers.Main)
        val s = vm.state.value
        assertTrue(s.loaded)
        assertEquals(listOf("run", "ride"), s.activities.map { it.id })
        assertEquals(listOf(Sport.RUNNING, Sport.CYCLING), s.sports)
        assertEquals(UnitSystem.IMPERIAL, s.units)
        assertEquals("Europe/Belgrade", s.timezone)

        vm.setFilter(Sport.CYCLING)
        assertEquals(listOf("ride"), vm.state.value.activities.map { it.id })

        // The last ride is deleted elsewhere: the filter resets instead of showing an empty list.
        repo.cache.value = listOf(activity("run", Sport.RUNNING))
        assertNull(vm.state.value.filter)
        assertEquals(listOf("run"), vm.state.value.activities.map { it.id })
    }

    @Test
    fun olderActivitiesComeAsTheListIsScrolled() = runTest {
        val repo = FakeActivities()
        repo.cache.value = List(70) { activity("run-$it", if (it % 2 == 0) Sport.RUNNING else Sport.CYCLING) }
        val vm = ActivitiesViewModel(repo, FakeProfiles(UnitSystem.METRIC), work = Dispatchers.Main)
        assertEquals(30, vm.state.value.activities.size)
        assertTrue(vm.state.value.more)
        vm.more()
        assertEquals(60, vm.state.value.activities.size)
        vm.more()
        assertEquals(70, vm.state.value.activities.size)
        assertFalse(vm.state.value.more)
        vm.more()
        assertEquals(70, vm.state.value.activities.size)

        // Another sport starts from its newest again.
        vm.setFilter(Sport.CYCLING)
        assertEquals(30, vm.state.value.activities.size)
    }

    @Test
    fun offlineSyncKeepsTheListAndSaysSo() = runTest {
        val repo = FakeActivities()
        repo.cache.value = listOf(activity("run", Sport.RUNNING))
        val vm = ActivitiesViewModel(repo, FakeProfiles(UnitSystem.METRIC), work = Dispatchers.Main)
        repo.syncResult = Outcome.Failure(AppError.Network)
        vm.sync()
        assertEquals(ActivitiesViewModel.OFFLINE, vm.state.value.message)
        assertEquals(1, vm.state.value.activities.size)
        assertFalse(vm.state.value.syncing)

        repo.syncResult = Outcome.Success(0)
        vm.sync()
        assertNull(vm.state.value.message, "back online clears the offline note")
        assertEquals(listOf("sync", "sync", "garmin"), repo.calls, "Garmin is asked once the server answers")
    }

    @Test
    fun importReportsWhatHappenedToEachFile() = runTest {
        val repo = FakeActivities()
        val vm = ImportViewModel(repo)
        repo.importResult = Outcome.Success(ImportSummary(2, 1, 0, 3, emptyList()))
        vm.import(PickedFile("export.zip", byteArrayOf(1)))
        assertEquals(listOf("export.zip"), repo.imported)
        assertEquals(
            UiText.Joined(
                listOf(
                    UiText.Counted(Res.plurals.import_imported, 2),
                    UiText.Counted(Res.plurals.import_duplicates, 1),
                    UiText.Counted(Res.plurals.import_skipped, 3),
                ),
            ),
            vm.state.value.message,
        )
        assertFalse(vm.state.value.messageIsError)
        assertFalse(vm.state.value.importing)
    }

    @Test
    fun importMessagesAreErrorsOnlyWhenNothingCameIn() {
        val failed = ImportSummary(0, 0, 1, 0, listOf(ImportProblem("course.fit", "This FIT file is not an activity.")))
        assertEquals(
            UiText.Joined(
                listOf(
                    UiText.Counted(Res.plurals.import_failed, 1),
                    UiText.Plain("course.fit: This FIT file is not an activity."),
                ),
            ) to true,
            ImportViewModel.importMessage(failed),
        )
        assertEquals(
            UiText.Joined(listOf(UiText.Counted(Res.plurals.import_duplicates, 1))) to false,
            ImportViewModel.importMessage(ImportSummary(0, 1, 0, 0, emptyList())),
        )
        assertEquals(uiText(Res.string.import_nothing) to false, ImportViewModel.importMessage(ImportSummary(0, 0, 0, 0, emptyList())))
    }
}
