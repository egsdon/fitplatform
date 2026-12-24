package io.fitplatform.shared.activities

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.contracts.api.streets.RunStreetsDto
import io.fitplatform.contracts.api.streets.TakenStreetDto
import io.fitplatform.domain.ActivityRepository
import io.fitplatform.domain.ActivitySummary
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.StreetsRepository
import io.fitplatform.shared.UiText
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.after_also_saved
import io.fitplatform.shared.resources.after_saved
import io.fitplatform.shared.resources.after_took
import io.fitplatform.shared.resources.arrived_done
import io.fitplatform.shared.resources.arrived_run
import io.fitplatform.shared.resources.town_and_more
import io.fitplatform.shared.town.TownShape
import io.fitplatform.shared.uiText
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What a run was and brought: the numbers and points at once, its streets once the server has them. */
internal data class AfterRun(
    val run: ActivitySummary? = null,
    val units: UnitSystem = UnitSystem.METRIC,
    /** What stands out about it, or a few words in the chosen tone. */
    val special: UiText? = null,
    val won: Won = Won(),
    val streets: RunStreetsDto = RunStreetsDto(),
    val shape: TownShape? = null,
    /** Whether the server was asked, whatever it said: the town isn't drawn anew after that. */
    val asked: Boolean = false,
) {
    val points: Int get() = won.points

    /** The street whose new sign goes up: the largest one it took. */
    val sign: TakenStreetDto? get() = streets.took.firstOrNull()
    val more: List<TakenStreetDto> get() = streets.took.drop(1)

    fun title(): UiText = when {
        sign != null -> UiText.Counted(Res.plurals.after_took, streets.took.size)
        run?.sport == Sport.RUNNING -> uiText(Res.string.arrived_run)
        else -> uiText(Res.string.arrived_done)
    }

    /** Under the title: the streets it saved, or else what stands out. */
    fun line(): UiText? {
        val first = streets.saved.firstOrNull() ?: return special.takeIf { sign == null }
        val names = if (streets.saved.size == 1) UiText.Plain(first) else uiText(Res.string.town_and_more, first, streets.saved.size - 1)
        return uiText(if (sign != null) Res.string.after_also_saved else Res.string.after_saved, names)
    }
}

/** [tell]: what there is to say about a run among all of them. */
internal class AfterRunViewModel(
    id: String,
    activities: ActivityRepository,
    streets: StreetsRepository,
    units: Flow<UnitSystem?>,
    tell: suspend (ActivitySummary, List<ActivitySummary>, UnitSystem) -> UiText?,
) : ViewModel() {
    private val _state = MutableStateFlow(AfterRun())
    val state: StateFlow<AfterRun> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            combine(activities.observe().distinctUntilChanged(), units.map { it ?: UnitSystem.METRIC }, streets.observe()) { all, u, town ->
                val run = all.firstOrNull { it.id == id } ?: return@combine null
                val was = _state.value
                // Said once: it doesn't change with the town.
                val special = if (was.run == run && was.units == u) was.special else tell(run, all, u)
                _state.update { it.copy(run = run, units = u, special = special, won = Won.of(run, town), shape = town?.let(TownShape::of)) }
            }.collect { }
        }
        viewModelScope.launch {
            val run = activities.cachedSummary(id) ?: (activities.refreshDetail(id) as? Outcome.Success)?.value?.detail?.summary
            if (run?.sport == Sport.RUNNING && run.polyline != null) {
                streets.refresh(left = false)
                (streets.ofRun(id) as? Outcome.Success)?.let { r -> _state.update { it.copy(streets = r.value) } }
            }
            _state.update { it.copy(asked = true) }
        }
    }
}
