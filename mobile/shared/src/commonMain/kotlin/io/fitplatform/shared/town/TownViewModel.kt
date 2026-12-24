package io.fitplatform.shared.town

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.streets.StreetRouteDto
import io.fitplatform.contracts.api.streets.StreetsStatus
import io.fitplatform.contracts.api.streets.TownStreetsDto
import io.fitplatform.domain.ActivityRepository
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.ServerClock
import io.fitplatform.domain.StreetsRepository
import io.fitplatform.domain.userMessage
import io.fitplatform.shared.activities.RouteGeometry
import io.fitplatform.shared.activities.decodePolyline
import io.fitplatform.shared.widget.HomeWidgets
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The loop for today. */
internal sealed interface LoopNow {
    /** None asked for, none that long, or it couldn't be asked. */
    data object None : LoopNow
    data object Looking : LoopNow
    data class Found(val route: StreetRouteDto, val line: RouteGeometry?) : LoopNow
}

internal data class TownState(
    /** Whether the phone was asked for its saved town: until then nothing is said about it. */
    val read: Boolean = false,
    val town: TownStreetsDto? = null,
    val shape: TownShape? = null,
    val loop: LoopNow = LoopNow.None,
    /** Whether today said how long a loop it wants, or that it wants none; until then one may still come. */
    val told: Boolean = false,
    /** How far you usually run; null before the first run. */
    val usualM: Int? = null,
    /** Why there is no town to show. */
    val error: String? = null,
)

/** The first page: the last saved town at once, the server's behind it, and a loop past the streets about to go. */
internal class TownViewModel(
    private val streets: StreetsRepository,
    activities: ActivityRepository,
    private val clock: Clock = ServerClock,
    work: CoroutineDispatcher = Dispatchers.Default,
    private val widgets: HomeWidgets? = null,
    /** Without Plus the server sends no territory. */
    locked: Flow<Boolean> = flowOf(false),
    /** Has the next recording follow this way; null for none. */
    private val follow: (StreetRouteDto?) -> Unit,
) : ViewModel() {
    private val _state = MutableStateFlow(TownState())
    val state: StateFlow<TownState> = _state.asStateFlow()
    private val runs = activities.observe(Sport.RUNNING).stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private var looking: Job? = null
    private var askedAt: Instant? = null
    private var askedAfter: String? = null

    /** A loop is the same as long as the same streets are loose. */
    private data class Ask(val meters: Int, val loose: List<String>)
    private var wanted: Int? = null
    private var asked: Ask? = null
    private var asking: Job? = null

    init {
        viewModelScope.launch {
            streets.observe().map { t -> t to t?.let(TownShape::of) }.flowOn(work).collect { (town, shape) ->
                _state.update { it.copy(read = true, town = town, shape = shape, error = it.error.takeIf { town == null }) }
                find()
                widgets?.update()
            }
        }
        viewModelScope.launch { runs.filterNotNull().collect { list -> _state.update { it.copy(usualM = Tonight.usual(list)) } } }
        // Plus bought, or run out: the server has another answer.
        viewModelScope.launch {
            locked.distinctUntilChanged().drop(1).collect {
                looking?.cancel()
                looking = null
                askedAt = null
                look()
            }
        }
    }

    /** The page shows. The server is asked every now and then, and after a new run; again and again while it looks the streets up. */
    fun look() {
        find()
        if (looking?.isActive == true) return
        looking = viewModelScope.launch {
            val newest = runs.filterNotNull().first().firstOrNull()?.id
            if (newest == askedAfter && askedAt?.let { clock.now() - it < ENOUGH } == true) return@launch
            repeat(TIMES) {
                when (val r = streets.refresh(left = false)) {
                    is Outcome.Failure -> return@launch _state.update { if (it.town == null) it.copy(error = r.error.userMessage()) else it }
                    is Outcome.Success -> {
                        askedAt = clock.now()
                        askedAfter = newest
                        if (r.value.status != StreetsStatus.LOOKING) return@launch
                    }
                }
                delay(AGAIN)
            }
        }
    }

    /** A loop of about [meters], as today asks for; null for none. */
    fun want(meters: Int?) {
        wanted = meters
        _state.update { it.copy(told = true) }
        find()
    }

    fun runLoop() = follow((_state.value.loop as? LoopNow.Found)?.route)

    /** Wherever you like: also after a loop was looked at. */
    fun justRun() = follow(null)

    private fun find() {
        val town = _state.value.town?.takeIf { it.status == StreetsStatus.READY }
        // Part of Plus, as the territory is.
        val ask = wanted?.let { m -> town?.territory?.let { t -> Ask(m, t.loose.map { it.name }) } }
        if (ask == asked) return
        asked = ask
        asking?.cancel()
        _state.update { it.copy(loop = if (ask == null) LoopNow.None else LoopNow.Looking) }
        if (ask == null) return
        asking = viewModelScope.launch {
            val loop = when (val r = streets.routes(ask.meters, loose = true)) {
                is Outcome.Success -> r.value.routes.firstOrNull()?.let { LoopNow.Found(it, RouteGeometry.of(decodePolyline(it.line))) }
                is Outcome.Failure -> null.also { asked = null }
            }
            _state.update { it.copy(loop = loop ?: LoopNow.None) }
        }
    }

    private companion object {
        val ENOUGH = 10.minutes
        val AGAIN = 15.seconds
        const val TIMES = 20
    }
}
