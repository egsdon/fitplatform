package io.fitplatform.shared.rank

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.fitplatform.contracts.api.rank.TownRankDto
import io.fitplatform.contracts.api.rank.TownRunnerDto
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitRow
import io.fitplatform.designsystem.FitSecondaryButton
import io.fitplatform.designsystem.RowsCard
import io.fitplatform.designsystem.SectionTitle
import io.fitplatform.designsystem.SmallNote
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.TownRankRepository
import io.fitplatform.shared.progress.RecoveryFormat
import io.fitplatform.shared.calendar.ConfirmDialog
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.rank_town
import io.fitplatform.shared.resources.rank_town_alone
import io.fitplatform.shared.resources.rank_town_join
import io.fitplatform.shared.resources.rank_town_leave
import io.fitplatform.shared.resources.rank_town_ok
import io.fitplatform.shared.resources.rank_town_seen
import io.fitplatform.shared.resources.rank_town_text
import io.fitplatform.shared.safety.Other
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
    /** With [mine] for your own points: the phone may know of a run the server doesn't yet. */
    fun places(t: TownRankDto, mine: Int): List<TownPlace> {
        val all = t.runners.map { if (it.you) it.copy(points = mine) else it }.sortedByDescending { it.points }
        return all.map { r -> TownPlace(1 + all.count { it.points > r.points }, r) }
    }
}

/** The runners in town by points, or the way in. */
@Composable
internal fun TownRankPart(town: String, s: TownRankState, points: Int, onJoin: (Boolean) -> Unit, onOther: (Other) -> Unit) {
    var asking by remember { mutableStateOf(false) }
    val t = s.rank ?: return
    SectionTitle(stringResource(Res.string.rank_town, town))
    if (t.joined) {
        val places = remember(t, points) { TownRankMath.places(t, points) }
        RowsCard(
            places.map { p ->
                @Composable {
                    val rank = RankMath.at(p.runner.points)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("${p.place}", Modifier.widthIn(min = 22.dp), style = MaterialTheme.typography.titleMedium, color = FitColors.Muted)
                        RankBadge(rank?.tier, rank?.division, size = 34.dp)
                        FitRow(p.runner.name, Modifier.weight(1f), value = RecoveryFormat.grouped(p.runner.points), titleColor = if (p.runner.you) FitColors.Accent else FitColors.White, onClick = if (p.runner.you || p.runner.id.isEmpty()) null else ({ onOther(Other(p.runner.id, p.runner.name)) }))
                    }
                }
            },
            Modifier.testTag(TestTags.TOWN_RANK),
        )
        if (places.size == 1) SmallNote(stringResource(Res.string.rank_town_alone), Modifier.padding(top = 10.dp))
    } else {
        SmallNote(stringResource(Res.string.rank_town_text))
    }
    FitSecondaryButton(
        stringResource(if (t.joined) Res.string.rank_town_leave else Res.string.rank_town_join), { if (t.joined) onJoin(false) else asking = true },
        Modifier.fillMaxWidth().padding(top = 14.dp).testTag(TestTags.TOWN_RANK_JOIN), loading = s.busy,
    )
    s.error?.let { SmallNote(it, Modifier.padding(top = 10.dp)) }
    if (asking) {
        ConfirmDialog(
            stringResource(Res.string.rank_town, town), stringResource(Res.string.rank_town_seen), stringResource(Res.string.rank_town_ok),
            onConfirm = { onJoin(true) }, onDismiss = { asking = false },
        )
    }
}
