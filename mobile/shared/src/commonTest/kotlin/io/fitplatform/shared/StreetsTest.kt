package io.fitplatform.shared

import io.fitplatform.contracts.api.streets.StreetsStatus
import io.fitplatform.contracts.api.streets.TownStreetsDto
import io.fitplatform.domain.AppError
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.StreetsRepository
import io.fitplatform.shared.streets.StreetsMath
import io.fitplatform.shared.streets.StreetsViewModel
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain

@OptIn(ExperimentalCoroutinesApi::class)
class StreetsTest {
    private class FakeStreets(var answer: Outcome<TownStreetsDto>) : StreetsRepository {
        val saved = MutableStateFlow<TownStreetsDto?>(null)
        var asked = 0
        override fun observe() = saved
        override suspend fun refresh(): Outcome<TownStreetsDto> {
            asked++
            (answer as? Outcome.Success)?.let { saved.value = it.value }
            return answer
        }
    }

    private val main = StandardTestDispatcher()
    private val town = TownStreetsDto(StreetsStatus.READY, "Town", totalM = 1000, ranM = 250, ran = listOf("_p~iF~ps|U_ulLnnqC"), left = listOf("_mqNvxq`@_ulLnnqC", "_p~iF~ps|U_ulLnnqC"))

    @BeforeTest
    fun setUp() = Dispatchers.setMain(main)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun it_asks_again_until_the_streets_are_here_and_then_stops() = runTest(main) {
        val repo = FakeStreets(Outcome.Success(TownStreetsDto(StreetsStatus.LOOKING, "Town")))
        val vm = StreetsViewModel(repo, YearProfiles(), main)
        runCurrent()
        assertEquals(StreetsStatus.LOOKING, vm.state.value.town?.status)
        assertNull(vm.state.value.bounds)
        repo.answer = Outcome.Success(town)
        advanceTimeBy(16_000)
        assertEquals(1 to 2, vm.state.value.let { it.ran?.segments?.size to it.left?.segments?.size })
        assertNotNull(vm.state.value.bounds)
        advanceTimeBy(60_000)
        assertEquals(2, repo.asked)
    }

    @Test
    fun offline_the_saved_town_stays_and_without_one_it_says_why() = runTest(main) {
        val repo = FakeStreets(Outcome.Failure(AppError.Network))
        val empty = StreetsViewModel(repo, YearProfiles(), main)
        runCurrent()
        assertNotNull(empty.state.value.error)
        repo.saved.value = town
        val vm = StreetsViewModel(repo, YearProfiles(), main)
        runCurrent()
        assertEquals("Town", vm.state.value.town?.town)
        assertNull(vm.state.value.error)
    }

    @Test
    fun the_share_is_never_rounded_up() {
        fun of(ran: Int) = StreetsMath.percent(TownStreetsDto(StreetsStatus.READY, totalM = 100_000, ranM = ran))
        assertEquals(listOf("0", "8.4", "8", "42", "99", "100"), listOf(0, 8_490, 8_000, 42_900, 99_990, 100_000).map(::of))
    }
}
