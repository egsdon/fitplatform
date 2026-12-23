package io.fitplatform.shared.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.fitplatform.domain.AppError
import io.fitplatform.domain.LoginUseCase
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.RegisterUseCase
import io.fitplatform.domain.userMessage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone

data class LoginUiState(
    val email: String = "",
    val password: String = "",
    val fieldErrors: Map<String, String> = emptyMap(),
    val message: String? = null,
    val loading: Boolean = false,
)

/** On success the session flips to signed-in and the app shell switches screens by itself. */
class LoginViewModel(private val login: LoginUseCase) : ViewModel() {
    private val _state = MutableStateFlow(LoginUiState())
    val state: StateFlow<LoginUiState> = _state.asStateFlow()

    fun onEmail(v: String) = _state.update { it.copy(email = v, fieldErrors = it.fieldErrors - "email", message = null) }

    fun onPassword(v: String) = _state.update { it.copy(password = v, fieldErrors = it.fieldErrors - "password", message = null) }

    fun submit() {
        val s = _state.value
        if (s.loading) return
        _state.update { it.copy(loading = true, message = null, fieldErrors = emptyMap()) }
        viewModelScope.launch {
            val result = login(s.email, s.password)
            _state.update { it.copy(loading = false).withFailure(result) }
        }
    }

    private fun LoginUiState.withFailure(r: Outcome<Unit>) = when (r) {
        is Outcome.Success -> copy(password = "")
        is Outcome.Failure -> when (val e = r.error) {
            is AppError.Validation -> copy(fieldErrors = e.fieldErrors, message = e.message)
            else -> copy(message = e.userMessage())
        }
    }
}

data class RegisterUiState(
    val displayName: String = "",
    val email: String = "",
    val password: String = "",
    val invite: String = "",
    val timezone: String,
    val fieldErrors: Map<String, String> = emptyMap(),
    val message: String? = null,
    val loading: Boolean = false,
)

class RegisterViewModel(
    private val register: RegisterUseCase,
    private val welcome: WelcomeBook? = null,
    deviceTimezone: String = TimeZone.currentSystemDefault().id,
) : ViewModel() {
    private val _state = MutableStateFlow(RegisterUiState(timezone = deviceTimezone))
    val state: StateFlow<RegisterUiState> = _state.asStateFlow()

    fun onDisplayName(v: String) = edit("displayName") { copy(displayName = v) }
    fun onEmail(v: String) = edit("email") { copy(email = v) }
    fun onPassword(v: String) = edit("password") { copy(password = v) }

    fun onInvite(v: String) = edit("inviteCode") { copy(invite = v) }

    private fun edit(field: String, f: RegisterUiState.() -> RegisterUiState) =
        _state.update { it.f().copy(fieldErrors = it.fieldErrors - field, message = null) }

    fun submit() {
        val s = _state.value
        if (s.loading) return
        _state.update { it.copy(loading = true, message = null, fieldErrors = emptyMap()) }
        viewModelScope.launch {
            // Before the account is there: the app goes on by itself the moment it is.
            welcome?.expect(true)
            val result = register(s.email, s.password, s.displayName, s.timezone, s.invite)
            if (result is Outcome.Failure) welcome?.expect(false)
            _state.update {
                when (result) {
                    is Outcome.Success -> it.copy(loading = false, password = "")
                    is Outcome.Failure -> when (val e = result.error) {
                        is AppError.Validation -> it.copy(loading = false, fieldErrors = e.fieldErrors, message = e.message)
                        else -> it.copy(loading = false, message = e.userMessage())
                    }
                }
            }
        }
    }
}
