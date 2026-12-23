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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import io.fitplatform.contracts.api.friends.BetDto
import io.fitplatform.contracts.api.friends.BetState
import io.fitplatform.contracts.api.friends.FriendDto
import io.fitplatform.contracts.api.friends.LiveCheer
import io.fitplatform.contracts.api.friends.LiveRunDto
import io.fitplatform.contracts.api.friends.RelayDto
import io.fitplatform.contracts.api.friends.SillyBadge
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.contracts.units.Units
import io.fitplatform.designsystem.FitBar
import io.fitplatform.designsystem.FitCard
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitPrimaryButton
import io.fitplatform.designsystem.FitRow
import io.fitplatform.designsystem.FitSecondaryButton
import io.fitplatform.designsystem.FitSheet
import io.fitplatform.designsystem.FitWheels
import io.fitplatform.designsystem.RowsCard
import io.fitplatform.designsystem.SectionTitle
import io.fitplatform.designsystem.SmallNote
import io.fitplatform.designsystem.WheelColumn
import io.fitplatform.designsystem.part
import io.fitplatform.domain.ServerClock
import io.fitplatform.shared.Dates
import io.fitplatform.shared.UiText
import io.fitplatform.shared.activities.ActivityFormat
import io.fitplatform.shared.record.LiveTalk
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.badge_sloth
import io.fitplatform.shared.resources.badge_snail
import io.fitplatform.shared.resources.badge_sofa
import io.fitplatform.shared.resources.badge_turtle
import io.fitplatform.shared.resources.battle_no
import io.fitplatform.shared.resources.battle_take_back
import io.fitplatform.shared.resources.battle_yes
import io.fitplatform.shared.resources.bet_both_lost
import io.fitplatform.shared.resources.bet_by
import io.fitplatform.shared.resources.bet_day
import io.fitplatform.shared.resources.bet_distance
import io.fitplatform.shared.resources.bet_invited
import io.fitplatform.shared.resources.bet_lost
import io.fitplatform.shared.resources.bet_new
import io.fitplatform.shared.resources.bet_send
import io.fitplatform.shared.resources.bet_text
import io.fitplatform.shared.resources.bet_title
import io.fitplatform.shared.resources.bet_waiting
import io.fitplatform.shared.resources.bet_won
import io.fitplatform.shared.resources.duel_you
import io.fitplatform.shared.resources.friends_cheer
import io.fitplatform.shared.resources.live_cheer_for
import io.fitplatform.shared.resources.live_cheer_text
import io.fitplatform.shared.resources.live_none_left
import io.fitplatform.shared.resources.live_out
import io.fitplatform.shared.resources.relay_baton
import io.fitplatform.shared.resources.relay_done
import io.fitplatform.shared.resources.relay_start
import io.fitplatform.shared.resources.relay_stop
import io.fitplatform.shared.resources.relay_text
import io.fitplatform.shared.resources.relay_title
import io.fitplatform.shared.resources.unit_km_short
import io.fitplatform.shared.resources.unit_miles_short
import io.fitplatform.shared.ui.TestTags
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource

/** While the page is in front, friends out running move on; [always] also looks for one who starts. */
@Composable
internal fun KeepLooking(vm: FriendsViewModel, always: Boolean) {
    val owner = LocalLifecycleOwner.current
    val s by vm.state.collectAsState()
    val on = always || s.friends?.live.orEmpty().isNotEmpty()
    LaunchedEffect(on, owner) {
        if (on) owner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                delay(LOOK_EVERY)
                vm.look()
            }
        }
    }
}

/** A friend who is out running: how far, how long, and a cheer for their phone to shout. */
@Composable
internal fun LiveCard(run: LiveRunDto, units: UnitSystem, busy: Boolean, onShout: (LiveRunDto, LiveCheer) -> Unit, modifier: Modifier = Modifier) {
    var choosing by remember { mutableStateOf(false) }
    FitCard(modifier.fillMaxWidth().testTag(TestTags.LIVE_RUN)) {
        Text(stringResource(Res.string.live_out, run.name), style = MaterialTheme.typography.titleLarge, color = FitColors.Accent)
        Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                Text(ActivityFormat.distanceShort(run.distanceM, units).resolve(), style = MaterialTheme.typography.displayMedium, maxLines = 1)
                Text(ActivityFormat.duration(run.seconds.toDouble()).orEmpty(), style = MaterialTheme.typography.bodyLarge, color = FitColors.Muted)
            }
            if (run.cheersLeft > 0) FitSecondaryButton(stringResource(Res.string.friends_cheer), { choosing = true }, Modifier.testTag(TestTags.LIVE_CHEER), enabled = !busy, container = FitColors.Lifted)
        }
        if (run.cheersLeft == 0) Text(stringResource(Res.string.live_none_left), Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyMedium, color = FitColors.Muted)
    }
    if (choosing) CheerSheet(run, onShout) { choosing = false }
}

