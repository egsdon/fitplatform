package io.fitplatform.shared

import io.fitplatform.contracts.api.streets.AreaDto
import io.fitplatform.contracts.api.streets.AreaStreetDto
import io.fitplatform.contracts.api.streets.StreetDto
import io.fitplatform.contracts.api.streets.StreetsStatus
import io.fitplatform.contracts.api.streets.TerritoryDto
import io.fitplatform.contracts.api.streets.TownStreetsDto
import io.fitplatform.designsystem.SignState
import io.fitplatform.domain.AppError
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.StreetsRepository
import io.fitplatform.shared.town.StreetViewModel
import io.fitplatform.shared.town.litLamps
import io.fitplatform.shared.town.sign
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull

@OptIn(ExperimentalCoroutinesApi::class)
class StreetViewModelTest {
    private val main = StandardTestDispatcher()
    private val name = "Rruga \"Nëna Terezë\" / 2"
    private val street = StreetDto(name, emptyList(), 400, days = listOf(3, 9, 29), yours = true, daysLeft = 0, rival = "Ana", rivalNeeds = 2)

    private inner class Repo(val answer: Outcome<StreetDto>) : StreetsRepository {
        val town = MutableStateFlow<TownStreetsDto?>(null)
        override fun observe() = town
        override suspend fun refresh(left: Boolean) = error("unused")
        override suspend fun share(on: Boolean) = error("unused")
        override suspend fun routes(meters: Int, loose: Boolean) = error("unused")
        override suspend fun street(name: String): Outcome<StreetDto> {
            assertEquals(this@StreetViewModelTest.name, name)
            return answer
        }
    }

    @BeforeTest
    fun setUp() = Dispatchers.setMain(main)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun area(id: String, vararg streets: String) = AreaDto(id = id, line = "", totalM = 1000, streets = streets.map { AreaStreetDto(it) })

    @Test
    fun the_way_there_leads_to_the_area_that_has_the_street() = runTest(main) {
        val repo = Repo(Outcome.Success(street))
        repo.town.value = TownStreetsDto(StreetsStatus.READY, "Town", territory = TerritoryDto(areas = listOf(area("0_0", "Hill"), area("0_1", "Main", name))))
        val vm = StreetViewModel(name, repo)
        runCurrent()
        assertEquals(street, vm.state.value.street)
        assertEquals("0_1", vm.state.value.area)
        repo.town.value = TownStreetsDto(StreetsStatus.READY, "Town", territory = TerritoryDto(areas = listOf(area("0_0", "Hill"))))
        runCurrent()
        assertNull(vm.state.value.area, "no area, no way")
    }

    @Test
    fun without_a_connection_it_says_so() = runTest(main) {
        val vm = StreetViewModel(name, Repo(Outcome.Failure(AppError.Network)))
        runCurrent()
        assertNull(vm.state.value.street)
        assertNotNull(vm.state.value.error)
    }

    @Test
    fun a_lamp_burns_for_each_day_and_the_oldest_goes_out_next_while_the_street_is_yours() {
        assertEquals(listOf(3, 9, 29), street.litLamps().filter { it.lit }.map { it.daysAgo })
        assertEquals(listOf(29), street.litLamps().filter { it.next }.map { it.daysAgo })
        assertEquals(emptyList(), street.copy(yours = false, daysLeft = null).litLamps().filter { it.next })
        assertEquals(30, StreetDto(name, emptyList(), 400).litLamps().size)
    }

    @Test
    fun the_sign_hangs_loose_when_the_street_is_about_to_go() {
        assertEquals(SignState.Loose, street.sign())
        assertEquals(SignState.Yours, street.copy(daysLeft = 20).sign())
        assertEquals(SignState.Loose, street.copy(daysLeft = 20, rivalNeeds = 1).sign())
        assertIs<SignState.Theirs>(street.copy(yours = false, daysLeft = null, owner = "Ana", slot = 1, needs = 2).sign())
        assertEquals(SignState.Nobody, street.copy(yours = false, daysLeft = null, needs = 1).sign())
    }
}
