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

/** What the card says after something happened, until dismissed. */
sealed interface IntervalsNote {
    val isError: Boolean

    data object Connected : IntervalsNote {
        override val isError get() = false
    }

    data object Disconnected : IntervalsNote {
        override val isError get() = false
    }

    /** A failed request: the error's own text. */
    data class Failed(val text: String) : IntervalsNote {
        override val isError get() = true
    }
}

data class IntervalsCardState(
    val loading: Boolean = true,
    val status: IntervalsDto? = null,
    /** Why the status couldn't be loaded, when there is none to show. */
    val loadError: String? = null,
    val sheetOpen: Boolean = false,
    /** The API key being pasted. It goes to the server once, and isn't kept here. */
    val key: String = "",
    /** Why the key didn't work, under the field. */
    val keyError: String? = null,
    /** Connecting or disconnecting. */
    val busy: Boolean = false,
    /** Connected just now: the sheet closes. */
    val justConnected: Boolean = false,
    val note: IntervalsNote? = null,
    val confirmDisconnect: Boolean = false,
)

/** The intervals.icu card on Profile: connecting with an API key, its status, and disconnecting. */
class IntervalsViewModel(private val intervals: IntervalsRepository) : ViewModel() {
    private val _state = MutableStateFlow(IntervalsCardState())
    val state: StateFlow<IntervalsCardState> = _state.asStateFlow()

    /** Called when the screen appears, on resume and on pull-to-refresh. */
    fun refresh() {
        viewModelScope.launch {
            val result = intervals.status()
            _state.update { s ->
                when (result) {
                    is Outcome.Success -> s.copy(loading = false, status = result.value, loadError = null)
                    is Outcome.Failure -> s.copy(loading = false, loadError = result.error.userMessage())
                }
            }
        }
    }

    fun openSheet() = _state.update { it.copy(sheetOpen = true, note = null) }

    /** The sheet is gone: what was pasted goes with it. */
    fun sheetClosed() = _state.update { if (it.busy) it.copy(sheetOpen = false) else it.copy(sheetOpen = false, key = "", keyError = null, justConnected = false) }

    fun keyChanged(key: String) = _state.update { it.copy(key = key, keyError = null) }

    fun connect() {
        val s = _state.value
        if (s.busy || s.key.isBlank()) return
        _state.update { it.copy(busy = true, keyError = null) }
        viewModelScope.launch {
            when (val result = intervals.connect(s.key.trim())) {
                is Outcome.Success -> _state.update {
                    it.copy(busy = false, status = result.value, key = "", justConnected = true, note = IntervalsNote.Connected)
                }
                is Outcome.Failure -> _state.update { it.copy(busy = false, keyError = result.error.keyMessage()) }
            }
        }
    }

    fun askDisconnect() = _state.update { it.copy(confirmDisconnect = true) }

    fun cancelDisconnect() = _state.update { if (it.busy) it else it.copy(confirmDisconnect = false) }

    fun disconnect() {
        if (_state.value.busy) return
        _state.update { it.copy(busy = true, note = null) }
        viewModelScope.launch {
            val result = intervals.disconnect()
            _state.update {
                it.copy(
                    busy = false,
                    confirmDisconnect = false,
                    note = when (result) {
                        is Outcome.Success -> IntervalsNote.Disconnected
                        is Outcome.Failure -> IntervalsNote.Failed(result.error.userMessage())
                    },
                )
            }
            refresh()
        }
    }

    fun dismissNote() = _state.update { it.copy(note = null) }

    /** A key with spaces inside, or empty: the field's own message rather than "Validation failed". */
    private fun AppError.keyMessage(): String = (this as? AppError.Validation)?.fieldErrors?.get("apiKey") ?: userMessage()
}
