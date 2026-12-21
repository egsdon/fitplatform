package io.fitplatform.shared.progress

import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.domain.ActivityRepository
import io.fitplatform.shared.activities.RouteGeometry
import io.fitplatform.shared.activities.decodePolyline
import io.fitplatform.shared.trophies.TrophyBook
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import kotlin.math.PI
import kotlin.math.cos
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.contracts.api.progress.ProgressDto
import io.fitplatform.domain.AppError
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.ProfileRepository
import io.fitplatform.domain.ProgressRepository
import io.fitplatform.domain.userMessage
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What the running chart shows a week by. */
enum class VolumeMeasure { TIME, DISTANCE }

data class ProgressState(
    val weeks: Int = 12,
    val loading: Boolean = true,
    /** The last one fetched, for any range: kept while another loads or a fetch fails. */
    val progress: ProgressDto? = null,
    val error: String? = null,
    /** No connection: [progress] is the copy saved on this device. */
    val offline: Boolean = false,
    val units: UnitSystem = UnitSystem.METRIC,
    val measure: VolumeMeasure = VolumeMeasure.DISTANCE,
    val name: String = "",
    /** The runs of these weeks around where you usually start, for the map. */
    val routes: List<RouteGeometry> = emptyList(),
    /** The week picked on the running chart, by index; the last one until you pick. */
    val selectedWeek: Int? = null,
    /** The day picked on the load chart, by index; today until you pick. */
    val selectedDay: Int? = null,
    /** How far you have run this year; null before your first run. */
    val thisYear: Double? = null,
    /** Trophies earned, and how many there are; null until worked out. */
    val trophies: Pair<Int, Int>? = null,
)

/** The routes that start within 8 km of the place most of them start at: one map can show those. */
internal fun nearby(routes: List<RouteGeometry>): List<RouteGeometry> {
    fun close(a: RouteGeometry, b: RouteGeometry): Boolean {
        val north = (a.start.first - b.start.first) * 111.2
        val east = (a.start.second - b.start.second) * 111.2 * cos(a.start.first * PI / 180)
        return north * north + east * east <= 64
    }
    val home = routes.maxByOrNull { a -> routes.count { close(a, it) } } ?: return emptyList()
    return routes.filter { close(home, it) }
}

/** The Progress tab: your running over 12, 26 or 52 weeks. The saved copy shows at once, then the server's each time the tab opens. */
class ProgressViewModel(
    private val repo: ProgressRepository,
    profiles: ProfileRepository,
    activities: ActivityRepository? = null,
    trophies: TrophyBook? = null,
) : ViewModel() {
    private val _state = MutableStateFlow(ProgressState())
    val state: StateFlow<ProgressState> = _state.asStateFlow()
    private var fetch: Job? = null

    init {
        viewModelScope.launch { profiles.observe().filterNotNull().collect { p -> _state.update { it.copy(units = p.unitSystem, name = p.displayName.trim()) } } }
        if (activities != null) {
            viewModelScope.launch {
                combine(activities.observe(Sport.RUNNING), _state.map { it.progress?.weeks?.firstOrNull()?.startsOn }.distinctUntilChanged()) { runs, from ->
                    if (from == null) return@combine emptyList()
                    val since = from.atStartOfDayIn(TimeZone.currentSystemDefault())
                    nearby(runs.filter { it.startAt >= since && it.polyline != null }.take(MOST_ROUTES).mapNotNull { RouteGeometry.of(decodePolyline(it.polyline!!)) })
                }.flowOn(Dispatchers.Default).collect { routes -> _state.update { it.copy(routes = routes) } }
            }
            viewModelScope.launch {
                activities.observe(Sport.RUNNING).map { runs ->
                    if (runs.isEmpty()) return@map null
                    val zone = TimeZone.currentSystemDefault()
                    val year = Clock.System.now().toLocalDateTime(zone).year
                    runs.filter { YearMath.dayOf(it, zone).year == year }.sumOf { it.distanceM ?: 0.0 }
                }.flowOn(Dispatchers.Default).collect { m -> _state.update { it.copy(thisYear = m) } }
            }
        }
        if (trophies != null) {
            viewModelScope.launch { trophies.observe().collect { all -> _state.update { it.copy(trophies = all.count { t -> t.earned } to all.size) } } }
        }
        refresh()
    }

    fun refresh() {
        val weeks = _state.value.weeks
        _state.update { it.copy(loading = true, error = null) }
        fetch?.cancel()
        fetch = viewModelScope.launch {
            if (_state.value.progress?.weeks?.size != weeks) repo.cached(weeks)?.let(::show)
            when (val r = repo.progress(weeks)) {
                is Outcome.Success -> {
                    show(r.value)
                    _state.update { it.copy(loading = false, offline = false) }
                }
                is Outcome.Failure -> _state.update { s ->
                    val saved = r.error == AppError.Network && s.progress?.weeks?.size == weeks
                    s.copy(loading = false, offline = saved, error = if (saved) null else r.error.userMessage())
                }
            }
        }
    }

    /** What was picked on a chart stays picked while the chart is of the same days. */
    private fun show(p: ProgressDto) = _state.update { s ->
        val same = s.progress?.let { it.asOf == p.asOf && it.weeks.size == p.weeks.size } == true
        s.copy(progress = p, selectedWeek = s.selectedWeek.takeIf { same }, selectedDay = s.selectedDay.takeIf { same })
    }

    /** The time Garmin predicts for [distanceMeters], as you copied it from your watch; null takes it away. */
    fun setGarminPrediction(distanceMeters: Double, seconds: Int?) {
        viewModelScope.launch {
            when (val r = repo.setGarminPrediction(distanceMeters, seconds)) {
                is Outcome.Success -> _state.update { it.copy(progress = it.progress?.copy(garminPredictions = r.value), error = null) }
                is Outcome.Failure -> _state.update { it.copy(error = r.error.userMessage()) }
            }
        }
    }

    fun setRange(weeks: Int) {
        if (weeks == _state.value.weeks || weeks !in ProgressDto.RANGES) return
        _state.update { it.copy(weeks = weeks) }
        refresh()
    }

    fun setMeasure(measure: VolumeMeasure) = _state.update { it.copy(measure = measure) }

    fun selectWeek(index: Int) = _state.update { it.copy(selectedWeek = index) }

    fun selectDay(index: Int) = _state.update { it.copy(selectedDay = index) }

    private companion object {
        /** More than this many lines on one small map say nothing new. */
        const val MOST_ROUTES = 120
    }
}
