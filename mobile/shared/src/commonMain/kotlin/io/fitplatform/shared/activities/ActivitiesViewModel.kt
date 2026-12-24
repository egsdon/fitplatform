package io.fitplatform.shared.activities

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.contracts.api.streets.TerritoryNewsDto
import io.fitplatform.domain.ActivityRepository
import io.fitplatform.domain.ActivityStoryRepository
import io.fitplatform.domain.ActivitySummary
import io.fitplatform.domain.AppError
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.ProfileRepository
import io.fitplatform.domain.ServerClock
import io.fitplatform.domain.StreetsRepository
import io.fitplatform.domain.userMessage
import io.fitplatform.shared.UiText
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.activities_offline
import io.fitplatform.shared.trophies.Trophy
import io.fitplatform.shared.trophies.TrophyMath
import io.fitplatform.shared.uiText
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone

data class ActivitiesUiState(
    val activities: List<ActivitySummary> = emptyList(),
    /** False until the cache has been read once; distinguishes "loading" from "no activities". */
    val loaded: Boolean = false,
    /** Older ones are saved too; [ActivitiesViewModel.more] brings the next of them. */
    val more: Boolean = false,
    /** The trophy each run earned, the largest when more. */
    val trophies: Map<String, Trophy> = emptyMap(),
    /** Areas that changed hands lately, and the ids of those that are yours now. */
    val taken: List<TerritoryNewsDto> = emptyList(),
    val held: Set<String> = emptySet(),
    val sports: List<Sport> = emptyList(),
    val filter: Sport? = null,
    /** Only those taken out of the feed. */
    val hidden: Boolean = false,
    /** Whether any were. */
    val anyHidden: Boolean = false,
    val units: UnitSystem = UnitSystem.METRIC,
    /** The profile's IANA zone, for activities whose file had no local time. */
    val timezone: String? = null,
    val syncing: Boolean = false,
    val message: UiText? = null,
    val messageIsError: Boolean = false,
)

