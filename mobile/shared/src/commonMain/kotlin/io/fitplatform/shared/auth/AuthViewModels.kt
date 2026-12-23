package io.fitplatform.shared.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.fitplatform.contracts.validation.Validation
import io.fitplatform.domain.AppError
import io.fitplatform.domain.LoginUseCase
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.RegisterUseCase
import io.fitplatform.domain.userMessage
import io.fitplatform.shared.AppLinks
import kotlinx.coroutines.Job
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
    /** A code went to [email]: the account is made with it. */
    val codeNeeded: Boolean = false,
    val code: String = "",
    /** Seconds until another code can be asked for. */
    val again: Int = 0,
    val fieldErrors: Map<String, String> = emptyMap(),
    val message: String? = null,
    val loading: Boolean = false,
)

class RegisterViewModel(
    private val register: RegisterUseCase,
    private val welcome: WelcomeBook? = null,
    deviceTimezone: String = TimeZone.currentSystemDefault().id,
) : ViewModel() {
    private var waiting: Job? = null
    private val _state = MutableStateFlow(RegisterUiState(timezone = deviceTimezone))
    val state: StateFlow<RegisterUiState> = _state.asStateFlow()

    fun onDisplayName(v: String) = edit("displayName") { copy(displayName = v) }
    fun onEmail(v: String) = edit("email") { copy(email = v) }
    fun onPassword(v: String) = edit("password") { copy(password = v) }

    fun onInvite(v: String) = edit("inviteCode") { copy(invite = v) }

    /** Sends itself once it is whole. */
    fun onCode(v: String) {
        val before = _state.value.code
        edit("emailCode") { copy(code = codeDigits(v)) }
        val code = _state.value.code
        if (code != before && code.length == Validation.EMAIL_CODE_LENGTH) submit()
    }

    fun codeAgain() {
        _state.update { it.copy(code = "") }
        send(code = null)
    }

    /** Back to the form, to correct the email. */
    fun editEmail() = _state.update { it.copy(codeNeeded = false, code = "", fieldErrors = emptyMap(), message = null) }

    private fun edit(field: String, f: RegisterUiState.() -> RegisterUiState) =
        _state.update { it.f().copy(fieldErrors = it.fieldErrors - field, message = null) }

    fun submit() = _state.value.let { send(if (it.codeNeeded) it.code else null) }

    private fun send(code: String?) {
        val s = _state.value
        if (s.loading) return
        // It is on the form now; whoever signs in instead still has it.
        if (s.invite.isNotBlank()) AppLinks.inviteTaken()
        _state.update { it.copy(loading = true, message = null, fieldErrors = emptyMap()) }
        viewModelScope.launch {
            // Before the account is there: the app goes on by itself the moment it is.
            welcome?.expect(true)
            val result = register(s.email, s.password, s.displayName, s.timezone, s.invite, code)
            if (result is Outcome.Failure) welcome?.expect(false)
            _state.update {
                when (result) {
                    is Outcome.Success -> it.copy(loading = false, password = "")
                    is Outcome.Failure -> when (val e = result.error) {
                        // Anything but the code itself is put right on the form.
                        is AppError.Validation -> it.copy(
                            loading = false, fieldErrors = e.fieldErrors, message = e.message.takeIf { _ -> "emailCode" !in e.fieldErrors },
                            codeNeeded = it.codeNeeded && "emailCode" in e.fieldErrors,
                        )
                        AppError.EmailCodeNeeded -> it.copy(loading = false, codeNeeded = true, code = "")
                        else -> it.copy(loading = false, message = e.userMessage())
                    }
                }
            }
            if (result is Outcome.Failure && result.error == AppError.EmailCodeNeeded) {
                waiting?.cancel()
                waiting = viewModelScope.launch { countDown { left -> _state.update { it.copy(again = left) } } }
            }
        }
    }
}
