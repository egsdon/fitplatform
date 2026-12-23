package io.fitplatform.shared.auth

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import io.fitplatform.contracts.validation.Validation
import io.fitplatform.designsystem.FitPasswordField
import io.fitplatform.designsystem.FitPrimaryButton
import io.fitplatform.designsystem.FitTextField
import io.fitplatform.designsystem.MessageBanner
import io.fitplatform.domain.AppError
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.ResetPasswordUseCase
import io.fitplatform.domain.userMessage
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.auth_email
import io.fitplatform.shared.resources.auth_email_hint
import io.fitplatform.shared.resources.auth_hide
import io.fitplatform.shared.resources.auth_show
import io.fitplatform.shared.resources.code_label
import io.fitplatform.shared.resources.forgot_line
import io.fitplatform.shared.resources.forgot_new_password
import io.fitplatform.shared.resources.forgot_remembered
import io.fitplatform.shared.resources.forgot_save
import io.fitplatform.shared.resources.forgot_send
import io.fitplatform.shared.resources.forgot_sent
import io.fitplatform.shared.resources.forgot_title
import io.fitplatform.shared.resources.register_password_hint
import io.fitplatform.shared.resources.sign_in
import io.fitplatform.shared.ui.TestTags
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

data class ForgotUiState(
    val email: String = "",
    /** The email was given, and a code is on its way if it has an account. */
    val asked: Boolean = false,
    val code: String = "",
    val password: String = "",
    /** Seconds until another code can be asked for. */
    val again: Int = 0,
    val fieldErrors: Map<String, String> = emptyMap(),
    val message: String? = null,
    val loading: Boolean = false,
)

/** The email, then the code from it with a new password, which signs in. */
class ForgotViewModel(private val reset: ResetPasswordUseCase, email: String = "") : ViewModel() {
    private val _state = MutableStateFlow(ForgotUiState(email = email))
    val state: StateFlow<ForgotUiState> = _state.asStateFlow()
    private var waiting: Job? = null

    fun onEmail(v: String) = edit("email") { copy(email = v) }
    fun onCode(v: String) = edit("code") { copy(code = codeDigits(v)) }
    fun onPassword(v: String) = edit("newPassword") { copy(password = v) }

    private fun edit(field: String, f: ForgotUiState.() -> ForgotUiState) =
        _state.update { it.f().copy(fieldErrors = it.fieldErrors - field, message = null) }

    fun send() = run({ reset.sendCode(it.email) }) {
        _state.update { it.copy(asked = true, code = "") }
        waiting?.cancel()
        waiting = viewModelScope.launch { countDown { left -> _state.update { it.copy(again = left) } } }
    }

    fun save() = run({ reset(it.email, it.code, it.password) }) { _state.update { it.copy(code = "", password = "") } }

    private fun run(call: suspend (ForgotUiState) -> Outcome<Unit>, done: () -> Unit) {
        val s = _state.value
        if (s.loading) return
        _state.update { it.copy(loading = true, message = null, fieldErrors = emptyMap()) }
        viewModelScope.launch {
            val result = call(s)
            _state.update { it.copy(loading = false) }
            when (result) {
                is Outcome.Success -> done()
                is Outcome.Failure -> _state.update {
                    val e = result.error
                    if (e is AppError.Validation) it.copy(fieldErrors = e.fieldErrors) else it.copy(message = e.userMessage())
                }
            }
        }
    }
}

/** A code as typed or pasted: its digits, no more than it has. */
internal fun codeDigits(typed: String) = typed.filter { it in '0'..'9' }.take(Validation.EMAIL_CODE_LENGTH)

/** The server sends at most one code a minute to an address. */
internal suspend fun countDown(tick: (Int) -> Unit) {
    for (left in 60 downTo 1) {
        tick(left)
        delay(1000)
    }
    tick(0)
}

@Composable
fun ForgotScreen(email: String, onBackToLogin: () -> Unit) {
    val vm = koinViewModel<ForgotViewModel> { parametersOf(email) }
    val s by vm.state.collectAsStateWithLifecycle()
    AuthPage(
        title = stringResource(Res.string.forgot_title),
        subtitle = if (s.asked) stringResource(Res.string.forgot_sent, s.email.trim()) else stringResource(Res.string.forgot_line),
        map = 0.3f,
    ) {
        if (!s.asked) {
            FitTextField(
                s.email, vm::onEmail, stringResource(Res.string.auth_email), Modifier.testTag(TestTags.FORGOT_EMAIL),
                error = s.fieldErrors["email"], placeholder = stringResource(Res.string.auth_email_hint), keyboardType = KeyboardType.Email,
            )
        } else {
            FitTextField(
                s.code, vm::onCode, stringResource(Res.string.code_label), Modifier.testTag(TestTags.EMAIL_CODE),
                error = s.fieldErrors["code"], keyboardType = KeyboardType.Number, next = true,
            )
            FitPasswordField(
                s.password, vm::onPassword, stringResource(Res.string.forgot_new_password), Modifier.testTag(TestTags.FORGOT_PASSWORD),
                error = s.fieldErrors["newPassword"], placeholder = stringResource(Res.string.register_password_hint, Validation.PASSWORD_MIN),
                onGo = vm::save, showHide = stringResource(Res.string.auth_show) to stringResource(Res.string.auth_hide),
            )
        }
        s.message?.let { MessageBanner(it, isError = true, tag = TestTags.MESSAGE) }
        FitPrimaryButton(
            stringResource(if (s.asked) Res.string.forgot_save else Res.string.forgot_send), if (s.asked) vm::save else vm::send,
            Modifier.fillMaxWidth().padding(top = 8.dp).testTag(TestTags.FORGOT_GO), loading = s.loading,
        )
        if (s.asked) CodeAgain(s.again, vm::send)
        Other(stringResource(Res.string.forgot_remembered), stringResource(Res.string.sign_in), onBackToLogin)
    }
}
