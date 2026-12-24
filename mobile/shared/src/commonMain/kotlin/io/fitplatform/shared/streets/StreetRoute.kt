package io.fitplatform.shared.streets

import androidx.compose.runtime.Composable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.contracts.api.streets.StreetRouteDto
import io.fitplatform.contracts.api.streets.StreetRoutesDto
import io.fitplatform.contracts.units.Units
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.ProfileRepository
import io.fitplatform.domain.StreetsRepository
import io.fitplatform.domain.userMessage
import io.fitplatform.shared.activities.RouteGeometry
import io.fitplatform.shared.activities.decodePolyline
import io.fitplatform.shared.record.RunRecorder
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class StreetRouteState(
    val units: UnitSystem = UnitSystem.METRIC,
    /** The distances to pick from, in [units], and the one picked. */
    val lengths: List<Int> = emptyList(),
    val length: Int = 0,
    val busy: Boolean = true,
    val routes: List<StreetRouteDto> = emptyList(),
    val shown: Int = 0,
    val route: RouteGeometry? = null,
    val error: String? = null,
) {
    val now: StreetRouteDto? get() = routes.getOrNull(shown)
}

/** A loop through streets you haven't run, as long as you like. */
class StreetRouteViewModel(private val streets: StreetsRepository, private val profiles: ProfileRepository, private val recorder: RunRecorder? = null, /** An area of the territory to go through, instead of a length. */ private val area: String? = null) : ViewModel() {
    private val _state = MutableStateFlow(StreetRouteState())
    val state: StateFlow<StreetRouteState> = _state.asStateFlow()
    private var looking: Job? = null

    init {
        viewModelScope.launch {
            val units = profiles.observe().filterNotNull().first().unitSystem
            _state.update { it.copy(units = units, lengths = if (units == UnitSystem.IMPERIAL) listOf(2, 3, 5, 6, 8, 10) else listOf(3, 5, 8, 10, 12, 15)) }
            if (area == null) pick(_state.value.lengths[2]) else look { routeTo(area) }
        }
    }

    fun pick(length: Int) {
        val s = _state.value
        if (s.length == length && s.error == null) return
        val meters = (length * if (s.units == UnitSystem.IMPERIAL) Units.METERS_PER_MILE else Units.METERS_PER_KM).roundToInt()
        _state.update { it.copy(length = length) }
        look { routes(meters) }
    }

    private fun look(ask: suspend StreetsRepository.() -> Outcome<StreetRoutesDto>) {
        _state.update { it.copy(busy = true, error = null) }
        looking?.cancel()
        looking = viewModelScope.launch {
            when (val r = streets.ask()) {
                is Outcome.Success -> _state.update { it.copy(busy = false, routes = r.value.routes) }
                is Outcome.Failure -> _state.update { it.copy(busy = false, routes = emptyList(), error = r.error.userMessage()) }
            }
            show(0)
        }
    }

    fun another() = _state.value.let { s -> if (s.routes.size > 1) show((s.shown + 1) % s.routes.size) }

    /** The next recording follows the route shown. */
    fun run() { _state.value.now?.let { recorder?.followWay(it.line, it.streets, it.saves) } }

    private fun show(index: Int) = _state.update { s -> s.copy(shown = index, route = s.routes.getOrNull(index)?.let { RouteGeometry.of(decodePolyline(it.line)) }) }
}

internal object Gpx {
    /** [line] as a file a watch can follow. [name] holds only letters, digits, points and spaces. */
    fun of(name: String, line: List<Pair<Double, Double>>): String = buildString {
        append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        append("<gpx version=\"1.1\" creator=\"FitPlatform\" xmlns=\"http://www.topografix.com/GPX/1/1\">\n")
        append("<metadata><name>$name</name></metadata>\n<trk><name>$name</name><trkseg>\n")
        line.forEach { (lat, lng) -> append("<trkpt lat=\"$lat\" lon=\"$lng\"/>\n") }
        append("</trkseg></trk>\n</gpx>\n")
    }
}

/** Hands a GPX file to Garmin Connect, which can send it to the watch; without that app, to one you pick. False when it couldn't. */
fun interface GpxSharer {
    suspend fun share(name: String, gpx: String): Boolean
}

@Composable
expect fun rememberGpxSharer(): GpxSharer
