package io.fitplatform.shared.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.fitplatform.contracts.validation.Validation
import io.fitplatform.domain.Account
import io.fitplatform.domain.AccountRepository
import io.fitplatform.domain.AppError
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.inYourLanguage
import io.fitplatform.domain.userMessage
import io.fitplatform.shared.UiText
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.account_password_changed
import io.fitplatform.shared.resources.account_password_same
import io.fitplatform.shared.resources.profile_enter_password
import io.fitplatform.shared.uiText
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class MyAccountState(
    val account: Account? = null,
    /** Why the account couldn't be read, while there is none to show. */
    val problem: UiText? = null,
    val name: NameForm? = null,
    val phone: PhoneForm? = null,
    val password: PasswordForm? = null,
    val message: UiText? = null,
)

/** The open "Username" sheet. */
data class NameForm(val typed: String, val saving: Boolean = false, val error: UiText? = null)

/** The open "Phone number" sheet. */
data class PhoneForm(val typed: String, val saving: Boolean = false, val error: UiText? = null)

/** The open "Change password" dialog. */
data class PasswordForm(
    val current: String = "",
    val new: String = "",
    val saving: Boolean = false,
    val currentError: UiText? = null,
    val newError: UiText? = null,
) {
    // Never the passwords themselves, wherever this state is printed.
    override fun toString() = "PasswordForm(saving=$saving)"
}

/** Username, email, phone number and password. */
class MyAccountViewModel(private val accounts: AccountRepository) : ViewModel() {
    private val _state = MutableStateFlow(MyAccountState())
    val state: StateFlow<MyAccountState> = _state.asStateFlow()

    fun refresh() {
        viewModelScope.launch {
            when (val r = accounts.get()) {
                is Outcome.Success -> _state.update { it.copy(account = r.value, problem = null) }
                is Outcome.Failure -> _state.update { it.copy(problem = if (it.account == null) UiText.Plain(r.error.userMessage()) else null) }
            }
        }
    }

    fun openName() = _state.update { s -> s.account?.let { s.copy(name = NameForm(it.username.orEmpty()), message = null) } ?: s }

    fun closeName() = _state.update { if (it.name?.saving == true) it else it.copy(name = null) }

    fun onName(v: String) = _state.update { it.copy(name = it.name?.copy(typed = v, error = null)) }

    fun saveName() {
        val form = _state.value.name ?: return
        if (form.saving) return
        Validation.username(form.typed).firstOrNull()?.let { e ->
            _state.update { it.copy(name = form.copy(error = UiText.Plain(e.message.inYourLanguage()))) }
            return
        }
        _state.update { it.copy(name = form.copy(saving = true, error = null)) }
        viewModelScope.launch {
            when (val r = accounts.setUsername(Validation.normalizeUsername(form.typed), _state.value.account?.phone)) {
                is Outcome.Success -> _state.update { it.copy(account = r.value, name = null) }
                is Outcome.Failure -> _state.update { it.copy(name = it.name?.copy(saving = false, error = r.error.on("username"))) }
            }
        }
    }

    fun openPhone() = _state.update { s -> s.account?.let { s.copy(phone = PhoneForm(it.phone.orEmpty()), message = null) } ?: s }

    fun closePhone() = _state.update { if (it.phone?.saving == true) it else it.copy(phone = null) }

    fun onPhone(v: String) = _state.update { it.copy(phone = it.phone?.copy(typed = v, error = null)) }

    fun savePhone(value: String = _state.value.phone?.typed.orEmpty()) {
        val form = _state.value.phone ?: return
        if (form.saving) return
        Validation.phone(value).firstOrNull()?.let { e ->
            _state.update { it.copy(phone = form.copy(error = UiText.Plain(e.message.inYourLanguage()))) }
            return
        }
        _state.update { it.copy(phone = form.copy(saving = true, error = null)) }
        viewModelScope.launch {
            when (val r = accounts.setPhone(value.trim().ifEmpty { null })) {
                is Outcome.Success -> _state.update { it.copy(account = r.value, phone = null) }
                is Outcome.Failure -> _state.update { it.copy(phone = it.phone?.copy(saving = false, error = r.error.on("phone"))) }
            }
        }
    }

    fun openPassword() = _state.update { it.copy(password = PasswordForm(), message = null) }

    fun closePassword() = _state.update { if (it.password?.saving == true) it else it.copy(password = null) }

    fun onCurrentPassword(v: String) = _state.update { it.copy(password = it.password?.copy(current = v, currentError = null)) }

    fun onNewPassword(v: String) = _state.update { it.copy(password = it.password?.copy(new = v, newError = null)) }

    fun changePassword() {
        val form = _state.value.password ?: return
        if (form.saving) return
        val currentError = if (form.current.isEmpty()) uiText(Res.string.profile_enter_password) else null
        val newError = Validation.newPassword(form.new).firstOrNull()?.let { UiText.Plain(it.message.inYourLanguage()) }
            ?: if (form.new == form.current) uiText(Res.string.account_password_same) else null
        if (currentError != null || newError != null) {
            _state.update { it.copy(password = form.copy(currentError = currentError, newError = newError)) }
            return
        }
        _state.update { it.copy(password = form.copy(saving = true, currentError = null, newError = null)) }
        viewModelScope.launch {
            when (val r = accounts.changePassword(form.current, form.new)) {
                is Outcome.Success -> _state.update { it.copy(password = null, message = uiText(Res.string.account_password_changed)) }
                is Outcome.Failure -> _state.update {
                    val open = it.password?.copy(saving = false)
                    it.copy(
                        password = if (r.error is AppError.InvalidCredentials) {
                            open?.copy(currentError = UiText.Plain(r.error.userMessage()))
                        } else {
                            open?.copy(newError = r.error.on("newPassword"))
                        },
                    )
                }
            }
        }
    }

    /** What to say under [field]: its own message when there is one. */
    private fun AppError.on(field: String): UiText = UiText.Plain((this as? AppError.Validation)?.fieldErrors?.get(field) ?: userMessage())
}
