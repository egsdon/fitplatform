package io.fitplatform.shared.activities

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.domain.ActivityRepository
import io.fitplatform.domain.ActivitySummary
import io.fitplatform.domain.AppError
import io.fitplatform.domain.ImportSummary
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.ProfileRepository
import io.fitplatform.domain.userMessage
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ActivitiesUiState(
    val activities: List<ActivitySummary> = emptyList(),
    /** False until the cache has been read once; distinguishes "loading" from "no activities". */
    val loaded: Boolean = false,
    val sports: List<Sport> = emptyList(),
    val filter: Sport? = null,
    val units: UnitSystem = UnitSystem.METRIC,
    /** The profile's IANA zone, for activities whose file had no local time. */
    val timezone: String? = null,
    val syncing: Boolean = false,
    val importing: Boolean = false,
    val message: String? = null,
    val messageIsError: Boolean = false,
)

class ActivitiesViewModel(
    private val activities: ActivityRepository,
    profiles: ProfileRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(ActivitiesUiState())
    val state: StateFlow<ActivitiesUiState> = _state.asStateFlow()
    private val filter = MutableStateFlow<Sport?>(null)

    init {
        viewModelScope.launch {
            @OptIn(ExperimentalCoroutinesApi::class)
            filter.flatMapLatest { activities.observe(it) }.collect { list ->
                _state.update { it.copy(activities = list, loaded = true) }
            }
        }
        viewModelScope.launch {
            activities.observeSports().collect { sports ->
                // A filter for a sport that no longer exists (its last activity was deleted) would show nothing.
                if (filter.value != null && filter.value !in sports) setFilter(null)
                _state.update { it.copy(sports = sports.sortedBy(Sport::ordinal)) }
            }
        }
        viewModelScope.launch {
            profiles.observe().collect { p ->
                if (p != null) _state.update { it.copy(units = p.unitSystem, timezone = p.timezone) }
            }
        }
    }

    fun setFilter(sport: Sport?) {
        filter.value = sport
        _state.update { it.copy(filter = sport) }
    }

    /** On appear, on resume and on pull-to-refresh. Cached activities stay visible while it runs. */
    fun sync() {
        if (_state.value.syncing) return
        _state.update { it.copy(syncing = true) }
        viewModelScope.launch {
            val result = activities.sync()
            _state.update { s ->
                when (result) {
                    is Outcome.Success -> s.copy(syncing = false, message = s.message.takeUnless { s.messageIsError && it == OFFLINE })
                    is Outcome.Failure -> s.copy(
                        syncing = false,
                        message = if (result.error == AppError.Network) OFFLINE else result.error.userMessage(),
                        messageIsError = true,
                    )
                }
            }
        }
    }

    fun import(file: PickedFile) {
        if (_state.value.importing) return
        _state.update { it.copy(importing = true, message = "Importing ${file.name}…", messageIsError = false) }
        viewModelScope.launch {
            val result = activities.import(file.name, file.bytes)
            _state.update { s ->
                when (result) {
                    is Outcome.Success -> {
                        val (text, isError) = importMessage(result.value)
                        s.copy(importing = false, message = text, messageIsError = isError)
                    }
                    is Outcome.Failure -> s.copy(importing = false, message = result.error.userMessage(), messageIsError = true)
                }
            }
        }
    }

    fun showError(message: String) = _state.update { it.copy(message = message, messageIsError = true) }

    fun dismissMessage() = _state.update { it.copy(message = null) }

    companion object {
        const val OFFLINE = "Offline. Showing your saved activities."

        /** What happened to each file, in one or two sentences; an error only if nothing new came in. */
        fun importMessage(s: ImportSummary): Pair<String, Boolean> {
            val parts = buildList {
                if (s.imported > 0) add("Imported ${plural(s.imported, "activity", "activities")}.")
                if (s.duplicates > 0) add("${plural(s.duplicates, "was", "were", withCount = true)} already in your list.")
                if (s.failed > 0) {
                    val first = s.problems.firstOrNull()
                    val detail = first?.let { " ${it.fileName}: ${it.message}" }.orEmpty()
                    add("${plural(s.failed, "file", "files")} couldn't be imported.$detail")
                }
                if (s.skipped > 0) add("Skipped ${plural(s.skipped, "file that isn't", "files that aren't")} FIT.")
            }
            val text = parts.joinToString(" ").ifEmpty { "Nothing to import." }
            return text to (s.imported == 0 && s.failed > 0)
        }

        private fun plural(n: Int, one: String, many: String, withCount: Boolean = true): String {
            val word = if (n == 1) one else many
            return if (withCount) "$n $word" else word
        }
    }
}
