package io.fitplatform.shared.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.fitplatform.contracts.api.integration.IntervalsDto
import io.fitplatform.domain.AppError
import io.fitplatform.domain.IntervalsRepository
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.userMessage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class IntervalsState(
    val loading: Boolean = true,
    val status: IntervalsDto? = null,
    /** Why the status couldn't be loaded, when there is none to show. */
    val loadError: String? = null,
    /** The API key being pasted. It goes to the server once, and isn't kept here. */
    val key: String = "",
    /** Why the key didn't work, under the field. */
    val keyError: String? = null,
    /** Connecting or disconnecting. */
    val busy: Boolean = false,
    /** A disconnect that failed. */
    val error: String? = null,
    val confirmDisconnect: Boolean = false,
) {
    val connected: Boolean get() = status?.connected == true

    /** Connected, and intervals.icu passes workouts on, as far as it says. */
    val ready: Boolean get() = connected && status?.garminUpload != false
}

/** Setting up workouts on the watch through intervals.icu: its API key, whether it sends on to Garmin, and disconnecting. */
class IntervalsViewModel(private val intervals: IntervalsRepository) : ViewModel() {
    private val _state = MutableStateFlow(IntervalsState())
    val state: StateFlow<IntervalsState> = _state.asStateFlow()

    /** When a page with the status appears. */
    fun refresh() {
        viewModelScope.launch { heard(intervals.status()) }
    }

    /** On the setup page, also on coming back from the browser: asks intervals.icu itself, so its step ticks by itself. */
    fun check() {
        viewModelScope.launch {
            heard(intervals.status())
            if (_state.value.connected) heard(intervals.check())
        }
    }

    private fun heard(result: Outcome<IntervalsDto>) = _state.update { s ->
        when (result) {
            is Outcome.Success -> s.copy(loading = false, status = result.value, loadError = null)
            is Outcome.Failure -> s.copy(loading = false, loadError = result.error.userMessage())
        }
    }

    fun keyChanged(key: String) = _state.update { it.copy(key = key, keyError = null) }

    fun connect() {
        val s = _state.value
        if (s.busy || s.key.isBlank()) return
        _state.update { it.copy(busy = true, keyError = null) }
        viewModelScope.launch {
            when (val result = intervals.connect(s.key.trim())) {
                is Outcome.Success -> _state.update { it.copy(busy = false, status = result.value, key = "") }
                is Outcome.Failure -> _state.update { it.copy(busy = false, keyError = result.error.keyMessage()) }
            }
        }
    }

    fun askDisconnect() = _state.update { it.copy(confirmDisconnect = true) }

    fun cancelDisconnect() = _state.update { if (it.busy) it else it.copy(confirmDisconnect = false) }

    fun disconnect() {
        if (_state.value.busy) return
        _state.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            val result = intervals.disconnect()
            _state.update { it.copy(busy = false, confirmDisconnect = false, error = (result as? Outcome.Failure)?.error?.userMessage()) }
            refresh()
        }
    }

    fun dismissError() = _state.update { it.copy(error = null) }
}

/** A key with spaces inside, or empty: the field's own message rather than "Validation failed". */
internal fun AppError.keyMessage(): String = (this as? AppError.Validation)?.fieldErrors?.get("apiKey") ?: userMessage()
