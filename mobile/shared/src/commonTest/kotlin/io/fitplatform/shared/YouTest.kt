package io.fitplatform.shared

import io.fitplatform.contracts.api.activity.EffortType
import io.fitplatform.contracts.api.activity.PersonalRecordDto
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.progress.ProgressDto
import io.fitplatform.domain.ActivitySummary
import io.fitplatform.domain.AppError
import kotlin.time.Clock
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.ProgressRepository
import io.fitplatform.shared.progress.YouViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.TimeZone
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class YouViewModelTest {
    @BeforeTest
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private object March : Clock {
        override fun now() = Instant.parse("2026-03-15T10:00:00Z")
    }

    private fun run(id: String, at: String, km: Double) = ActivitySummary(
        id = id, sport = Sport.RUNNING, subSport = null, name = id, startAt = Instant.parse(at), utcOffsetS = 0,
        elapsedS = 1800.0, movingS = 1800.0, distanceM = km * 1000, avgSpeedMps = 3.0, avgHr = null, totalAscentM = null, trainingLoad = null, polyline = null,
    )

    private fun record(id: String) = PersonalRecordDto(EffortType.KM_5, 1500.0, id, id, Instant.parse("2026-01-10T07:00:00Z"))

    private class Saved(val copy: ProgressDto?, val answer: Outcome<ProgressDto>) : ProgressRepository {
        override suspend fun cached(weeks: Int) = copy
        override suspend fun progress(weeks: Int) = answer
    }

    private fun page(vararg runs: ActivitySummary, progress: ProgressRepository = Saved(null, Outcome.Failure(AppError.Network))) =
        YouViewModel(FakeActivities(*runs), FakeProfiles(), progress, clock = March, zone = TimeZone.UTC)

    @Test
    fun `it opens on the newest year and goes to the others and no further`() = runTest {
        val vm = page(run("a", "2026-01-10T07:00:00Z", 10.0), run("b", "2026-03-10T07:00:00Z", 5.0), run("c", "2024-05-10T07:00:00Z", 7.0))
        var s = vm.state.first { !it.loading }
        assertEquals(listOf(2026, 2024), s.years)
        assertEquals(2026, s.year)
        assertTrue(s.thisYear)
        assertEquals(2, s.runs)
        assertEquals(15_000.0, s.meters, 0.001)
        assertEquals(setOf("a", "b"), s.sky.stars.map { it.id }.toSet())
        assertTrue(s.ranLastWeek.not())

        vm.go(1)
        s = vm.state.first { it.year == 2024 }
        assertFalse(s.thisYear)
        assertEquals(listOf("c"), s.sky.stars.map { it.id })
        vm.go(1)
        assertEquals(2024, vm.state.value.year)
        vm.go(-1)
        vm.go(-1)
        assertEquals(2026, vm.state.first { it.year == 2026 }.year)
    }

    @Test
    fun `the last month with a run is chosen until another is`() = runTest {
        // The middle of March, without a run in it yet.
        val vm = page(run("a", "2026-01-10T07:00:00Z", 10.0), run("b", "2026-02-10T07:00:00Z", 5.0), run("c", "2024-05-10T07:00:00Z", 7.0))
        assertEquals(1, vm.state.first { !it.loading }.month)
        vm.chooseMonth(0)
        assertEquals(0, vm.state.first { it.month == 0 }.month)
        vm.go(1)
        assertEquals(4, vm.state.first { it.year == 2024 }.month)
        vm.go(-1)
        assertEquals(1, vm.state.first { it.year == 2026 }.month)
    }

    @Test
    fun `last week is offered once it had a run`() = runTest {
        // The 15th is a Sunday: last week is the 2nd to the 8th.
        assertTrue(page(run("a", "2026-03-08T07:00:00Z", 10.0)).state.first { !it.loading }.ranLastWeek)
        assertFalse(page(run("a", "2026-03-09T07:00:00Z", 10.0)).state.first { !it.loading }.ranLastWeek)
        assertFalse(page(run("a", "2026-03-01T07:00:00Z", 10.0)).state.first { !it.loading }.ranLastWeek)
    }

    @Test
    fun `without a run the sky is empty`() = runTest {
        val s = page().state.first { !it.loading }
        assertNull(s.year)
        assertEquals(0, s.runs)
        assertNull(s.month)
        assertTrue(s.sky.stars.isEmpty())
    }

    @Test
    fun `records come from the saved copy at once and stay without a connection`() = runTest {
        val saved = aProgress(12).copy(records = listOf(record("saved")))
        assertEquals(listOf("saved"), page(progress = Saved(saved, Outcome.Failure(AppError.Network))).state.value.records.map { it.activityId })
        val fresh = aProgress(12).copy(records = listOf(record("fresh")))
        assertEquals(listOf("fresh"), page(progress = Saved(saved, Outcome.Success(fresh))).state.value.records.map { it.activityId })
    }
}
