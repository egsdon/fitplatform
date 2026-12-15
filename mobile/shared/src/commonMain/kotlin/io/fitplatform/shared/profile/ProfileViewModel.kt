package io.fitplatform.shared.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.fitplatform.contracts.api.profile.Sex
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.domain.AppError
import io.fitplatform.domain.AccountRepository
import io.fitplatform.domain.AuthRepository
import io.fitplatform.domain.LocalFile
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.PreferencesRepository
import io.fitplatform.domain.Profile
import io.fitplatform.domain.ProfileDraft
import io.fitplatform.domain.ProfileRepository
import io.fitplatform.domain.SaveProfileUseCase
import io.fitplatform.domain.ThemeMode
import io.fitplatform.domain.userMessage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate

/** Text-field state of the profile form; parsed into a [ProfileDraft] on save. */
data class ProfileForm(
    val displayName: String,
    val timezone: String,
    val unitSystem: UnitSystem,
    val birthDate: String,
    val sex: Sex,
    val heightCm: String,
    val weightKg: String,
    val maxHr: String,
    val restingHr: String,
    val restDays: Set<Int>,
) {
    /** Returns the draft, or the fields that aren't numbers/dates. */
    fun parse(): Pair<ProfileDraft?, Map<String, String>> {
        val errors = mutableMapOf<String, String>()
        fun dec(field: String, v: String): Double? =
            v.trim().replace(',', '.').takeIf { it.isNotEmpty() }?.let { it.toDoubleOrNull() ?: null.also { errors[field] = "Enter a number" } }
        fun int(field: String, v: String): Int? =
            v.trim().takeIf { it.isNotEmpty() }?.let { it.toIntOrNull() ?: null.also { errors[field] = "Enter a whole number" } }
        val birth = birthDate.trim().takeIf { it.isNotEmpty() }?.let {
            runCatching { LocalDate.parse(it) }.getOrNull() ?: null.also { errors["birthDate"] = "Use the format YYYY-MM-DD" }
        }
        val draft = ProfileDraft(
            displayName = displayName,
            timezone = timezone.trim(),
            unitSystem = unitSystem,
            birthDate = birth,
            sex = sex,
            heightCm = dec("heightCm", heightCm),
            weightKg = dec("weightKg", weightKg),
            maxHr = int("maxHr", maxHr),
            restingHr = int("restingHr", restingHr),
            preferredRestDays = restDays,
        )
        return (if (errors.isEmpty()) draft else null) to errors
    }

    companion object {
        fun from(p: Profile) = ProfileForm(
            displayName = p.displayName,
            timezone = p.timezone,
            unitSystem = p.unitSystem,
            birthDate = p.birthDate?.toString().orEmpty(),
            sex = p.sex,
            heightCm = p.heightCm?.let(::trimDecimal).orEmpty(),
            weightKg = p.weightKg?.let(::trimDecimal).orEmpty(),
            maxHr = p.maxHr?.toString().orEmpty(),
            restingHr = p.restingHr?.toString().orEmpty(),
            restDays = p.preferredRestDays,
        )

        private fun trimDecimal(d: Double) = if (d % 1.0 == 0.0) d.toLong().toString() else d.toString()
    }
}

data class ProfileUiState(
    val loading: Boolean = true,
    val refreshing: Boolean = false,
    val saving: Boolean = false,
    val profile: Profile? = null,
    val form: ProfileForm? = null,
    /** True once the user changed something that isn't saved yet. */
    val dirty: Boolean = false,
    val fieldErrors: Map<String, String> = emptyMap(),
    val message: String? = null,
    val messageIsError: Boolean = false,
    val data: YourDataState = YourDataState(),
)

/** Exporting your data and deleting the account. */
data class YourDataState(
    val exporting: Boolean = false,
    /** A downloaded export waiting for the user to pick where it goes. */
    val export: LocalFile? = null,
    val exportMessage: String? = null,
    val exportFailed: Boolean = false,
    val deleteOpen: Boolean = false,
    val password: String = "",
    val deleting: Boolean = false,
    val deleteError: String? = null,
)

