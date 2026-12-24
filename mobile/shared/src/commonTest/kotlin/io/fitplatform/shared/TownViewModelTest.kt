package io.fitplatform.shared

import io.fitplatform.contracts.api.streets.LooseStreetDto
import io.fitplatform.contracts.api.streets.StreetOwnerDto
import io.fitplatform.contracts.api.streets.StreetRouteDto
import io.fitplatform.contracts.api.streets.StreetRoutesDto
import io.fitplatform.contracts.api.streets.StreetsStatus
import io.fitplatform.contracts.api.streets.TerritoryDto
import io.fitplatform.contracts.api.streets.TownStreetsDto
import io.fitplatform.domain.AppError
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.StreetsRepository
import io.fitplatform.shared.town.LoopNow
import io.fitplatform.shared.town.TownShape
import io.fitplatform.shared.town.TownViewModel
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain

@OptIn(ExperimentalCoroutinesApi::class)
class TownViewModelTest {
    private val main = StandardTestDispatcher()
    private val line = "_atqG_gayB?o}@o}@?"
    private fun loose(name: String, days: Int = 0) = LooseStreetDto(name, days, null, 45.0, 20.0, listOf(line))
    private fun town(vararg loose: LooseStreetDto) = TownStreetsDto(StreetsStatus.READY, "Town", ran = listOf(line), territory = TerritoryDto(heldM = 500, streets = 3, held = listOf(line), loose = loose.toList()))

    private inner class Repo(var answer: Outcome<TownStreetsDto>) : StreetsRepository {
        val saved = MutableStateFlow<TownStreetsDto?>(null)
        var asked = 0
        val loops = mutableListOf<Pair<Int, CompletableDeferred<Outcome<StreetRoutesDto>>>>()
        override fun observe() = saved
        override suspend fun refresh(left: Boolean): Outcome<TownStreetsDto> {
            assertEquals(false, left, "this page never draws what isn't run")
            asked++
            (answer as? Outcome.Success)?.let { saved.value = it.value }
            return answer
        }
        override suspend fun share(on: Boolean) = error("unused")
        override suspend fun routes(meters: Int, loose: Boolean): Outcome<StreetRoutesDto> {
            assertTrue(loose)
            return CompletableDeferred<Outcome<StreetRoutesDto>>().also { loops += meters to it }.await()
        }
    }

    private object Now : Clock {
        var at = Instant.parse("2026-12-09T10:00:00Z")
        override fun now() = at
    }

    private val followed = mutableListOf<StreetRouteDto?>()
    private fun vm(repo: Repo, activities: FakeActivities = FakeActivities(), locked: Flow<Boolean> = flowOf(false)) = TownViewModel(repo, activities, Now, main, locked = locked) { followed += it }
    private fun loop(meters: Int) = Outcome.Success(StreetRoutesDto(listOf(StreetRouteDto(meters, 0, line, saves = listOf("Main")))))

    @BeforeTest
    fun setUp() = Dispatchers.setMain(main)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun the_saved_town_shows_without_a_connection() = runTest(main) {
        val repo = Repo(Outcome.Failure(AppError.Network))
        val vm = vm(repo)
        runCurrent()
        assertTrue(vm.state.value.read)
        assertNull(vm.state.value.town)
        repo.saved.value = town(loose("Main"))
        vm.look()
        runCurrent()
        assertEquals("Town", vm.state.value.town?.town)
        assertNotNull(vm.state.value.shape)
        assertNull(vm.state.value.error, "what there is, is shown")
    }

    @Test
    fun without_a_saved_town_it_says_why_there_is_none() = runTest(main) {
        val vm = vm(Repo(Outcome.Failure(AppError.Network)))
        vm.look()
        runCurrent()
        assertNotNull(vm.state.value.error)
    }

    @Test
    fun the_server_is_asked_again_after_a_while_or_a_run() = runTest(main) {
        val repo = Repo(Outcome.Success(town()))
        val runs = FakeActivities(aRun("a", "2026-12-08T07:00:00Z"))
        val vm = vm(repo, runs)
        repeat(3) { vm.look(); runCurrent() }
        assertEquals(1, repo.asked)
        runs.cache.value = listOf(aRun("b", "2026-12-09T07:00:00Z")) + runs.cache.value
        runCurrent()
        vm.look()
        runCurrent()
        assertEquals(2, repo.asked)
        Now.at += 11.minutes
        vm.look()
        runCurrent()
        assertEquals(3, repo.asked)
    }

    @Test
    fun while_the_streets_are_looked_up_it_asks_every_quarter_of_a_minute() = runTest(main) {
        val repo = Repo(Outcome.Success(TownStreetsDto(StreetsStatus.LOOKING, "Town")))
        val vm = vm(repo)
        vm.look()
        runCurrent()
        advanceTimeBy(31_000)
        assertEquals(3, repo.asked)
        repo.answer = Outcome.Success(town())
        advanceTimeBy(60_000)
        assertEquals(4, repo.asked)
        assertEquals(StreetsStatus.READY, vm.state.value.town?.status)
    }

