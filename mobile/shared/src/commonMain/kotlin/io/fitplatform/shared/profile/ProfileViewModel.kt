package io.fitplatform.shared.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.fitplatform.contracts.api.plan.RunningZonesDto
import io.fitplatform.contracts.api.profile.Sex
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.domain.AppError
import io.fitplatform.domain.AccountRepository
import io.fitplatform.domain.AuthRepository
import io.fitplatform.domain.LocalFile
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.Profile
import io.fitplatform.domain.ProfileDraft
import io.fitplatform.domain.ProfileRepository
import io.fitplatform.domain.SaveProfileUseCase
import io.fitplatform.domain.TrainingRepository
import io.fitplatform.domain.userMessage
import io.fitplatform.shared.UiText
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.profile_birth_date_format
import io.fitplatform.shared.resources.profile_check_fields
import io.fitplatform.shared.resources.profile_enter_number
import io.fitplatform.shared.resources.profile_enter_password
import io.fitplatform.shared.resources.profile_enter_whole_number
import io.fitplatform.shared.resources.profile_export_saved
import io.fitplatform.shared.resources.profile_offline
import io.fitplatform.shared.resources.profile_saved
import io.fitplatform.shared.uiText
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
    fun parse(): Pair<ProfileDraft?, Map<String, UiText>> {
        val errors = mutableMapOf<String, UiText>()
        fun dec(field: String, v: String): Double? =
            v.trim().replace(',', '.').takeIf { it.isNotEmpty() }?.let { it.toDoubleOrNull() ?: null.also { errors[field] = uiText(Res.string.profile_enter_number) } }
        fun int(field: String, v: String): Int? =
            v.trim().takeIf { it.isNotEmpty() }?.let { it.toIntOrNull() ?: null.also { errors[field] = uiText(Res.string.profile_enter_whole_number) } }
        val birth = birthDate.trim().takeIf { it.isNotEmpty() }?.let {
            runCatching { LocalDate.parse(it) }.getOrNull() ?: null.also { errors["birthDate"] = uiText(Res.string.profile_birth_date_format) }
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

    /** This form on top of [new]: what was changed since [old] stays, the rest is [new]'s. */
    fun rebased(old: ProfileForm, new: ProfileForm): ProfileForm {
        fun <T> pick(of: (ProfileForm) -> T): T = if (of(this) != of(old)) of(this) else of(new)
        return ProfileForm(
            displayName = pick { it.displayName },
            timezone = pick { it.timezone },
            unitSystem = pick { it.unitSystem },
            birthDate = pick { it.birthDate },
            sex = pick { it.sex },
            heightCm = pick { it.heightCm },
            weightKg = pick { it.weightKg },
            maxHr = pick { it.maxHr },
            restingHr = pick { it.restingHr },
            restDays = pick { it.restDays },
        )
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
    val fieldErrors: Map<String, UiText> = emptyMap(),
    val message: UiText? = null,
    val messageIsError: Boolean = false,
    val data: YourDataState = YourDataState(),
    /** Heart rate zones, and the paces recent runs show; null until the server has said. */
    val running: RunningZonesDto? = null,
)

/** Exporting your data and deleting the account. */
data class YourDataState(
    /** "Export everything?" is open: nothing starts until it is answered. */
    val exportAsked: Boolean = false,
    val exporting: Boolean = false,
    /** A downloaded export waiting for the user to pick where it goes. */
    val export: LocalFile? = null,
    val exportMessage: UiText? = null,
    val exportFailed: Boolean = false,
    val deleteOpen: Boolean = false,
    val password: String = "",
    val deleting: Boolean = false,
    val deleteError: UiText? = null,
)

class ProfileViewModel(
    private val profiles: ProfileRepository,
    private val saveProfile: SaveProfileUseCase,
    private val auth: AuthRepository,
    private val account: AccountRepository,
    private val training: TrainingRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(ProfileUiState())
    val state: StateFlow<ProfileUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            profiles.observe().collect { p ->
                _state.update { s ->
                    when {
                        p == null -> s.copy(profile = null)
                        // Never overwrite what the user is typing; otherwise show the latest data.
                        // What they didn't touch follows along, so saving can't undo a change made elsewhere.
                        s.dirty && s.form != null -> s.copy(
                            profile = p, loading = false,
                            form = if (s.saving || s.profile == null) s.form else s.form.rebased(ProfileForm.from(s.profile), ProfileForm.from(p)),
                        )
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
        viewModelScope.launch { (training.runningZones() as? Outcome.Success)?.let { r -> _state.update { it.copy(running = r.value) } } }
        viewModelScope.launch {
            val result = profiles.refresh()
            _state.update { s ->
                when (result) {
                    is Outcome.Success -> s.copy(refreshing = false, loading = false)
                    is Outcome.Failure -> s.copy(
                        refreshing = false,
                        loading = false,
                        message = if (result.error == AppError.Network && s.profile != null) {
                            uiText(Res.string.profile_offline)
                        } else {
                            UiText.Plain(result.error.userMessage())
                        },
                        messageIsError = true,
                    )
                }
            }
        }
    }

    fun edit(change: ProfileForm.() -> ProfileForm) = _state.update { s ->
        val form = s.form?.change() ?: return@update s
        // Put back as it was, there is nothing to save; while a save is under way, that is a change to what it sends.
        s.copy(form = form, dirty = s.saving || form != s.profile?.let(ProfileForm::from), message = null, fieldErrors = emptyMap())
    }

    /** Changes something and saves it right away; what changes while a save is under way is saved after it. */
    fun pick(change: ProfileForm.() -> ProfileForm) {
        edit(change)
        save()
    }

    fun dismissMessage() = _state.update { it.copy(message = null) }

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
            _state.update { it.copy(fieldErrors = parseErrors, message = CHECK_FIELDS, messageIsError = true) }
            return
        }
        _state.update { it.copy(saving = true, fieldErrors = emptyMap(), message = null) }
        viewModelScope.launch {
            when (val result = saveProfile(draft, profile.version)) {
                is Outcome.Success -> {
                    var more = false
                    _state.update {
                        more = it.form != form
                        if (more) {
                            it.copy(saving = false, profile = result.value)
                        } else {
                            it.copy(saving = false, dirty = false, profile = result.value, form = ProfileForm.from(result.value), message = uiText(Res.string.profile_saved), messageIsError = false)
                        }
                    }
                    if (more) save()
                }
                is Outcome.Failure -> _state.update {
                    when (val e = result.error) {
                        is AppError.Validation -> it.copy(
                            saving = false,
                            fieldErrors = e.fieldErrors.mapValues { (_, v) -> UiText.Plain(v) },
                            message = e.message?.let(UiText::Plain) ?: CHECK_FIELDS,
                            messageIsError = true,
                        )
                        // The repository already reloaded the other device's version: show it.
                        is AppError.Conflict -> it.copy(saving = false, dirty = false, form = it.profile?.let(ProfileForm::from), message = UiText.Plain(e.message), messageIsError = true)
                        else -> it.copy(saving = false, message = UiText.Plain(e.userMessage()), messageIsError = true)
                    }
                }
            }
        }
    }

    fun signOut() {
        viewModelScope.launch { auth.logout() }
    }

    private fun data(change: YourDataState.() -> YourDataState) = _state.update { it.copy(data = it.data.change()) }

    fun askExport() = data { if (exporting || export != null) this else copy(exportAsked = true) }

    fun closeExport() = data { copy(exportAsked = false) }

    /** Downloads the export; the screen then asks where to save it and reports back with [exportHandled]. */
    fun exportData() {
        if (_state.value.data.exporting || _state.value.data.export != null) return data { copy(exportAsked = false) }
        data { copy(exportAsked = false, exporting = true, exportMessage = null, exportFailed = false) }
        viewModelScope.launch {
            when (val result = account.export()) {
                is Outcome.Success -> data { copy(exporting = false, export = result.value) }
                is Outcome.Failure -> data { copy(exporting = false, exportMessage = UiText.Plain(result.error.userMessage()), exportFailed = true) }
            }
        }
    }

    /** [error] if saving failed; nothing if the user cancelled. */
    fun exportHandled(saved: Boolean, error: UiText? = null) = data {
        copy(
            export = null,
            exportMessage = error ?: export?.takeIf { saved }?.let { uiText(Res.string.profile_export_saved, it.name) },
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
            data { copy(deleteError = uiText(Res.string.profile_enter_password)) }
            return
        }
        data { copy(deleting = true, deleteError = null) }
        viewModelScope.launch {
            when (val result = account.delete(d.password)) {
                is Outcome.Success -> data { YourDataState() }
                is Outcome.Failure -> data { copy(deleting = false, deleteError = UiText.Plain(result.error.userMessage())) }
            }
        }
    }

    private companion object {
        val CHECK_FIELDS: UiText = uiText(Res.string.profile_check_fields)
    }
}