class ProfileViewModel(
    private val profiles: ProfileRepository,
    private val saveProfile: SaveProfileUseCase,
    private val auth: AuthRepository,
    private val preferences: PreferencesRepository,
    private val account: AccountRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(ProfileUiState())
    val state: StateFlow<ProfileUiState> = _state.asStateFlow()
    val themeMode: StateFlow<ThemeMode> = preferences.themeMode

    init {
        viewModelScope.launch {
            profiles.observe().collect { p ->
                _state.update { s ->
                    when {
                        p == null -> s.copy(profile = null)
                        // Never overwrite what the user is typing; otherwise show the latest data.
                        s.dirty && s.form != null -> s.copy(profile = p, loading = false)
                        else -> s.copy(profile = p, form = ProfileForm.from(p), loading = false)
                    }
                }
            }
        }
    }

    /** Called when the screen appears, on resume and on pull-to-refresh. */
    fun refresh() {
        if (_state.value.refreshing) return
        _state.update { it.copy(refreshing = true) }
        viewModelScope.launch {
            val result = profiles.refresh()
            _state.update { s ->
                when (result) {
                    is Outcome.Success -> s.copy(refreshing = false, loading = false)
                    is Outcome.Failure -> s.copy(
                        refreshing = false,
                        loading = false,
                        message = if (result.error == AppError.Network && s.profile != null) {
                            "Offline. Showing your saved profile."
                        } else {
                            result.error.userMessage()
                        },
                        messageIsError = true,
                    )
                }
            }
        }
    }

    fun edit(change: ProfileForm.() -> ProfileForm) = _state.update { s ->
        val form = s.form ?: return@update s
        s.copy(form = form.change(), dirty = true, message = null)
    }

    fun discardChanges() = _state.update { s ->
        s.copy(form = s.profile?.let(ProfileForm::from), dirty = false, fieldErrors = emptyMap(), message = null)
    }

    fun save() {
        val s = _state.value
        val form = s.form ?: return
        val profile = s.profile ?: return
        if (s.saving) return
        val (draft, parseErrors) = form.parse()
        if (draft == null) {
            _state.update { it.copy(fieldErrors = parseErrors, message = "Check the highlighted fields.", messageIsError = true) }
            return
        }
        _state.update { it.copy(saving = true, fieldErrors = emptyMap(), message = null) }
        viewModelScope.launch {
            when (val result = saveProfile(draft, profile.version)) {
                is Outcome.Success -> _state.update {
                    it.copy(saving = false, dirty = false, profile = result.value, form = ProfileForm.from(result.value), message = "Profile saved.", messageIsError = false)
                }
                is Outcome.Failure -> _state.update {
                    when (val e = result.error) {
                        is AppError.Validation -> it.copy(saving = false, fieldErrors = e.fieldErrors, message = e.message ?: "Check the highlighted fields.", messageIsError = true)
                        // The repository already reloaded the other device's version: show it.
                        is AppError.Conflict -> it.copy(saving = false, dirty = false, form = it.profile?.let(ProfileForm::from), message = e.message, messageIsError = true)
                        else -> it.copy(saving = false, message = e.userMessage(), messageIsError = true)
                    }
                }
            }
        }
    }

    fun setThemeMode(mode: ThemeMode) = preferences.setThemeMode(mode)

    fun signOut() {
        viewModelScope.launch { auth.logout() }
    }

    private fun data(change: YourDataState.() -> YourDataState) = _state.update { it.copy(data = it.data.change()) }

    /** Downloads the export; the screen then asks where to save it and reports back with [exportHandled]. */
    fun exportData() {
        if (_state.value.data.exporting || _state.value.data.export != null) return
        data { copy(exporting = true, exportMessage = null, exportFailed = false) }
        viewModelScope.launch {
            when (val result = account.export()) {
                is Outcome.Success -> data { copy(exporting = false, export = result.value) }
                is Outcome.Failure -> data { copy(exporting = false, exportMessage = result.error.userMessage(), exportFailed = true) }
            }
        }
    }

    /** [error] if saving failed; nothing if the user cancelled. */
    fun exportHandled(saved: Boolean, error: String? = null) = data {
        copy(
            export = null,
            exportMessage = error ?: "Saved: ${export?.name}".takeIf { saved },
            exportFailed = error != null,
        )
    }

    fun openDelete() = data { copy(deleteOpen = true, password = "", deleteError = null) }

    fun closeDelete() = data { if (deleting) this else copy(deleteOpen = false, password = "", deleteError = null) }

    fun onDeletePassword(v: String) = data { copy(password = v, deleteError = null) }

    /** On success the session ends, which takes the app back to sign-in; nothing else to show. */
    fun deleteAccount() {
        val d = _state.value.data
        if (d.deleting) return
        if (d.password.isEmpty()) {
            data { copy(deleteError = "Enter your password.") }
            return
        }
        data { copy(deleting = true, deleteError = null) }
        viewModelScope.launch {
            when (val result = account.delete(d.password)) {
                is Outcome.Success -> data { YourDataState() }
                is Outcome.Failure -> data { copy(deleting = false, deleteError = result.error.userMessage()) }
            }
        }
    }
}
