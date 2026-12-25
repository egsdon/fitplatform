package io.streethold.shared.town

import io.streethold.shared.resources.street_offline
import io.streethold.shared.resources.Res
import io.streethold.shared.uiText
import io.streethold.shared.UiText
import io.streethold.domain.AppError
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.streethold.contracts.api.streets.AreaDto
import io.streethold.contracts.api.streets.StreetDto
import io.streethold.contracts.api.streets.TerritoryDto
import io.streethold.designsystem.Lamp
import io.streethold.designsystem.SignState
import io.streethold.designsystem.lamps
import io.streethold.domain.Outcome
import io.streethold.domain.StreetsRepository
import io.streethold.domain.userMessage
import io.streethold.shared.streets.colorOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal data class StreetState(
    val street: StreetDto? = null,
    /** The part of town it lies in, to find a way there; null when it is in none. */
    val area: String? = null,
    val error: UiText? = null,
)

/** One street, asked for anew each time its page opens. */
internal class StreetViewModel(name: String, streets: StreetsRepository) : ViewModel() {
    private val _state = MutableStateFlow(StreetState())
    val state: StateFlow<StreetState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            streets.observe().collect { t -> _state.update { it.copy(area = t?.territory?.areas?.firstOrNull { a -> a.streets.any { x -> x.name == name } }?.id) } }
        }
        viewModelScope.launch {
            when (val r = streets.street(name)) {
                is Outcome.Success -> _state.update { it.copy(street = r.value) }
                is Outcome.Failure -> _state.update { it.copy(error = if (r.error == AppError.Network) uiText(Res.string.street_offline) else UiText.Plain(r.error.userMessage())) }
            }
        }
    }
}

/** A lamp for each day it was run; the one that goes out next only matters while the street is yours. */
internal fun StreetDto.litLamps(): List<Lamp> = lamps(days.toSet(), next = days.maxOrNull().takeIf { yours }, days = TerritoryDto.DAYS)

internal fun StreetDto.sign(): SignState {
    val left = daysLeft
    return when {
        yours && ((left != null && left < AreaDto.SOON) || rivalNeeds == 1) -> SignState.Loose
        yours -> SignState.Yours
        owner != null -> SignState.Theirs(colorOf(slot))
        else -> SignState.Nobody
    }
}
