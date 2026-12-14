package io.fitplatform.shared.coach

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.fitplatform.contracts.api.coach.AthleteSnapshotDto
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.domain.CoachRepository
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.ProfileRepository
import io.fitplatform.domain.userMessage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class CoachState(
    val loading: Boolean = true,
    val snapshot: AthleteSnapshotDto? = null,
    /** Why the snapshot could not be fetched; the last one fetched stays shown. */
    val error: String? = null,
    val units: UnitSystem = UnitSystem.METRIC,
)

/** The Coach tab: what the coach knows about you, fetched each time the tab opens. */
class CoachViewModel(private val coach: CoachRepository, profiles: ProfileRepository) : ViewModel() {
    private val _state = MutableStateFlow(CoachState())
    val state: StateFlow<CoachState> = _state.asStateFlow()

    init {
        viewModelScope.launch { profiles.observe().filterNotNull().collect { p -> _state.update { it.copy(units = p.unitSystem) } } }
        refresh()
    }

    fun refresh() {
        _state.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            when (val r = coach.snapshot()) {
                is Outcome.Success -> _state.update { it.copy(loading = false, snapshot = r.value) }
                is Outcome.Failure -> _state.update { it.copy(loading = false, error = r.error.userMessage()) }
            }
        }
    }
}
