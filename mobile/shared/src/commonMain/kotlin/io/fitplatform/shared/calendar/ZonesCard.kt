package io.fitplatform.shared.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.fitplatform.contracts.api.coach.HeartRateZoneDto
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.RowsCard
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.editor_zone_n
import io.fitplatform.shared.resources.zone_1
import io.fitplatform.shared.resources.zone_2
import io.fitplatform.shared.resources.zone_3
import io.fitplatform.shared.resources.zone_4
import io.fitplatform.shared.resources.zone_5
import org.jetbrains.compose.resources.stringResource

internal val zoneNames = listOf(Res.string.zone_1, Res.string.zone_2, Res.string.zone_3, Res.string.zone_4, Res.string.zone_5)

/** The heart rate zones, hardest at the top as on the watch: a bar longer and stronger the harder it is, and the beats. */
@Composable
internal fun ZonesCard(zones: List<HeartRateZoneDto>, modifier: Modifier = Modifier) {
    RowsCard(zones.sortedByDescending { it.zone }.map { z -> { ZoneRow(z) } }, modifier)
}

@Composable
private fun ZoneRow(z: HeartRateZoneDto) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 12.dp).semantics(mergeDescendants = true) { },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.width(52.dp)) {
            Box(Modifier.width((8 + 8 * z.zone).dp).height(8.dp).clip(CircleShape).background(FitColors.Accent.copy(alpha = 0.2f + 0.16f * z.zone)))
        }
        Text(stringResource(Res.string.editor_zone_n, z.zone), Modifier.widthIn(min = 54.dp), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(zoneNames[z.zone - 1]), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = FitColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(WorkoutWords.beatRange(z).resolve(), style = MaterialTheme.typography.titleMedium)
    }
}
