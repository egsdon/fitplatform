package io.fitplatform.shared.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.fitplatform.contracts.api.integration.IntegrationDto
import io.fitplatform.contracts.api.integration.IntegrationStatus
import io.fitplatform.domain.IntegrationRepository
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.userMessage
import io.fitplatform.shared.AppLinks
import io.fitplatform.shared.GarminSignInResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What the card says after something happened, until dismissed. */
sealed interface GarminNote {
    val isError: Boolean

    data class SignIn(val result: GarminSignInResult) : GarminNote {
        override val isError get() = result != GarminSignInResult.Connected
    }

    data object Disconnected : GarminNote {
        override val isError get() = false
    }

    /** No app on the device could open Garmin's sign-in page. */
    data object NoBrowser : GarminNote {
        override val isError get() = true
    }

    /** A failed request: the error's own text. */
    data class Failed(val text: String) : GarminNote {
        override val isError get() = true
    }
}

data class GarminCardState(
    val loading: Boolean = true,
    val connection: IntegrationDto? = null,
    /** Why the status couldn't be loaded, when there is none to show. */
    val loadError: String? = null,
    /** Starting a sign-in or disconnecting. */
    val busy: Boolean = false,
    val note: GarminNote? = null,
    /** Garmin's sign-in page, to open in the browser once. */
    val openUrl: String? = null,
    val confirmDisconnect: Boolean = false,
    val sheetOpen: Boolean = false,
    /** Giving another key while the one there still works. */
    val changingKey: Boolean = false,
    /** The key being pasted. It goes to the server once, and isn't kept here. */
    val key: String = "",
    /** Why the key didn't work, under the field. */
    val keyError: String? = null,
    /** Garmin took the key just now: the sheet closes. */
    val keySaved: Boolean = false,
) {
    /** Whether the sheet asks for a key: there is none, it ended, or another one is wanted. */
    val asksForKey: Boolean
        get() = connection?.let { it.takesKey && (!it.configured || it.status == IntegrationStatus.NEEDS_REAUTH || changingKey) } == true
}

/** The Garmin card in Settings: its status, connecting through the browser or with your own key, and disconnecting. */
class GarminViewModel(private val integrations: IntegrationRepository) : ViewModel() {
    private val _state = MutableStateFlow(GarminCardState())
    val state: StateFlow<GarminCardState> = _state.asStateFlow()

    init {
        // The browser comes back through an app link with the result; the status is read again either way.
        viewModelScope.launch {
            AppLinks.garmin.filterNotNull().collect { result ->
                AppLinks.garminShown()
                _state.update { it.copy(note = GarminNote.SignIn(result), busy = false) }
                refresh()
            }
        }
    }

    /** Called when the screen appears, on resume and on pull-to-refresh. */
    fun refresh() {
        viewModelScope.launch {
            val result = integrations.garmin()
            _state.update { s ->
                when (result) {
                    is Outcome.Success -> s.copy(loading = false, connection = result.value, loadError = null)
                    is Outcome.Failure -> s.copy(loading = false, loadError = result.error.userMessage())
                }
            }
        }
    }

    fun connect() {
        if (_state.value.busy) return
        _state.update { it.copy(busy = true, note = null) }
        viewModelScope.launch {
            when (val result = integrations.startGarminConnect()) {
                // The app's own link is the result already: there was no page to sign in on.
                is Outcome.Success -> if (!AppLinks.handle(result.value)) _state.update { it.copy(openUrl = result.value) }
                is Outcome.Failure -> _state.update { it.copy(busy = false, note = GarminNote.Failed(result.error.userMessage())) }
            }
        }
    }

    /** The browser was asked to open the sign-in page; [opened] is false when nothing could. */
    fun urlHandled(opened: Boolean) = _state.update {
        it.copy(openUrl = null, busy = false, note = if (opened) it.note else GarminNote.NoBrowser)
    }

    fun openSheet() = _state.update { it.copy(sheetOpen = true, note = null) }

    /** The sheet is gone: what was pasted goes with it. */
    fun sheetClosed() = _state.update { it.copy(sheetOpen = false, changingKey = false, key = "", keyError = null, keySaved = false) }

    fun changeKey() = _state.update { it.copy(changingKey = true) }

    fun keyChanged(key: String) = _state.update { it.copy(key = key, keyError = null) }

    fun saveKey() {
        val s = _state.value
        if (s.busy || s.key.isBlank()) return
        _state.update { it.copy(busy = true, keyError = null) }
        viewModelScope.launch {
            when (val result = integrations.setGarminKey(s.key.trim())) {
                is Outcome.Success -> _state.update {
                    it.copy(busy = false, connection = result.value, key = "", keySaved = it.sheetOpen, note = GarminNote.SignIn(GarminSignInResult.Connected))
                }
                is Outcome.Failure -> result.error.keyMessage().let { why ->
                    // Closed meanwhile: said under the card instead.
                    _state.update { if (it.sheetOpen) it.copy(busy = false, keyError = why) else it.copy(busy = false, note = GarminNote.Failed(why)) }
                }
            }
        }
    }

    fun askDisconnect() = _state.update { it.copy(confirmDisconnect = true) }

    fun cancelDisconnect() = _state.update { if (it.busy) it else it.copy(confirmDisconnect = false) }

    fun disconnect() {
        if (_state.value.busy) return
        _state.update { it.copy(busy = true, note = null) }
        viewModelScope.launch {
            val result = integrations.disconnectGarmin()
            _state.update {
                it.copy(
                    busy = false,
                    confirmDisconnect = false,
                    note = when (result) {
                        is Outcome.Success -> GarminNote.Disconnected
                        is Outcome.Failure -> GarminNote.Failed(result.error.userMessage())
                    },
                )
            }
            refresh()
        }
    }

    fun dismissNote() = _state.update { it.copy(note = null) }
}
