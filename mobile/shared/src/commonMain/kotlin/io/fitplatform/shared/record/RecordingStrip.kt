package io.fitplatform.shared.record

import io.fitplatform.shared.resolve
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitIcons
import io.fitplatform.domain.ProfileRepository
import io.fitplatform.shared.activities.ActivityFormat
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.record_card_paused
import io.fitplatform.shared.resources.record_card_running
import io.fitplatform.shared.resources.treadmill
import io.fitplatform.shared.ui.TestTags
import kotlinx.coroutines.flow.map
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import androidx.compose.runtime.remember

/** At the foot of every other page while something is being recorded: how far, and the way back to it. */
@Composable
internal fun RecordingStrip(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val s by koinInject<RunRecorder>().state.collectAsStateWithLifecycle()
    val units by koinInject<ProfileRepository>().let { repo -> remember(repo) { repo.observe().map { it?.unitSystem ?: UnitSystem.METRIC } } }.collectAsStateWithLifecycle(UnitSystem.METRIC)
    val distance = if (s.indoor) stringResource(Res.string.treadmill) else ActivityFormat.distanceShort(s.distanceM, units).resolve()
    Row(
        Modifier.fillMaxWidth().background(FitColors.Accent).clickable(role = Role.Button, onClick = onClick).testTag(TestTags.RECORDING).then(modifier).heightIn(min = 48.dp).padding(horizontal = 22.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(if (s.phase == RecordPhase.PAUSED) FitIcons.Pause else FitIcons.Record, null, Modifier.size(20.dp), tint = FitColors.OnAccent)
        Text(stringResource(if (s.phase == RecordPhase.PAUSED) Res.string.record_card_paused else Res.string.record_card_running, distance), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = FitColors.OnAccent)
        Icon(FitIcons.ChevronRight, null, Modifier.size(20.dp), tint = FitColors.OnAccent)
    }
}
