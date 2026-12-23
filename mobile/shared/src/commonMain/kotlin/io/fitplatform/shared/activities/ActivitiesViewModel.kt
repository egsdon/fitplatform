package io.fitplatform.shared.activities

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.domain.ActivityRepository
import io.fitplatform.domain.ActivitySummary
import io.fitplatform.domain.AppError
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.ProfileRepository
import io.fitplatform.domain.StreetsRepository
import io.fitplatform.domain.userMessage
import io.fitplatform.domain.ServerClock
import io.fitplatform.shared.UiText
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.activities_offline
import io.fitplatform.shared.trophies.Trophy
import io.fitplatform.shared.trophies.TrophyMath
import io.fitplatform.shared.uiText
import kotlin.time.Duration.Companion.days
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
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
    /** All of about the last month, whatever the filter; [FeedMonth] tells of them. */
    val recent: List<ActivitySummary> = emptyList(),
    val sports: List<Sport> = emptyList(),
    val filter: Sport? = null,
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
    streets: StreetsRepository? = null,
) : ViewModel() {
    private val _state = MutableStateFlow(ActivitiesUiState())
    val state: StateFlow<ActivitiesUiState> = _state.asStateFlow()
    private val filter = MutableStateFlow<Sport?>(null)
    private val limit = MutableStateFlow(PAGE)

    /** Whether more were asked for and haven't come yet. */
    private var asking = false

    init {
        viewModelScope.launch {
            @OptIn(ExperimentalCoroutinesApi::class)
            combine(filter, limit) { sport, most -> sport to most }
                .flatMapLatest { (sport, most) -> activities.observeLatest(sport, most).map { it to (it.size >= most) } }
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
        viewModelScope.launch {
            combine(activities.observe(), profiles.observe(), streets?.observe() ?: flowOf(null)) { all, p, town ->
                val zone = p?.timezone?.let { runCatching { TimeZone.of(it) }.getOrNull() } ?: TimeZone.currentSystemDefault()
                val earned = TrophyMath.all(all, zone, p?.unitSystem ?: UnitSystem.METRIC, town)
                val since = ServerClock.now() - 32.days
                earned.mapNotNull { it.runId }.toSet().associateWith { TrophyMath.earnedBy(earned, it).first() } to all.filter { it.startAt >= since }
            }.flowOn(work).distinctUntilChanged().collect { (t, recent) -> _state.update { it.copy(trophies = t, recent = recent) } }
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
        }
    }

    fun dismissMessage() = _state.update { it.copy(message = null) }

    companion object {
        /** How many are read from the phone at a time. */
        const val PAGE = 30
        val OFFLINE: UiText = uiText(Res.string.activities_offline)
    }
}
