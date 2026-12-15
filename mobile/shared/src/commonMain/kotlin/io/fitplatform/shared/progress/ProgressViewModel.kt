package io.fitplatform.shared.progress

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.contracts.api.progress.ProgressDto
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.ProfileRepository
import io.fitplatform.domain.ProgressRepository
import io.fitplatform.domain.userMessage
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What the running chart shows a week by. */
enum class VolumeMeasure { TIME, DISTANCE }

data class ProgressState(
    val weeks: Int = 12,
    val loading: Boolean = true,
    /** The last one fetched, for any range: kept while another loads or a fetch fails. */
    val progress: ProgressDto? = null,
    val error: String? = null,
    val units: UnitSystem = UnitSystem.METRIC,
    val measure: VolumeMeasure = VolumeMeasure.TIME,
    /** The week picked on the running chart, by index; the last one until you pick. */
    val selectedWeek: Int? = null,
    /** The day picked on the load chart, by index; today until you pick. */
    val selectedDay: Int? = null,
)

/** The Progress tab: your running over 12, 26 or 52 weeks, fetched each time the tab opens. */
class ProgressViewModel(private val repo: ProgressRepository, profiles: ProfileRepository) : ViewModel() {
    private val _state = MutableStateFlow(ProgressState())
    val state: StateFlow<ProgressState> = _state.asStateFlow()
    private var fetch: Job? = null

    init {
        viewModelScope.launch { profiles.observe().filterNotNull().collect { p -> _state.update { it.copy(units = p.unitSystem) } } }
        refresh()
    }

    fun refresh() {
        val weeks = _state.value.weeks
        _state.update { it.copy(loading = true, error = null) }
        fetch?.cancel()
        fetch = viewModelScope.launch {
            when (val r = repo.progress(weeks)) {
                is Outcome.Success -> _state.update { it.copy(loading = false, progress = r.value, selectedWeek = null, selectedDay = null) }
                is Outcome.Failure -> _state.update { it.copy(loading = false, error = r.error.userMessage()) }
            }
        }
    }

    fun setRange(weeks: Int) {
        if (weeks == _state.value.weeks || weeks !in ProgressDto.RANGES) return
        _state.update { it.copy(weeks = weeks) }
        refresh()
    }

    fun setMeasure(measure: VolumeMeasure) = _state.update { it.copy(measure = measure) }

    fun selectWeek(index: Int) = _state.update { it.copy(selectedWeek = index) }

    fun selectDay(index: Int) = _state.update { it.copy(selectedDay = index) }
}
