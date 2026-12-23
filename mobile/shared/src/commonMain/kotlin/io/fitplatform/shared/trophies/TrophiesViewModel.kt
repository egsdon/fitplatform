package io.fitplatform.shared.trophies

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.domain.ProfileRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class TrophiesState(
    /** Null until worked out. */
    val trophies: List<Trophy>? = null,
    /** Those earned since the page was last open. */
    val fresh: Set<TrophyKind> = emptySet(),
    val units: UnitSystem = UnitSystem.METRIC,
)

/** The trophies page: once shown, what it shows is no longer new. */
class TrophiesViewModel(private val book: TrophyBook, profiles: ProfileRepository) : ViewModel() {
    private val _state = MutableStateFlow(TrophiesState())
    val state: StateFlow<TrophiesState> = _state.asStateFlow()

    init {
        val seenBefore = book.seen.value
        viewModelScope.launch { profiles.observe().filterNotNull().collect { p -> _state.update { it.copy(units = p.unitSystem) } } }
        viewModelScope.launch { book.refreshTown() }
        viewModelScope.launch {
            book.observe().collect { list ->
                _state.update { it.copy(trophies = list, fresh = TrophyMath.unseen(list, seenBefore).map { t -> t.kind }.toSet()) }
                book.see(list)
            }
        }
    }
}
