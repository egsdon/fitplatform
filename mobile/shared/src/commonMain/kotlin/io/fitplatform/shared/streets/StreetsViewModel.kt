package io.fitplatform.shared.streets

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.contracts.api.streets.StreetsStatus
import io.fitplatform.contracts.api.streets.TownStreetsDto
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.ProfileRepository
import io.fitplatform.domain.StreetsRepository
import io.fitplatform.domain.userMessage
import io.fitplatform.shared.activities.MapBounds
import io.fitplatform.shared.activities.RouteGeometry
import io.fitplatform.shared.activities.decodePolyline
import kotlin.math.floor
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

data class StreetsState(
    val town: TownStreetsDto? = null,
    /** The streets run, and those left, each as one set of lines; null for none. */
    val ran: RouteGeometry? = null,
    val left: RouteGeometry? = null,
    /** Those that are yours now, and of them the ones you run often. */
    val held: RouteGeometry? = null,
    val often: RouteGeometry? = null,
    /** What the others in town hold. */
    val rivals: RouteGeometry? = null,
    /** All of the town, whichever of the two is shown. */
    val bounds: MapBounds? = null,
    val units: UnitSystem = UnitSystem.METRIC,
    val error: String? = null,
    /** Asking the server to play, or to stop. */
    val sharing: Boolean = false,
    val sharingError: String? = null,
)

/** Your town, street by street: the saved copy at once, then the server's; asked again while the streets are looked up. */
class StreetsViewModel(
    private val streets: StreetsRepository,
    profiles: ProfileRepository,
    work: CoroutineDispatcher = Dispatchers.Default,
) : ViewModel() {
    private val _state = MutableStateFlow(StreetsState())
    val state: StateFlow<StreetsState> = _state.asStateFlow()

    init {
        viewModelScope.launch { profiles.observe().filterNotNull().collect { p -> _state.update { it.copy(units = p.unitSystem) } } }
        viewModelScope.launch {
            streets.observe().filterNotNull().map { t ->
                val ran = lines(t.ran)
                val left = lines(t.left)
                StreetsState(t, ran, left, lines(t.territory?.held.orEmpty()), lines(t.territory?.often.orEmpty()), lines(t.territory?.others.orEmpty().flatMap { it.held }), MapBounds.around(listOfNotNull(ran, left)))
            }.flowOn(work).collect { v -> _state.update { v.copy(units = it.units, sharing = it.sharing) } }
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

    fun share(on: Boolean) {
        if (_state.value.sharing) return
        _state.update { it.copy(sharing = true, sharingError = null) }
        viewModelScope.launch {
            val r = streets.share(on)
            _state.update { it.copy(sharing = false, sharingError = (r as? Outcome.Failure)?.error?.userMessage()) }
        }
    }

    private fun lines(encoded: List<String>): RouteGeometry? {
        val points = encoded.flatMap { line -> decodePolyline(line) + null }
        return if (points.isEmpty()) null else RouteGeometry.of(points)
    }

    private companion object {
        const val AGAIN_MS = 15_000L
        const val ASKED = 20
    }
}

internal object StreetsMath {
    /** "8.4", "42": how much of the town, never rounded up to what isn't run yet. */
    fun percent(t: TownStreetsDto): String {
        if (t.totalM <= 0) return "0"
        val tenths = floor(t.ranM * 1000.0 / t.totalM).toInt()
        return if (tenths >= 100 || tenths % 10 == 0) "${tenths / 10}" else "${tenths / 10}.${tenths % 10}"
    }
}