    @Test
    fun a_loop_is_asked_for_once_and_again_when_other_streets_are_loose() = runTest(main) {
        val repo = Repo(Outcome.Success(town(loose("Main"))))
        val vm = vm(repo)
        vm.want(5000)
        runCurrent()
        assertEquals(0, repo.loops.size, "no town yet")
        vm.look()
        runCurrent()
        assertEquals(LoopNow.Looking, vm.state.value.loop)
        repo.loops.single().second.complete(loop(5100))
        runCurrent()
        assertEquals(5100, assertIs<LoopNow.Found>(vm.state.value.loop).route.meters)
        repeat(2) { vm.want(5000); runCurrent() }
        repo.saved.value = town(loose("Main", days = 1))
        runCurrent()
        assertEquals(1, repo.loops.size)
        repo.saved.value = town(loose("Main"), loose("Hill"))
        runCurrent()
        assertEquals(listOf(5000, 5000), repo.loops.map { it.first })
    }

    @Test
    fun an_answer_for_another_length_is_dropped() = runTest(main) {
        val repo = Repo(Outcome.Success(town()))
        val vm = vm(repo)
        vm.look()
        vm.want(5000)
        runCurrent()
        vm.want(8000)
        runCurrent()
        repo.loops[0].second.complete(loop(5000))
        runCurrent()
        assertEquals(LoopNow.Looking, vm.state.value.loop)
        repo.loops[1].second.complete(Outcome.Success(StreetRoutesDto()))
        runCurrent()
        assertEquals(LoopNow.None, vm.state.value.loop, "none that long")
        vm.want(null)
        runCurrent()
        assertEquals(LoopNow.None, vm.state.value.loop)
    }

    @Test
    fun a_loop_that_failed_is_asked_for_again_with_the_next_look() = runTest(main) {
        val repo = Repo(Outcome.Success(town()))
        val vm = vm(repo)
        vm.look()
        vm.want(5000)
        runCurrent()
        repo.loops[0].second.complete(Outcome.Failure(AppError.Network))
        runCurrent()
        assertEquals(LoopNow.None, vm.state.value.loop)
        vm.look()
        runCurrent()
        assertEquals(2, repo.loops.size)
    }

    @Test
    fun the_recording_follows_the_loop_and_just_running_follows_nothing() = runTest(main) {
        val repo = Repo(Outcome.Success(town()))
        val vm = vm(repo)
        vm.look()
        vm.want(5000)
        runCurrent()
        repo.loops[0].second.complete(loop(5000))
        runCurrent()
        vm.runLoop()
        vm.justRun()
        assertEquals(listOf(line, null), followed.map { it?.line })
    }

    @Test
    fun without_plus_it_is_your_own_town_and_no_loop_is_asked_for() = runTest(main) {
        val own = town().copy(territory = null)
        val repo = Repo(Outcome.Success(own))
        val vm = vm(repo)
        vm.look()
        vm.want(5000)
        runCurrent()
        assertEquals(LoopNow.None, vm.state.value.loop)
        assertEquals(0, repo.loops.size, "the server would refuse")
        assertEquals(own.ran, vm.state.value.shape!!.mine.map(::encodePolyline), "the streets you ran are lit")
        assertNotEquals(TownShape.of(own), TownShape.of(own.copy(ran = listOf(line, line))), "a new run is drawn")
        repo.saved.value = town()
        runCurrent()
        assertEquals(1, repo.loops.size, "with Plus")
    }

    @Test
    fun whoever_just_bought_plus_has_the_territory_at_once() = runTest(main) {
        val repo = Repo(Outcome.Success(town().copy(territory = null)))
        val locked = MutableStateFlow(true)
        val vm = vm(repo, locked = locked)
        vm.look()
        runCurrent()
        assertNull(vm.state.value.town!!.territory)
        repo.answer = Outcome.Success(town())
        locked.value = false
        runCurrent()
        assertEquals(2, repo.asked)
        assertNotNull(vm.state.value.town!!.territory)
        vm.look()
        runCurrent()
        assertEquals(2, repo.asked, "and then as seldom as before")
    }

    @Test
    fun the_usual_run_comes_from_the_runs_on_the_phone() = runTest(main) {
        val vm = vm(Repo(Outcome.Success(town())), FakeActivities(aRun("a", "2026-12-08T07:00:00Z")))
        runCurrent()
        assertEquals(5600, vm.state.value.usualM)
    }

    @Test
    fun the_town_is_looked_at_where_the_signs_are_and_else_where_you_ran() {
        val far = town(loose("Main").copy(lat = 45.2, lng = 20.2))
        assertEquals(listOf(45.2 to 20.2), TownShape.of(far)!!.places(far.territory!!.loose))
        val at = TownShape.of(far)!!.places(emptyList()).single()
        assertTrue(at.first in 45.0..45.02 && at.second in 20.0..20.02, "$at")
        assertNull(TownShape.of(TownStreetsDto(StreetsStatus.NO_RUNS)))
        val others = TownShape.of(town().copy(territory = TerritoryDto(others = listOf(StreetOwnerDto("Ana", 500, listOf(line), slot = 2)))))!!
        assertEquals(listOf("Ana" to 2), others.others.map { it.name to it.slot })
    }
}
