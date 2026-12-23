package io.fitplatform.shared.friends

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.fitplatform.contracts.api.friends.CrewBattleDto
import io.fitplatform.contracts.api.friends.CrewBattleState
import io.fitplatform.contracts.api.friends.CrewDto
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.designsystem.FitBar
import io.fitplatform.designsystem.FitCard
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitPage
import io.fitplatform.designsystem.FitPrimaryButton
import io.fitplatform.designsystem.FitRow
import io.fitplatform.designsystem.FitSecondaryButton
import io.fitplatform.designsystem.FitSheet
import io.fitplatform.designsystem.FitTextButton
import io.fitplatform.designsystem.FitTextField
import io.fitplatform.designsystem.RowsCard
import io.fitplatform.designsystem.SkyHills
import io.fitplatform.designsystem.SmallNote
import io.fitplatform.designsystem.part
import io.fitplatform.shared.Dates
import io.fitplatform.shared.UiText
import io.fitplatform.shared.activities.ActivityFormat
import io.fitplatform.shared.calendar.ConfirmDialog
import io.fitplatform.shared.plus.PlusBook
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.action_try_again
import io.fitplatform.shared.resources.battle_against
import io.fitplatform.shared.resources.battle_ask
import io.fitplatform.shared.resources.battle_asked
import io.fitplatform.shared.resources.battle_draw
import io.fitplatform.shared.resources.battle_from
import io.fitplatform.shared.resources.battle_invited
import io.fitplatform.shared.resources.battle_lost
import io.fitplatform.shared.resources.battle_no
import io.fitplatform.shared.resources.battle_rule
import io.fitplatform.shared.resources.battle_take_back
import io.fitplatform.shared.resources.battle_text
import io.fitplatform.shared.resources.battle_us
import io.fitplatform.shared.resources.battle_won
import io.fitplatform.shared.resources.battle_yes
import io.fitplatform.shared.resources.crew_done
import io.fitplatform.shared.resources.crew_go
import io.fitplatform.shared.resources.crew_join
import io.fitplatform.shared.resources.crew_leave
import io.fitplatform.shared.resources.crew_leave_ok
import io.fitplatform.shared.resources.crew_leave_text
import io.fitplatform.shared.resources.crew_name
import io.fitplatform.shared.resources.crew_note
import io.fitplatform.shared.resources.crew_of
import io.fitplatform.shared.resources.crew_runners
import io.fitplatform.shared.resources.crew_start
import io.fitplatform.shared.resources.crew_text
import io.fitplatform.shared.resources.crew_title
import io.fitplatform.shared.resources.relay_start
import io.fitplatform.shared.resources.relay_stop
import io.fitplatform.shared.resources.relay_stop_ok
import io.fitplatform.shared.resources.relay_stop_text
import io.fitplatform.shared.resources.value_percent
import io.fitplatform.shared.ui.BackButton
import io.fitplatform.shared.ui.SkyLineText
import io.fitplatform.shared.ui.SkyTitle
import io.fitplatform.shared.ui.SkyTop
import io.fitplatform.shared.ui.TestTags
import io.fitplatform.shared.ui.loadingPart
import io.fitplatform.shared.ui.messagePart
import kotlinx.coroutines.flow.map
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

/** How far the crew is this week. */
@Composable
internal fun crewWords(crew: CrewDto, units: UnitSystem): String {
    val done = ActivityFormat.distanceShort(crew.doneM, units).resolve()
    return if (crew.doneM >= crew.goalM) stringResource(Res.string.crew_done, done)
    else stringResource(Res.string.crew_of, done, ActivityFormat.distanceRound(crew.goalM, units)?.resolve().orEmpty())
}

