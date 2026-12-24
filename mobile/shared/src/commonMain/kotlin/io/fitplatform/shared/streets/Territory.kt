package io.fitplatform.shared.streets

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.contracts.api.streets.AreaDto
import io.fitplatform.contracts.api.streets.StreetsStatus
import io.fitplatform.contracts.api.streets.TerritoryDto
import io.fitplatform.contracts.api.streets.TownStreetsDto
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.ProfileRepository
import io.fitplatform.domain.StreetsRepository
import io.fitplatform.shared.activities.MapBounds
import io.fitplatform.shared.activities.RouteGeometry
import io.fitplatform.shared.activities.decodePolyline
import io.fitplatform.shared.reminders.StreetNews
import io.fitplatform.domain.userMessage
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** An area with its edge as places on earth; the last one is the first again. */
data class AreaShape(val area: AreaDto, val edge: List<Pair<Double, Double>>) {
    /** Whether a place is inside: a line from it to the side crosses the edge an odd number of times. */
    fun holds(lat: Double, lng: Double): Boolean = edge.zipWithNext().count { (a, b) ->
        (a.first > lat) != (b.first > lat) && lng < (b.second - a.second) * (lat - a.first) / (b.first - a.first) + a.second
    } % 2 == 1
}

/** One who holds streets here: you, or [TerritoryDto.others] in their order. [slot] picks their colour; null for you. */
data class Holder(val name: String?, val slot: Int?, val heldM: Int, val areas: Int, val lines: RouteGeometry?)

data class TerritoryState(
    val town: TownStreetsDto? = null,
    val shapes: List<AreaShape> = emptyList(),
    /** Everyone who holds something, and you, the one with the most first. */
    val holders: List<Holder> = emptyList(),
    /** What is anyone's, or all of the town. */
    val bounds: MapBounds? = null,
    /** The id of the area looked at. */
    val picked: String? = null,
    val units: UnitSystem = UnitSystem.METRIC,
    val error: String? = null,
    /** Asking the server to play, or to stop. */
    val sharing: Boolean = false,
    val sharingError: String? = null,
) {
    val territory: TerritoryDto? get() = town?.territory
    val area: AreaShape? get() = shapes.firstOrNull { it.area.id == picked }

    /** Whose an area is, as [Holder.slot]; [YOU] for you, null for nobody. */
    fun slotOf(a: AreaDto): Int? = if (a.yours) YOU else a.owner?.let { territory?.others?.getOrNull(it)?.slot }

    companion object {
        const val YOU = -1
    }
}

/** Who holds which part of your town: the saved copy at once, then the server's. */
class TerritoryViewModel(
    private val streets: StreetsRepository,
    profiles: ProfileRepository,
    private val work: CoroutineDispatcher = Dispatchers.Default,
    news: StreetNews? = null,
) : ViewModel() {
    private val _state = MutableStateFlow(TerritoryState())
    val state: StateFlow<TerritoryState> = _state.asStateFlow()

    init {
        // Seen here, so no note about it later.
        if (news != null) viewModelScope.launch { streets.observe().filterNotNull().collect { news.seenInApp(it.territory) } }
        viewModelScope.launch { profiles.observe().filterNotNull().collect { p -> _state.update { it.copy(units = p.unitSystem) } } }
        viewModelScope.launch {
            streets.observe().filterNotNull().map(::worked).flowOn(work).collect { v -> _state.update { it.copy(town = v.town, shapes = v.shapes, holders = v.holders, bounds = v.bounds, error = null) } }
        }
        viewModelScope.launch {
            repeat(ASKED) {
                when (val r = streets.refresh()) {
                    is Outcome.Failure -> return@launch _state.update { if (it.town == null) it.copy(error = r.error.userMessage()) else it }
                    is Outcome.Success -> if (r.value.status != StreetsStatus.LOOKING) return@launch
                }
                delay(AGAIN_MS)
            }
        }
    }

    /** The area at a place on the map; the one picked already, or none there, picks nothing. */
    fun tap(lat: Double, lng: Double) = _state.update { s -> s.copy(picked = s.shapes.firstOrNull { it.holds(lat, lng) }?.area?.id.takeIf { it != s.picked }) }

    fun unpick() = _state.update { it.copy(picked = null) }

    fun share(on: Boolean) {
        if (_state.value.sharing) return
        _state.update { it.copy(sharing = true, sharingError = null) }
        viewModelScope.launch {
            val r = streets.share(on)
            _state.update { it.copy(sharing = false, sharingError = (r as? Outcome.Failure)?.error?.userMessage()) }
        }
    }

    private fun worked(t: TownStreetsDto): TerritoryState {
        val now = t.territory ?: return TerritoryState(t)
        val shapes = now.areas.map { AreaShape(it, decodePolyline(it.line)) }.filter { it.edge.size > 3 }
        val you = Holder(null, null, now.heldM, now.areas.count { it.yours }, lines(now.held))
        val held = shapes.filter { it.area.yours || it.area.owner != null }
        return TerritoryState(
            t, shapes,
            holders = (now.others.map { Holder(it.name, it.slot, it.heldM, it.areas, lines(it.held)) } + you).sortedWith(compareByDescending<Holder> { it.areas }.thenByDescending { it.heldM }),
            bounds = MapBounds.around(held.ifEmpty { shapes }.mapNotNull { RouteGeometry.of(it.edge) }),
        )
    }

    private fun lines(encoded: List<String>): RouteGeometry? = encoded.flatMap { line -> decodePolyline(line) + null }.takeIf { it.isNotEmpty() }?.let(RouteGeometry::of)

    private companion object {
        const val AGAIN_MS = 15_000L
        const val ASKED = 20
    }
}
