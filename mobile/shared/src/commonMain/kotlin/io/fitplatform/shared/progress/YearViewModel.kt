package io.fitplatform.shared.progress

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.domain.ActivityRepository
import io.fitplatform.domain.ProfileRepository
import io.fitplatform.domain.ServerClock
import io.fitplatform.domain.StreetsRepository
import io.fitplatform.shared.activities.RouteGeometry
import io.fitplatform.shared.film.YearFilm
import io.fitplatform.shared.trophies.TrophyMath
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock

data class YearState(
    val loading: Boolean = true,
    /** The years with a run, newest first. */
    val years: List<Int> = emptyList(),
    /** The year shown; null for every year. */
    val year: Int? = null,
    /** Null when there is no run at all. */
    val running: YearRunning? = null,
    /** The runs of [year] with a route, for the full-screen map. */
    val routes: List<RouteGeometry> = emptyList(),
    /** Those of [routes] around where most start: what one picture can show. */
    val nearby: List<RouteGeometry> = emptyList(),
    /** The bar picked on the chart; until you pick, the one going on or the largest. */
    val selected: Int? = null,
    val units: UnitSystem = UnitSystem.METRIC,
    /** [year] as a video; null for every year, or with too few runs for one. */
    val film: YearFilm? = null,
    /** Null with too few runs outdoors. */
    val poster: YearPoster? = null,
)

/** Your year: the year's running added up, from the runs on the phone, so it is there offline too. */
class YearViewModel(
    activities: ActivityRepository,
    profiles: ProfileRepository,
    private val clock: Clock = ServerClock,
    private val zone: TimeZone = TimeZone.currentSystemDefault(),
    streets: StreetsRepository? = null,
) : ViewModel() {
    private val _state = MutableStateFlow(YearState())
    val state: StateFlow<YearState> = _state.asStateFlow()

    /** What was picked: nothing yet (the newest year), a year, or every year. */
    private data class Choice(val year: Int?)
    private val choice = MutableStateFlow<Choice?>(null)

    private class Shown(val years: List<Int>, val year: Int?, val running: YearRunning?, val routes: List<RouteGeometry>, val nearby: List<RouteGeometry>, val film: YearFilm?, val poster: YearPoster?)

    init {
        viewModelScope.launch { profiles.observe().filterNotNull().collect { p -> _state.update { it.copy(units = p.unitSystem) } } }
        viewModelScope.launch {
            val units = profiles.observe().map { it?.unitSystem ?: UnitSystem.METRIC }.distinctUntilChanged()
            combine(activities.observe(Sport.RUNNING), choice, units, streets?.observe() ?: flowOf(null)) { runs, c, unit, town ->
                val years = YearMath.years(runs, zone)
                val year = if (c == null) years.firstOrNull() else c.year
                val today = clock.now().toLocalDateTime(zone).date
                val mapped = YearMath.withRoutes(runs, year, zone)
                val routes = mapped.map { it.second }
                val running = YearMath.running(runs, year, zone, today)
                val film = running?.let { YearFilm.of(runs, it, TrophyMath.all(runs, zone, unit, town).count { t -> t.on?.year == year }, zone, today) }
                Shown(years, year, running, routes, nearby(routes), film, YearPoster.of(mapped))
            }.flowOn(Dispatchers.Default).collect { v ->
                _state.update { s ->
                    val same = s.year == v.year && s.running?.periods?.size == v.running?.periods?.size
                    s.copy(
                        loading = false, years = v.years, year = v.year, running = v.running,
                        routes = v.routes, nearby = v.nearby, film = v.film, poster = v.poster, selected = s.selected.takeIf { same },
                    )
                }
            }
        }
    }

    /** Shows [year], or every year for null. */
    fun choose(year: Int?) {
        if (choice.value?.year == year && choice.value != null) return
        choice.value = Choice(year)
    }

    fun select(index: Int) = _state.update { it.copy(selected = index) }
}