/** What to shout at them. */
@Composable
internal fun CheerSheet(run: LiveRunDto, onShout: (LiveRunDto, LiveCheer) -> Unit, onDismiss: () -> Unit) =
    FitSheet(stringResource(Res.string.live_cheer_for, run.name), onDismiss, subtitle = stringResource(Res.string.live_cheer_text)) { sheet ->
        RowsCard(LiveCheer.entries.map { c -> @Composable { FitRow(stringResource(LiveTalk.words(c)), onClick = { onShout(run, c); sheet.close() }) } })
    }

internal enum class RelayAsk { START, STOP }

/** The crew one after the other: who ran, who has the baton, and the time together. */
@Composable
internal fun RelayCard(r: RelayDto, units: UnitSystem, modifier: Modifier = Modifier, onStop: () -> Unit) {
    FitCard(modifier.fillMaxWidth().testTag(TestTags.RELAY)) {
        val leg = ActivityFormat.distanceRound(r.legM.toDouble(), units)?.resolve().orEmpty()
        Text(
            if (r.done) stringResource(Res.string.relay_done, ActivityFormat.duration(r.seconds.toDouble()).orEmpty()) else stringResource(Res.string.relay_title, leg),
            style = MaterialTheme.typography.titleLarge, color = if (r.done) FitColors.Accent else FitColors.White,
        )
        FitBar(if (r.legs.isEmpty()) 0f else r.legs.count { it.seconds != null }.toFloat() / r.legs.size, Modifier.padding(top = 12.dp, bottom = 6.dp), color = FitColors.Accent)
        r.legs.forEachIndexed { i, l ->
            Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(l.name, Modifier.weight(1f), color = if (l.you) FitColors.Accent else FitColors.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val time = l.seconds?.let { ActivityFormat.duration(it.toDouble()) }
                if (time != null) Text(time, style = MaterialTheme.typography.titleMedium)
                else if (i == r.at) Text(stringResource(Res.string.relay_baton), color = FitColors.Muted)
            }
        }
        if (!r.done) FitSecondaryButton(stringResource(Res.string.relay_stop), onStop, Modifier.fillMaxWidth().padding(top = 14.dp), container = FitColors.Lifted)
    }
}

@Composable
internal fun RelaySheet(units: UnitSystem, onStart: (Int) -> Unit, onDismiss: () -> Unit) = FitSheet(stringResource(Res.string.relay_start), onDismiss, subtitle = stringResource(Res.string.relay_text)) { sheet ->
    RowsCard(RelayDto.LEGS.map { m -> @Composable { FitRow(ActivityFormat.distanceRound(m.toDouble(), units)?.resolve().orEmpty(), onClick = { onStart(m); sheet.close() }) } })
}

internal fun LazyListScope.betParts(s: FriendsState, vm: FriendsViewModel) {
    val bets = s.friends?.bets.orEmpty()
    if (bets.isEmpty()) return
    part(key = "bets", top = 26.dp) {
        SectionTitle(stringResource(Res.string.bet_title))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { bets.forEach { b -> BetCard(b, s.units, s.busy) { yes -> vm.answerBet(b, yes) } } }
    }
}

