package io.fitplatform.shared.friends

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import io.fitplatform.contracts.api.friends.LiveCheer
import io.fitplatform.contracts.api.friends.LiveRunDto
import io.fitplatform.contracts.api.friends.RelayDto
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.designsystem.FitBar
import io.fitplatform.designsystem.FitCard
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitRow
import io.fitplatform.designsystem.FitSecondaryButton
import io.fitplatform.designsystem.FitSheet
import io.fitplatform.designsystem.RowsCard
import io.fitplatform.shared.activities.ActivityFormat
import io.fitplatform.shared.record.LiveTalk
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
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
import io.fitplatform.shared.ui.TestTags
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay
import kotlinx.datetime.plus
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

private val LOOK_EVERY = 30.seconds
