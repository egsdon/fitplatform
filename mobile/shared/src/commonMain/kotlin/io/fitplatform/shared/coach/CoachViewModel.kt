package io.fitplatform.shared.coach

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.fitplatform.contracts.api.coach.AthleteSnapshotDto
import io.fitplatform.contracts.api.coach.CoachProposalDto
import io.fitplatform.contracts.api.coach.ProposalStatus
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
    /** Whether the coach can review: null until the server has said. */
    val modelConnected: Boolean? = null,
    /** Newest first. */
    val proposals: List<CoachProposalDto> = emptyList(),
    val reviewing: Boolean = false,
    /** The proposal being applied or dismissed. */
    val acting: String? = null,
    /** Why the last review, apply or dismiss didn't work. */
    val reviewError: String? = null,
) {
    /** The one shown: the newest. */
    val latest: CoachProposalDto? get() = proposals.firstOrNull()
}

/** The Coach tab: the weekly review and its proposals, and what the coach knows. Fetched each time the tab opens. */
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
        viewModelScope.launch { loadProposals() }
    }

    /** Asks the coach for a review now. A newer proposal makes a waiting one out of date. */
    fun review() {
        if (_state.value.reviewing) return
        _state.update { it.copy(reviewing = true, reviewError = null) }
        viewModelScope.launch {
            when (val r = coach.review()) {
                is Outcome.Success -> _state.update { s ->
                    // The server's own reason, as the next load brings it; text from the server comes in English.
                    val older = s.proposals.filter { it.id != r.value.id }.map {
                        if (it.status == ProposalStatus.PENDING) it.copy(status = ProposalStatus.STALE, staleReason = "A newer review replaced it.") else it
                    }
                    s.copy(reviewing = false, proposals = listOf(r.value) + older)
                }
                is Outcome.Failure -> _state.update { it.copy(reviewing = false, reviewError = r.error.userMessage()) }
            }
        }
    }

    fun apply(id: String) = act(id) { coach.apply(id) }

    fun dismiss(id: String) = act(id) { coach.dismiss(id) }

    private fun act(id: String, call: suspend () -> Outcome<CoachProposalDto>) {
        if (_state.value.acting != null) return
        _state.update { it.copy(acting = id, reviewError = null) }
        viewModelScope.launch {
            when (val r = call()) {
                is Outcome.Success -> _state.update { s -> s.copy(acting = null, proposals = s.proposals.map { if (it.id == id) r.value else it }) }
                is Outcome.Failure -> {
                    _state.update { it.copy(acting = null, reviewError = r.error.userMessage()) }
                    // It may have gone out of date: show it as it is now.
                    loadProposals()
                }
            }
        }
    }

    private suspend fun loadProposals() {
        when (val r = coach.proposals()) {
            is Outcome.Success -> _state.update { it.copy(modelConnected = r.value.modelConnected, proposals = r.value.items) }
            is Outcome.Failure -> Unit // the snapshot's error says what is wrong
        }
    }
}
