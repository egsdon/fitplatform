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
import io.fitplatform.domain.userMessage
import io.fitplatform.shared.UiText
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.activities_offline
import io.fitplatform.shared.uiText
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ActivitiesUiState(
    val activities: List<ActivitySummary> = emptyList(),
    /** False until the cache has been read once; distinguishes "loading" from "no activities". */
    val loaded: Boolean = false,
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
) : ViewModel() {
    private val _state = MutableStateFlow(ActivitiesUiState())
    val state: StateFlow<ActivitiesUiState> = _state.asStateFlow()
    private val filter = MutableStateFlow<Sport?>(null)

    init {
        viewModelScope.launch {
            @OptIn(ExperimentalCoroutinesApi::class)
            filter.flatMapLatest { activities.observe(it) }.collect { list ->
                _state.update { it.copy(activities = list, loaded = true) }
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

    fun setFilter(sport: Sport?) {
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
        val OFFLINE: UiText = uiText(Res.string.activities_offline)
    }
}
