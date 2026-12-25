package io.fitplatform.shared.rank

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.fitplatform.contracts.api.rank.TownRankDto
import io.fitplatform.contracts.api.rank.TownRunnerDto
import io.fitplatform.designsystem.FitSecondaryButton
import io.fitplatform.designsystem.SmallNote
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.TownRankRepository
import io.fitplatform.shared.calendar.ConfirmDialog
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.rank_town
import io.fitplatform.shared.resources.rank_town_alone
import io.fitplatform.shared.resources.rank_town_join
import io.fitplatform.shared.resources.rank_town_leave
import io.fitplatform.shared.resources.rank_town_ok
import io.fitplatform.shared.resources.rank_town_seen
import io.fitplatform.shared.resources.rank_town_text
import io.fitplatform.shared.ui.TestTags
import io.fitplatform.domain.userMessage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/** [rank] is null until fetched, and stays so without a connection: the page is whole without it. */
data class TownRankState(val rank: TownRankDto? = null, val busy: Boolean = false, val error: String? = null)

class TownRankViewModel(private val ranks: TownRankRepository) : ViewModel() {
    private val _state = MutableStateFlow(TownRankState())
    val state: StateFlow<TownRankState> = _state.asStateFlow()

    init {
        look()
    }

    fun look() {
        viewModelScope.launch { (ranks.get() as? Outcome.Success)?.let { r -> _state.update { it.copy(rank = r.value) } } }
    }

    fun join(on: Boolean) {
        if (_state.value.busy) return
        _state.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            when (val r = ranks.join(on)) {
                is Outcome.Success -> _state.value = TownRankState(r.value)
                is Outcome.Failure -> _state.update { it.copy(busy = false, error = r.error.userMessage()) }
            }
        }
    }
}

/** A runner and their place; those with the same points share one. */
data class TownPlace(val place: Int, val runner: TownRunnerDto)

internal object TownRankMath {
    /** With [mine] for your own points, and [held] for your rank: the phone may know of a run the server doesn't yet. */
    fun places(t: TownRankDto, mine: Int, held: Int = mine): List<TownPlace> {
        val all = t.runners.map { if (it.you) it.copy(points = mine, held = held) else it }.sortedByDescending { it.points }
        return all.map { r -> TownPlace(1 + all.count { it.points > r.points }, r) }
    }
}

/** Under the runners in town: the way in, or out again. */
@Composable
internal fun TownRankPart(s: TownRankState, onJoin: (Boolean) -> Unit) {
    var asking by remember { mutableStateOf(false) }
    val t = s.rank ?: return
    SmallNote(stringResource(if (!t.joined) Res.string.rank_town_text else if (t.runners.size == 1) Res.string.rank_town_alone else Res.string.rank_town_seen))
    FitSecondaryButton(
        stringResource(if (t.joined) Res.string.rank_town_leave else Res.string.rank_town_join), { if (t.joined) onJoin(false) else asking = true },
        Modifier.fillMaxWidth().padding(top = 14.dp).testTag(TestTags.TOWN_RANK_JOIN), loading = s.busy,
    )
    s.error?.let { SmallNote(it, Modifier.padding(top = 10.dp)) }
    if (asking) {
        ConfirmDialog(
            stringResource(Res.string.rank_town, t.town.orEmpty()), stringResource(Res.string.rank_town_seen), stringResource(Res.string.rank_town_ok),
            onConfirm = { onJoin(true) }, onDismiss = { asking = false },
        )
    }
}
