package io.fitplatform.shared.journey

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.journey.CityDto
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.domain.ActivityRepository
import io.fitplatform.domain.JourneyRepository
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.ProfileRepository
import io.fitplatform.domain.userMessage
import io.fitplatform.shared.UiText
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class JourneyUiState(
    val loaded: Boolean = false,
    /** The newest one, under way or arrived; null without any. */
    val current: JourneyNow? = null,
    /** Those before it, newest first. */
    val earlier: List<JourneyNow> = emptyList(),
    val units: UnitSystem = UnitSystem.METRIC,
    /** Picking a city though there is a journey. */
    val picking: Boolean = false,
    val query: String = "",
    /** The cities to pick from; null until they are known. */
    val cities: List<CityDto>? = null,
    /** The road there is being looked up. */
    val busy: Boolean = false,
    val message: UiText? = null,
) {
    val choosing: Boolean get() = loaded && (current == null || picking)
}

/** Running to a real city: how far along the road the runs on this phone add up to. */
class JourneyViewModel(
    private val journeys: JourneyRepository,
    activities: ActivityRepository,
    profiles: ProfileRepository,
    work: CoroutineDispatcher = Dispatchers.Default,
) : ViewModel() {
    private val _state = MutableStateFlow(JourneyUiState())
    val state: StateFlow<JourneyUiState> = _state.asStateFlow()
    private var search: Job? = null

    init {
        viewModelScope.launch { profiles.observe().filterNotNull().collect { p -> _state.update { it.copy(units = p.unitSystem) } } }
        viewModelScope.launch {
            combine(journeys.observe(), activities.observe(Sport.RUNNING)) { all, runs -> all?.map { JourneyMath.now(it, runs) } }.flowOn(work).collect { all ->
                if (all != null) _state.update { it.copy(loaded = true, current = all.firstOrNull(), earlier = all.drop(1)) }
            }
        }
    }

    fun refresh() {
        viewModelScope.launch {
            val r = journeys.refresh()
            // Never fetched and out of reach: say so instead of waiting for ever.
            if (r is Outcome.Failure) _state.update { if (it.loaded) it else it.copy(message = UiText.Plain(r.error.userMessage())) }
        }
    }

    fun pick(on: Boolean) {
        _state.update { it.copy(picking = on, message = null) }
        if (on) search("")
    }

    /** Asks a moment after the last letter, so typing a name asks once or twice. */
    fun search(query: String) {
        val typed = query.isNotEmpty()
        _state.update { it.copy(query = query) }
        search?.cancel()
        search = viewModelScope.launch {
            if (typed) delay(TYPING_MS)
            when (val r = journeys.cities(query.trim())) {
                is Outcome.Success -> _state.update { it.copy(cities = r.value) }
                is Outcome.Failure -> _state.update { it.copy(message = UiText.Plain(r.error.userMessage())) }
            }
        }
    }

    fun start(city: CityDto) = change({ journeys.start(city.id) }) { it.copy(picking = false, query = "", cities = null) }

    fun giveUp() {
        val id = _state.value.current?.journey?.id ?: return
        change({ journeys.giveUp(id) }) { it.copy(picking = false, query = "") }
    }

    fun dismissMessage() = _state.update { it.copy(message = null) }

    private fun change(call: suspend () -> Outcome<Unit>, then: (JourneyUiState) -> JourneyUiState) {
        if (_state.value.busy) return
        _state.update { it.copy(busy = true, message = null) }
        viewModelScope.launch {
            val r = call()
            _state.update {
                when (r) {
                    is Outcome.Success -> then(it).copy(busy = false)
                    is Outcome.Failure -> it.copy(busy = false, message = UiText.Plain(r.error.userMessage()))
                }
            }
        }
    }

    private companion object {
        const val TYPING_MS = 300L
    }
}
