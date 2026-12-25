package io.fitplatform.shared

import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.contracts.api.streets.AreaDto
import io.fitplatform.contracts.api.streets.StreetOwnerDto
import io.fitplatform.contracts.api.streets.StreetRouteDto
import io.fitplatform.contracts.api.streets.StreetRoutesDto
import io.fitplatform.contracts.api.streets.StreetsStatus
import io.fitplatform.contracts.api.streets.TerritoryDto
import io.fitplatform.contracts.api.streets.TownStreetsDto
import io.fitplatform.domain.AppError
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.StreetsRepository
import io.fitplatform.shared.streets.Gpx
import io.fitplatform.shared.streets.StreetRouteViewModel
import io.fitplatform.shared.streets.StreetsMath
import io.fitplatform.shared.streets.StreetsViewModel
import io.fitplatform.shared.streets.TerritoryState
import io.fitplatform.shared.streets.TerritoryViewModel
import io.fitplatform.shared.streets.moves
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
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
        var routes: Outcome<StreetRoutesDto> = Outcome.Success(StreetRoutesDto())
        val lengths = mutableListOf<Int>()
        override suspend fun routes(meters: Int, loose: Boolean) = routes.also { lengths += meters }
        override suspend fun routeTo(area: String) = routes.also { areas += area }
        val areas = mutableListOf<String>()
        override suspend fun share(on: Boolean): Outcome<TownStreetsDto> = refresh(true)
        override suspend fun refresh(left: Boolean): Outcome<TownStreetsDto> {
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
    fun a_route_is_looked_up_for_each_length_and_another_one_goes_round() = runTest(main) {
        val repo = FakeStreets(Outcome.Success(town))
        repo.routes = Outcome.Success(StreetRoutesDto(listOf(StreetRouteDto(8100, 7000, "_p~iF~ps|U_ulLnnqC"), StreetRouteDto(7900, 6000, "_mqNvxq`@_ulLnnqC"))))
        val vm = StreetRouteViewModel(repo, YearProfiles())
        runCurrent()
        assertEquals(listOf(8000), repo.lengths)
        assertEquals(8100, vm.state.value.now?.meters)
        vm.another()
        assertEquals(7900, vm.state.value.now?.meters)
        vm.another()
        assertEquals(8100, vm.state.value.now?.meters)
        repo.routes = Outcome.Failure(AppError.Network)
        vm.pick(12)
        runCurrent()
        assertNull(vm.state.value.route)
        assertNotNull(vm.state.value.error)
        repo.routes = Outcome.Success(StreetRoutesDto())
        vm.pick(12)
        runCurrent()
        assertNull(vm.state.value.error, "the same length again after a failure")
        assertEquals(listOf(8000, 12_000, 12_000), repo.lengths)
    }

    @Test
    fun a_tap_picks_the_area_it_falls_in_and_the_one_ahead_leads() = runTest(main) {
        val ana = StreetOwnerDto("Ana", heldM = 900, areas = 1, slot = 2)
        val yours = AreaDto("a", "Main", "_atqG_gayB?o}@o}@??n}@n}@?", 500, 300, yours = true, streets = emptyList())
        val hers = AreaDto("b", "Hill", "_atqGoecyB?o}@o}@??n}@n}@?", 900, 0, yours = false, owner = 0, heldM = 900, streets = emptyList())
        val nobodys = AreaDto("c", null, "o_vqG_gayB?o}@o}@??n}@n}@?", 400, 0, yours = false, streets = emptyList())
        val vm = TerritoryViewModel(FakeStreets(Outcome.Success(town.copy(territory = TerritoryDto(sharing = true, heldM = 300, others = listOf(ana), areas = listOf(yours, hers, nobodys))))), YearProfiles(), main)
        runCurrent()
        fun s() = vm.state.value
        assertEquals(listOf("Ana", null), s().holders.map { it.name })
        assertEquals(listOf(TerritoryState.YOU, 2, null), s().shapes.map { s().slotOf(it.area) })
        vm.tap(45.005, 20.015)
        assertEquals("b", s().picked)
        vm.tap(45.005, 20.005)
        assertEquals("a", s().picked)
        vm.tap(45.005, 20.005)
        assertNull(s().picked, "a second tap lets go")
        vm.tap(46.0, 20.0)
        assertNull(s().picked)
        assertEquals(20.02, s().bounds!!.east, 0.0001)
        assertEquals(45.01, s().bounds!!.north, 0.0001, "only what someone holds")
    }

    @Test
    fun what_is_at_risk_comes_first_and_then_the_closest_to_be_won() {
        val shape = "_atqG_gayB?o}@o}@??n}@n}@?"
        val s = TerritoryState.of(
            town.copy(
                territory = TerritoryDto(
                    others = listOf(StreetOwnerDto("Ana", heldM = 900, areas = 1)),
                    areas = listOf(
                        AreaDto("safe", line = shape, totalM = 500, yoursM = 400, yours = true, heldM = 400),
                        AreaDto("hers", line = shape, totalM = 900, yoursM = 850, owner = 0, heldM = 900),
                        AreaDto("free", line = shape, totalM = 600, yoursM = 80),
                        AreaDto("far", line = shape, totalM = 600),
                        AreaDto("shaky", line = shape, totalM = 500, yoursM = 300, yours = true, heldM = 300, atRisk = true),
                    ),
                ),
            ),
        )
        assertEquals(listOf("shaky" to 0, "hers" to 50, "free" to 120), s.moves().map { it.area.id to it.meters })
        assertEquals("50 m", s.moves()[1].far(UnitSystem.METRIC).english(), "not 0.1 km, or 0.0")
        val shaky = s.shapes.last()
        assertEquals(listOf("shaky", "shaky", "hers"), s.copy(shapes = s.shapes + shaky + shaky).moves().map { it.area.id }, "one to win as well")
    }

    @Test
    fun the_way_to_an_area_asks_for_it_and_no_length() = runTest(main) {
        val repo = FakeStreets(Outcome.Success(town))
        repo.routes = Outcome.Success(StreetRoutesDto(listOf(StreetRouteDto(3100, 700, "_p~iF~ps|U_ulLnnqC"))))
        val vm = StreetRouteViewModel(repo, YearProfiles(), area = "b")
        runCurrent()
        assertEquals(listOf("b"), repo.areas)
        assertEquals(emptyList(), repo.lengths)
        assertEquals(700, vm.state.value.now?.newM)
    }

    @Test
    fun the_file_has_every_corner_in_order() {
        val gpx = Gpx.of("8 km new", listOf(44.8 to 10.35, 44.81 to 10.36))
        assertTrue(gpx.indexOf("lat=\"44.8\" lon=\"10.35\"") in 1 until gpx.indexOf("lat=\"44.81\" lon=\"10.36\""))
        assertEquals(2, gpx.split("<trkpt").size - 1)
        assertTrue("<trk><name>8 km new</name>" in gpx && gpx.trim().endsWith("</gpx>"))
    }

    @Test
    fun the_share_is_never_rounded_up() {
        fun of(ran: Int) = StreetsMath.percent(TownStreetsDto(StreetsStatus.READY, totalM = 100_000, ranM = ran))
        assertEquals(listOf("0", "8.4", "8", "42", "99", "100"), listOf(0, 8_490, 8_000, 42_900, 99_990, 100_000).map(::of))
    }
}
