package io.fitplatform.shared

import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.journey.CityDto
import io.fitplatform.contracts.api.journey.JourneyDto
import io.fitplatform.contracts.api.journey.JourneyStopDto
import io.fitplatform.contracts.api.journey.LetterDto
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.domain.AppError
import io.fitplatform.domain.JourneyRepository
import io.fitplatform.domain.Outcome
import io.fitplatform.shared.journey.JourneyMath
import io.fitplatform.shared.journey.JourneyViewModel
import io.fitplatform.shared.journey.wayLeft
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain

@OptIn(ExperimentalCoroutinesApi::class)
class JourneyTest {
    private val journey = JourneyDto(
        "j", "Alpha", "Delta", Instant.parse("2026-12-10T00:00:00Z"), 30_000, "",
        listOf("Bravo" to 8_000, "Charlie" to 12_000, "Delta" to 30_000).map { (n, m) -> JourneyStopDto(n, "Land", 0.0, 0.0, m) },
    )

    @Test
    fun runsSinceItBeganCarryYouPastTheTowns() {
        val runs = listOf(
            aRun("late", "2026-12-14T06:00:00Z").copy(distanceM = 7_000.0),
            aRun("before", "2026-12-09T06:00:00Z").copy(distanceM = 50_000.0),
            aRun("first", "2026-12-11T06:00:00Z").copy(distanceM = 6_000.0),
            aRun("ride", "2026-12-12T06:00:00Z").copy(distanceM = 40_000.0, sport = Sport.CYCLING),
            aRun("unknown", "2026-12-12T07:00:00Z").copy(distanceM = null),
        )
        val now = JourneyMath.now(journey, runs)
        assertEquals(13_000.0, now.run)
        // One run may pass two towns.
        assertEquals(listOf("Bravo" to "late", "Charlie" to "late"), now.postcards.map { it.stop.name to it.run.id })
        assertEquals(listOf("Delta"), now.ahead.map { it.name })
        assertEquals(17_000.0, now.left)
        assertFalse(now.arrived)

        val there = JourneyMath.now(journey, runs + aRun("last", "2026-12-15T06:00:00Z").copy(distanceM = 20_000.0))
        assertTrue(there.arrived && there.ahead.isEmpty())
        assertEquals(1f, there.share)
        assertEquals("last", there.postcards.last().run.id)
    }

    @Test
    fun theRoadBehindYouEndsWhereYouAre() {
        val road = listOf(0.0 to 0.0, 0.0 to 1.0, 0.0 to 4.0)
        assertEquals(listOf(0.0 to 0.0, 0.0 to 0.0), JourneyMath.gone(road, 0f))
        assertEquals(listOf(0.0 to 0.0, 0.0 to 1.0, 0.0 to 2.0), JourneyMath.gone(road, 0.5f))
        assertEquals(road, JourneyMath.gone(road, 1f))
    }

    @Test
    fun theWayLeftIsExactOnlyCloseBy() {
        assertEquals("243 km", wayLeft(243_400.0, UnitSystem.METRIC).english())
        assertEquals(true, wayLeft(8_400.0, UnitSystem.METRIC).english().startsWith("8.4"))
        assertEquals("0 km", wayLeft(0.0, UnitSystem.METRIC).english())
    }

    private class FakeJourneys(var onServer: List<JourneyDto>, val next: JourneyDto) : JourneyRepository {
        val saved = MutableStateFlow<List<JourneyDto>?>(null)
        var fail: AppError? = null
        override fun observe() = saved
        override suspend fun refresh(): Outcome<Unit> = fail?.let { Outcome.Failure(it) } ?: Outcome.Success(Unit).also { saved.value = onServer }
        override suspend fun cities(query: String) = Outcome.Success(listOf(CityDto("c", query.ifEmpty { "Capital" }, "Land", 0.0, 0.0)))
        override suspend fun start(cityId: String): Outcome<Unit> {
            fail?.let { return Outcome.Failure(it) }
            onServer = listOf(next)
            return refresh()
        }
        override suspend fun giveUp(id: String): Outcome<Unit> {
            onServer = onServer.filterNot { it.id == id }
            return refresh()
        }
        override suspend fun letter(planId: String): Outcome<LetterDto?> = Outcome.Success(null)
        override suspend fun writeLetter(planId: String, text: String): Outcome<LetterDto?> = Outcome.Success(null)
    }

    @Test
    fun aCityIsPickedAndTheRunsMoveYouThere() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        try {
            val repo = FakeJourneys(emptyList(), journey)
            val vm = JourneyViewModel(repo, FakeActivities(aRun("a", "2026-12-11T06:00:00Z").copy(distanceM = 9_000.0)), YearProfiles(), UnconfinedTestDispatcher(testScheduler))
            assertFalse(vm.state.value.choosing, "nothing to choose before it is known whether there is one")
            vm.refresh()
            assertTrue(vm.state.value.choosing)
            vm.search("")
            assertEquals(listOf("Capital"), vm.state.value.cities?.map { it.name })
            vm.search("Del")
            advanceUntilIdle()
            assertEquals(listOf("Del"), vm.state.value.cities?.map { it.name })

            repo.fail = AppError.Network
            vm.start(vm.state.value.cities!!.first())
            assertTrue(vm.state.value.choosing && vm.state.value.message != null && !vm.state.value.busy)
            repo.fail = null
            vm.start(vm.state.value.cities!!.first())
            assertFalse(vm.state.value.choosing)
            assertEquals("Bravo", vm.state.value.current?.postcards?.single()?.stop?.name)

            vm.giveUp()
            assertTrue(vm.state.value.choosing)
        } finally {
            Dispatchers.resetMain()
        }
    }
}
