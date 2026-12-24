package io.fitplatform.shared

import io.fitplatform.contracts.api.streets.RunStreetsDto
import io.fitplatform.contracts.api.streets.StreetRoutesDto
import io.fitplatform.contracts.api.streets.StreetsStatus
import io.fitplatform.contracts.api.streets.TakenStreetDto
import io.fitplatform.contracts.api.streets.TownStreetsDto
import io.fitplatform.domain.AppError
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.StreetsRepository
import io.fitplatform.shared.activities.AfterRun
import io.fitplatform.shared.activities.AfterRunViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What the page says once a run is done. */
@OptIn(ExperimentalCoroutinesApi::class)
class AfterRunTest {
    private val main = StandardTestDispatcher()

    @BeforeTest
    fun before() = Dispatchers.setMain(main)

    @AfterTest
    fun after() = Dispatchers.resetMain()

    private val run = aRun("r", "2026-12-24T06:00:00Z").copy(distanceM = 6_040.0, polyline = "_c`cGowmyBo}@o}@")

    private inner class Repo(val town: Outcome<TownStreetsDto> = Outcome.Success(TownStreetsDto(StreetsStatus.READY))) : StreetsRepository {
        val answer = CompletableDeferred<Outcome<RunStreetsDto>>()
        val asked = mutableListOf<String>()
        override fun observe() = MutableStateFlow<TownStreetsDto?>(null)
        override suspend fun refresh(left: Boolean) = town.also { asked += "town" }
        override suspend fun share(on: Boolean) = error("unused")
        override suspend fun routes(meters: Int, loose: Boolean): Outcome<StreetRoutesDto> = error("unused")
        override suspend fun ofRun(id: String): Outcome<RunStreetsDto> {
            asked += id
            return answer.await()
        }
    }

    private fun vm(repo: Repo) = AfterRunViewModel("r", FakeActivities(run), repo, flowOf(null)) { _, _, _ -> UiText.Plain("Longest run this year") }

    @Test
    fun the_numbers_are_there_at_once_and_the_signs_when_the_server_has_them() = runTest(main) {
        val repo = Repo()
        val vm = vm(repo)
        runCurrent()
        assertEquals("r", vm.state.value.run?.id)
        assertTrue(vm.state.value.points > 0)
        assertNull(vm.state.value.sign)
        assertEquals("Nice run!" to "Longest run this year", vm.state.value.said())
        assertEquals(listOf("town", "r"), repo.asked, "the town first: its picture shows the new street")
        repo.answer.complete(Outcome.Success(RunStreetsDto(listOf(TakenStreetDto("Station Street", 400, "Ana"), TakenStreetDto("Mill Street", 200)), listOf("River Road"))))
        runCurrent()
        assertEquals("Station Street", vm.state.value.sign?.name)
        assertEquals(listOf("Mill Street"), vm.state.value.more.map { it.name })
        assertEquals("You took 2 streets" to "And saved River Road", vm.state.value.said())
    }

    @Test
    fun a_server_that_has_none_changes_nothing() = runTest(main) {
        val repo = Repo()
        val vm = vm(repo)
        repo.answer.complete(Outcome.Failure(AppError.NotFound))
        runCurrent()
        assertNotNull(vm.state.value.run)
        assertEquals("Nice run!" to "Longest run this year", vm.state.value.said())
    }

    @Test
    fun no_street_changed_hands_no_ceremony() {
        fun said(vararg saved: String, took: List<TakenStreetDto> = emptyList()) = AfterRun(run = run, streets = RunStreetsDto(took, saved.toList())).said()
        assertEquals("Nice run!" to null, said())
        assertEquals("Nice run!" to "You saved River Road", said("River Road"))
        assertEquals("Nice run!" to "You saved River Road and 2 more", said("River Road", "Mill Street", "Station Street"))
        assertEquals("You took a street" to null, said(took = listOf(TakenStreetDto("Mill Street", 200))))
    }

    @Test
    fun a_walk_asks_for_no_streets() = runTest(main) {
        val repo = Repo()
        val walk = run.copy(sport = io.fitplatform.contracts.api.activity.Sport.WALKING)
        val vm = AfterRunViewModel("r", FakeActivities(walk), repo, flowOf(null)) { _, _, _ -> null }
        runCurrent()
        assertEquals("Nice work!" to null, vm.state.value.said())
        assertTrue(repo.asked.isEmpty())
    }

    private fun AfterRun.said() = title().english() to line()?.english()
}