@Composable
private fun BetCard(b: BetDto, units: UnitSystem, busy: Boolean, onAnswer: (Boolean) -> Unit) = FitCard(Modifier.fillMaxWidth().testTag(TestTags.BET)) {
    val far = ActivityFormat.distanceRound(b.meters.toDouble(), units)?.resolve().orEmpty()
    val what = stringResource(Res.string.bet_by, far, Dates.date(b.until, b.until.year).resolve())
    Text(
        when (b.state) {
            BetState.ASKED -> stringResource(Res.string.bet_waiting, b.name)
            BetState.INVITED -> stringResource(Res.string.bet_invited, b.name)
            BetState.RUNNING -> what
            BetState.WON -> stringResource(Res.string.bet_won, b.name, far)
            BetState.LOST -> stringResource(Res.string.bet_lost, b.name, far)
            BetState.BOTH_LOST -> stringResource(Res.string.bet_both_lost, b.name, far)
        },
        style = MaterialTheme.typography.titleLarge, color = if (b.state == BetState.WON) FitColors.Accent else FitColors.White,
    )
    when (b.state) {
        BetState.ASKED -> {
            Text(what, Modifier.padding(top = 4.dp), color = FitColors.Muted)
            FitSecondaryButton(stringResource(Res.string.battle_take_back), { onAnswer(false) }, Modifier.fillMaxWidth().padding(top = 14.dp), enabled = !busy, container = FitColors.Lifted)
        }
        BetState.INVITED -> {
            Text(what, Modifier.padding(top = 4.dp), color = FitColors.Muted)
            Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FitSecondaryButton(stringResource(Res.string.battle_no), { onAnswer(false) }, Modifier.weight(1f), enabled = !busy, container = FitColors.Lifted)
                FitPrimaryButton(stringResource(Res.string.battle_yes), { onAnswer(true) }, Modifier.weight(1f).testTag(TestTags.BET + "-yes"), enabled = !busy)
            }
        }
        BetState.RUNNING -> {
            Runner(stringResource(Res.string.duel_you), b.yourM, b.meters, units, FitColors.Accent)
            Runner(b.name, b.theirM, b.meters, units, FitColors.White)
        }
        else -> Unit
    }
}

@Composable
private fun Runner(name: String, ran: Double, goal: Int, units: UnitSystem, color: Color) {
    Row(Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(name, Modifier.weight(1f), color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(ActivityFormat.distanceShort(ran, units).resolve(), style = MaterialTheme.typography.titleMedium)
    }
    FitBar((ran / goal).toFloat().coerceAtMost(1f), color = color)
}

/** How far and by when, on wheels. */
@Composable
internal fun BetSheet(friend: FriendDto, units: UnitSystem, onBet: (Int, LocalDate) -> Unit, onDismiss: () -> Unit) {
    val today = remember { ServerClock.now().toLocalDateTime(TimeZone.currentSystemDefault()).date }
    val unit = if (units == UnitSystem.IMPERIAL) Units.METERS_PER_MILE else Units.METERS_PER_KM
    val lengths = remember(units) { (1..BetDto.MAX_KM).filter { it * unit >= BetDto.MIN_KM * 1000 && it * unit <= BetDto.MAX_KM * 1000 } }
    val days = remember { (1..BetDto.MAX_DAYS).map { today.plus(DatePeriod(days = it)) } }
    var length by remember { mutableIntStateOf(lengths.indexOf((10_000 / unit).roundToInt()).coerceAtLeast(0)) }
    var day by remember { mutableIntStateOf(6) }
    FitSheet(
        stringResource(Res.string.bet_new, friend.name), onDismiss, subtitle = stringResource(Res.string.bet_text),
        buttons = { sheet ->
            FitPrimaryButton(stringResource(Res.string.bet_send), { onBet((lengths[length] * unit).roundToInt(), days[day]); sheet.close() }, Modifier.weight(1f).testTag(TestTags.BET_ASK + "-go"))
        },
    ) {
        FitWheels(
            listOf(
                WheelColumn(stringResource(Res.string.bet_distance), lengths.map { "$it" }, length, stringResource(if (units == UnitSystem.IMPERIAL) Res.string.unit_miles_short else Res.string.unit_km_short), width = 64.dp) { length = it },
                WheelColumn(stringResource(Res.string.bet_day), days.map { Dates.date(it, it.year).resolve() }, day, width = 170.dp) { day = it },
            ),
        )
    }
}

/** What a lost bet leaves you with for a week. */
internal fun SillyBadge.face() = when (this) {
    SillyBadge.SNAIL -> "\uD83D\uDC0C"
    SillyBadge.SLOTH -> "\uD83E\uDDA5"
    SillyBadge.SOFA -> "\uD83D\uDECB\uFE0F"
    SillyBadge.TURTLE -> "\uD83D\uDC22"
}

internal fun SillyBadge.words() = when (this) {
    SillyBadge.SNAIL -> Res.string.badge_snail
    SillyBadge.SLOTH -> Res.string.badge_sloth
    SillyBadge.SOFA -> Res.string.badge_sofa
    SillyBadge.TURTLE -> Res.string.badge_turtle
}

private val LOOK_EVERY = 30.seconds