class ActivitiesViewModel(
    private val activities: ActivityRepository,
    profiles: ProfileRepository,
    private val work: CoroutineDispatcher = Dispatchers.Default,
    private val streets: StreetsRepository? = null,
    private val story: ActivityStoryRepository? = null,
) : ViewModel() {
    private val _state = MutableStateFlow(ActivitiesUiState())
    val state: StateFlow<ActivitiesUiState> = _state.asStateFlow()
    private val filter = MutableStateFlow<Sport?>(null)
    private val limit = MutableStateFlow(PAGE)
    private val hidden = MutableStateFlow(false)

    /** Whether more were asked for and haven't come yet. */
    private var asking = false

    /** When the town was asked for, and after which run: it is a lot to ask for each time. */
    private var town: Pair<Instant, String?>? = null

    init {
        viewModelScope.launch {
            @OptIn(ExperimentalCoroutinesApi::class)
            combine(filter, limit, hidden, ::Triple)
                .flatMapLatest { (sport, most, hidden) ->
                    if (hidden) activities.observe(sport).map { all -> all.filter { it.hidden } to false }
                    else activities.observeLatest(sport, most).map { it to (it.size >= most) }
                }
                .collect { (list, more) ->
                    asking = false
                    _state.update { it.copy(activities = list, loaded = true, more = more) }
                }
        }
        viewModelScope.launch {
            activities.observeSports().collect { sports ->
                // A filter for a sport that no longer exists (its last activity was deleted) would show nothing.
                if (filter.value != null && filter.value !in sports) setFilter(null)
                _state.update { it.copy(sports = sports.sortedBy(Sport::ordinal)) }
            }
        }
        viewModelScope.launch {
            profiles.observe().collect { p ->
                if (p != null) _state.update { it.copy(units = p.unitSystem, timezone = p.timezone) }
            }
        }
    }

    init {
        if (streets != null) viewModelScope.launch {
            streets.observe().map { t -> t?.territory?.let { now -> now.news to now.areas.filter { it.yours }.mapTo(HashSet()) { it.id } } }.flowOn(work).distinctUntilChanged()
                .collect { now -> _state.update { it.copy(taken = now?.first.orEmpty(), held = now?.second.orEmpty()) } }
        }
        viewModelScope.launch {
            combine(activities.observe(), profiles.observe(), streets?.observe() ?: flowOf(null)) { all, p, town ->
                val zone = p?.timezone?.let { runCatching { TimeZone.of(it) }.getOrNull() } ?: TimeZone.currentSystemDefault()
                val earned = TrophyMath.all(all, zone, p?.unitSystem ?: UnitSystem.METRIC, town)
                earned.mapNotNull { it.runId }.toSet().associateWith { TrophyMath.earnedBy(earned, it).first() }
            }.flowOn(work).distinctUntilChanged().collect { t -> _state.update { it.copy(trophies = t) } }
        }
        viewModelScope.launch {
            activities.observe().map { all -> all.any { it.hidden } }.distinctUntilChanged().collect { any ->
                // The last of them is back: the feed again, not an empty page.
                if (!any) setHidden(false)
                _state.update { it.copy(anyHidden = any) }
            }
        }
    }

    /** The end of the list is near: the next, older ones. */
    fun more() {
        if (asking || !_state.value.more) return
        asking = true
        limit.value += PAGE
    }

    fun setFilter(sport: Sport?) {
        if (sport != filter.value) limit.value = PAGE
        filter.value = sport
        _state.update { it.copy(filter = sport) }
    }

    fun setHidden(only: Boolean) {
        hidden.value = only
        _state.update { it.copy(hidden = only) }
    }

    /** Takes [a] out of the feed, for everyone, or puts it back. It counts as before. */
    fun hide(a: ActivitySummary, away: Boolean) = change { change(a.id, a.name, a.note, away) }

    fun delete(a: ActivitySummary) = change { delete(a.id) }

    private fun change(block: suspend ActivityStoryRepository.() -> Outcome<*>) {
        val repo = story ?: return
        viewModelScope.launch {
            val r = repo.block()
            if (r is Outcome.Failure) _state.update { it.copy(message = UiText.Plain(r.error.userMessage()), messageIsError = true) }
        }
    }

    /**
     * On appear, on resume and on pull-to-refresh: what the server has, then what Garmin has that the server hasn't.
     * Cached activities stay visible while it runs.
     */
    fun sync() {
        if (_state.value.syncing) return
        _state.update { it.copy(syncing = true) }
        viewModelScope.launch {
            val result = activities.sync()
            if (result is Outcome.Success) activities.fetchFromGarmin()
            _state.update { s ->
                when (result) {
                    is Outcome.Success -> s.copy(syncing = false, message = s.message.takeUnless { s.messageIsError && it == OFFLINE })
                    is Outcome.Failure -> s.copy(
                        syncing = false,
                        message = if (result.error == AppError.Network) OFFLINE else UiText.Plain(result.error.userMessage()),
                        messageIsError = true,
                    )
                }
            }
            if (result is Outcome.Success) askTown()
        }
    }

    private suspend fun askTown() {
        val newest = activities.observe().first().filter { it.sport == Sport.RUNNING && it.polyline != null }.maxByOrNull { it.startAt }?.id ?: return
        val now = ServerClock.now()
        if (town?.let { (at, run) -> run == newest && now - at < TOWN_EVERY } == true) return
        town = now to newest
        if (streets?.refresh() is Outcome.Failure) town = null
    }

    fun dismissMessage() = _state.update { it.copy(message = null) }

    companion object {
        /** How many are read from the phone at a time. */
        const val PAGE = 30
        private val TOWN_EVERY = 15.minutes
        val OFFLINE: UiText = uiText(Res.string.activities_offline)
    }
}
