package io.fitplatform.shared.activities

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.fitplatform.domain.ActivityRepository
import io.fitplatform.domain.ImportSummary
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.inYourLanguage
import io.fitplatform.domain.userMessage
import io.fitplatform.shared.UiText
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.activities_importing
import io.fitplatform.shared.resources.import_duplicates
import io.fitplatform.shared.resources.import_failed
import io.fitplatform.shared.resources.import_imported
import io.fitplatform.shared.resources.import_nothing
import io.fitplatform.shared.resources.import_skipped
import io.fitplatform.shared.uiText
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ImportState(val importing: Boolean = false, val message: UiText? = null, val messageIsError: Boolean = false)

/** Activities from files, picked in Settings. */
class ImportViewModel(private val activities: ActivityRepository) : ViewModel() {
    private val _state = MutableStateFlow(ImportState())
    val state: StateFlow<ImportState> = _state.asStateFlow()

    fun import(file: PickedFile) {
        if (_state.value.importing) return
        _state.value = ImportState(importing = true, message = uiText(Res.string.activities_importing, file.name))
        viewModelScope.launch {
            _state.value = when (val result = activities.import(file.name, file.bytes)) {
                is Outcome.Success -> importMessage(result.value).let { (text, isError) -> ImportState(message = text, messageIsError = isError) }
                is Outcome.Failure -> ImportState(message = UiText.Plain(result.error.userMessage()), messageIsError = true)
            }
        }
    }

    fun showError(message: UiText) = _state.update { it.copy(message = message, messageIsError = true) }

    fun dismissMessage() = _state.update { it.copy(message = null) }

    companion object {
        /**
         * What happened to each file, in one or two sentences; an error only if nothing new came in. The first file
         * that failed is named, with the server's reason.
         */
        fun importMessage(s: ImportSummary): Pair<UiText, Boolean> {
            val parts = buildList {
                if (s.imported > 0) add(UiText.Counted(Res.plurals.import_imported, s.imported))
                if (s.duplicates > 0) add(UiText.Counted(Res.plurals.import_duplicates, s.duplicates))
                if (s.failed > 0) {
                    add(UiText.Counted(Res.plurals.import_failed, s.failed))
                    s.problems.firstOrNull()?.let { add(UiText.Plain("${it.fileName}: ${it.message.inYourLanguage()}")) }
                }
                if (s.skipped > 0) add(UiText.Counted(Res.plurals.import_skipped, s.skipped))
            }
            val text = if (parts.isEmpty()) uiText(Res.string.import_nothing) else UiText.Joined(parts)
            return text to (s.imported == 0 && s.failed > 0)
        }
    }
}
