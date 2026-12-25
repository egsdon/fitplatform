package io.streethold.shared.friends

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import io.streethold.contracts.api.friends.LiveCheer
import io.streethold.contracts.api.friends.LiveRunDto
import io.streethold.contracts.api.profile.UnitSystem
import io.streethold.designsystem.FitCard
import io.streethold.designsystem.FitColors
import io.streethold.designsystem.FitPrimaryButton
import io.streethold.designsystem.FitRow
import io.streethold.designsystem.FitSheet
import io.streethold.designsystem.RowsCard
import io.streethold.shared.activities.ActivityFormat
import io.streethold.shared.record.LiveTalk
import io.streethold.shared.resolve
import io.streethold.shared.resources.Res
import io.streethold.shared.resources.live_cheer_for
import io.streethold.shared.resources.live_cheer_text
import io.streethold.shared.resources.live_none_left
import io.streethold.shared.resources.live_out
import io.streethold.shared.resources.live_shout
import io.streethold.shared.resources.live_so_far
import io.streethold.shared.ui.TestTags
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay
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

/** A friend who is out running: how far, and a cheer for their phone to shout. */
@Composable
internal fun LiveCard(run: LiveRunDto, units: UnitSystem, busy: Boolean, onShout: (LiveRunDto, LiveCheer) -> Unit, modifier: Modifier = Modifier) {
    var choosing by remember { mutableStateOf(false) }
    FitCard(modifier.fillMaxWidth().testTag(TestTags.LIVE_RUN)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(Res.string.live_out, run.name), style = MaterialTheme.typography.titleMedium)
                Text(
                    if (run.cheersLeft > 0) stringResource(Res.string.live_so_far, ActivityFormat.distanceShort(run.distanceM, units).resolve()) else stringResource(Res.string.live_none_left),
                    style = MaterialTheme.typography.bodyMedium, color = FitColors.Muted,
                )
            }
            if (run.cheersLeft > 0) FitPrimaryButton(stringResource(Res.string.live_shout), { choosing = true }, Modifier.testTag(TestTags.LIVE_CHEER), enabled = !busy)
        }
    }
    if (choosing) CheerSheet(run, onShout) { choosing = false }
}

/** What to shout at them. */
@Composable
internal fun CheerSheet(run: LiveRunDto, onShout: (LiveRunDto, LiveCheer) -> Unit, onDismiss: () -> Unit) =
    FitSheet(stringResource(Res.string.live_cheer_for, run.name), onDismiss, subtitle = stringResource(Res.string.live_cheer_text)) { sheet ->
        RowsCard(LiveCheer.entries.map { c -> @Composable { FitRow(stringResource(LiveTalk.words(c)), onClick = { onShout(run, c); sheet.close() }) } })
    }

private val LOOK_EVERY = 30.seconds