/** Your crew: its distance this week, its relay, and its weeks against others. Without one, those to join. */
@Composable
fun CrewScreen(onBack: () -> Unit) {
    val vm = koinViewModel<FriendsViewModel>()
    val s by vm.state.collectAsStateWithLifecycle()
    val plus = koinInject<PlusBook>()
    var leaving by remember { mutableStateOf(false) }
    var crewName by remember { mutableStateOf("") }
    var asking by remember { mutableStateOf(false) }
    var relay by remember { mutableStateOf<RelayAsk?>(null) }
    LifecycleResumeEffect(Unit) {
        vm.refresh()
        onPauseOrDispose { }
    }
    val crew = s.friends?.crew
    FitPage(
        sky = true,
        top = {
            SkyTop(hills = SkyHills.plain(), room = 120.dp) {
                SkyTitle(crew?.name ?: stringResource(Res.string.crew_title))
                if (s.friends != null) SkyLineText(crew?.let { crewWords(it, s.units) } ?: stringResource(Res.string.crew_text))
            }
        },
        bar = { BackButton(onBack) },
        refreshing = s.busy && s.friends != null,
        onRefresh = vm::refresh,
    ) {
        s.error?.let { messagePart(UiText.Plain(it), true, vm::dismissError) }
        val friends = s.friends
        if (friends == null) {
            if (s.busy) loadingPart() else part(key = "again") { FitSecondaryButton(stringResource(Res.string.action_try_again), vm::refresh, Modifier.fillMaxWidth()) }
            return@FitPage
        }
        if (crew == null) {
            if (friends.crews.isNotEmpty()) part(key = "open") {
                RowsCard(
                    friends.crews.map { c -> @Composable { FitRow(c.name, trailing = { FitSecondaryButton(stringResource(Res.string.crew_join), { vm.crew(c.id) }, enabled = !s.busy, container = FitColors.Lifted) }) } },
                    Modifier.padding(bottom = 14.dp),
                )
            }
            part(key = "start") {
                FitPrimaryButton(stringResource(Res.string.crew_start), { vm.naming(true) }, Modifier.fillMaxWidth().testTag(TestTags.CREW_START))
                SmallNote(stringResource(Res.string.crew_note), Modifier.fillMaxWidth().padding(top = 12.dp), align = TextAlign.Center)
            }
            return@FitPage
        }
        friends.battles.filter { it.state == CrewBattleState.INVITED }.let { asked -> battles(asked, s.busy, vm, 14.dp) }
        part(key = "crew") {
            FitCard(Modifier.testTag(TestTags.CREW)) {
                FitBar((crew.doneM / crew.goalM).toFloat(), Modifier.padding(vertical = 6.dp), color = FitColors.Accent)
                crew.members.forEach { m ->
                    Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(m.name, Modifier.weight(1f), color = if (m.you) FitColors.Accent else FitColors.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(ActivityFormat.distanceShort(m.doneM, s.units).resolve(), style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
        }
        friends.relay?.let { r -> part(key = "relay", top = 14.dp) { RelayCard(r, s.units) { relay = RelayAsk.STOP } } }
        battles(friends.battles.filter { it.state != CrewBattleState.INVITED }, s.busy, vm, 0.dp)
        part(key = "more", top = 14.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (friends.relay?.done != false && crew.members.size > 1) FitSecondaryButton(stringResource(Res.string.relay_start), { plus.need { relay = RelayAsk.START } }, Modifier.fillMaxWidth().testTag(TestTags.RELAY_START), enabled = !s.busy)
                if (friends.opponents.isNotEmpty()) FitSecondaryButton(stringResource(Res.string.battle_ask), { asking = true }, Modifier.fillMaxWidth().testTag(TestTags.BATTLE_ASK), enabled = !s.busy)
                SmallNote(stringResource(Res.string.crew_note), Modifier.fillMaxWidth().padding(top = 6.dp), align = TextAlign.Center)
                FitTextButton(stringResource(Res.string.crew_leave), { leaving = true }, Modifier.fillMaxWidth(), enabled = !s.busy)
            }
        }
    }

    if (s.naming) {
        FitSheet(
            stringResource(Res.string.crew_start), onDismiss = { vm.naming(false) }, subtitle = stringResource(Res.string.crew_text),
            buttons = { FitPrimaryButton(stringResource(Res.string.crew_go), { vm.startCrew(crewName) }, Modifier.weight(1f).testTag(TestTags.CREW_START + "-go"), enabled = crewName.isNotBlank(), loading = s.busy) },
        ) {
            FitTextField(crewName, { crewName = it.take(CrewDto.MAX_NAME) }, stringResource(Res.string.crew_name), Modifier.testTag(TestTags.CREW_NAME), error = s.nameError, container = FitColors.Field)
        }
    }
    if (asking) {
        FitSheet(stringResource(Res.string.battle_ask), onDismiss = { asking = false }, subtitle = stringResource(Res.string.battle_text)) { sheet ->
            RowsCard(s.friends?.opponents.orEmpty().map { c -> @Composable { FitRow(c.name, value = pluralStringResource(Res.plurals.crew_runners, c.runners, c.runners), onClick = { vm.askBattle(c.id); sheet.close() }) } })
        }
    }
    when (relay) {
        RelayAsk.START -> RelaySheet(s.units, vm::startRelay) { relay = null }
        RelayAsk.STOP -> ConfirmDialog(
            stringResource(Res.string.relay_stop), stringResource(Res.string.relay_stop_text), stringResource(Res.string.relay_stop_ok),
            onConfirm = vm::stopRelay, onDismiss = { relay = null },
        )
        null -> Unit
    }
    if (leaving) {
        ConfirmDialog(
            stringResource(Res.string.crew_leave), stringResource(Res.string.crew_leave_text), stringResource(Res.string.crew_leave_ok),
            onConfirm = { vm.crew(null) }, onDismiss = { leaving = false },
        )
    }
}

private fun LazyListScope.battles(list: List<CrewBattleDto>, busy: Boolean, vm: FriendsViewModel, below: Dp) = list.forEach { b ->
    part(key = "battle-${b.id}", top = if (below > 0.dp) 0.dp else 14.dp) { Column(Modifier.padding(bottom = below)) { BattleCard(b, busy) { yes -> vm.answerBattle(b.id, yes) } } }
}

/** Your crew against others: what is asked, on, coming, or just over. */
@Composable
private fun BattleCard(b: CrewBattleDto, busy: Boolean, onAnswer: (Boolean) -> Unit) = FitCard(Modifier.fillMaxWidth().testTag(TestTags.BATTLE)) {
    val lead = b.percent - b.otherPercent
    Text(
        when (b.state) {
            CrewBattleState.ASKED -> stringResource(Res.string.battle_asked, b.name)
            CrewBattleState.INVITED -> stringResource(Res.string.battle_invited, b.name)
            CrewBattleState.COMING, CrewBattleState.RUNNING -> stringResource(Res.string.battle_against, b.name)
            CrewBattleState.DONE -> stringResource(if (lead > 0) Res.string.battle_won else if (lead < 0) Res.string.battle_lost else Res.string.battle_draw, b.name)
        },
        style = MaterialTheme.typography.titleLarge, color = if (b.state == CrewBattleState.DONE && lead > 0) FitColors.Accent else FitColors.White,
    )
    when (b.state) {
        CrewBattleState.INVITED -> Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FitSecondaryButton(stringResource(Res.string.battle_no), { onAnswer(false) }, Modifier.weight(1f), enabled = !busy, container = FitColors.Lifted)
            FitPrimaryButton(stringResource(Res.string.battle_yes), { onAnswer(true) }, Modifier.weight(1f).testTag(TestTags.BATTLE + "-yes"), enabled = !busy)
        }
        CrewBattleState.ASKED -> FitSecondaryButton(stringResource(Res.string.battle_take_back), { onAnswer(false) }, Modifier.fillMaxWidth().padding(top = 14.dp), enabled = !busy, container = FitColors.Lifted)
        CrewBattleState.COMING -> b.monday?.let { Text(stringResource(Res.string.battle_from, Dates.dayMonth(it).resolve()), Modifier.padding(top = 4.dp), color = FitColors.Muted) }
        CrewBattleState.RUNNING, CrewBattleState.DONE -> {
            Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Side(stringResource(Res.string.battle_us), stringResource(Res.string.value_percent, "${b.percent}"), FitColors.Accent, Alignment.Start)
                Side(b.name, stringResource(Res.string.value_percent, "${b.otherPercent}"), FitColors.White, Alignment.End)
            }
            val all = b.share + b.otherShare
            FitBar(if (all == 0.0) 0.5f else (b.share / all).toFloat(), Modifier.padding(top = 12.dp), color = FitColors.Accent)
            if (b.state == CrewBattleState.RUNNING) Text(stringResource(Res.string.battle_rule), Modifier.padding(top = 12.dp), style = MaterialTheme.typography.bodyMedium, color = FitColors.Muted)
        }
    }
}
