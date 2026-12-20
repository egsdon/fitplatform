package io.fitplatform.shared.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.fitplatform.contracts.api.activity.displayName
import io.fitplatform.domain.ActivitySummary
import io.fitplatform.domain.garminSourced
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.garmin_derived
import org.jetbrains.compose.resources.stringResource

/**
 * Numbers that come in part from Garmin devices say so, near the top of what they are about: Garmin's API brand
 * guidelines (docs/04-garmin-integration.md, 4.7). Where the activities are known, [GarminWatches] names the devices.
 */
@Composable
fun GarminDerivedNote(modifier: Modifier = Modifier) = Credit(stringResource(Res.string.garmin_derived), modifier)

/** The Garmin devices [activities] were recorded on, under the title of what they add up to: "Garmin Forerunner 265S". */
@Composable
internal fun GarminWatches(activities: List<ActivitySummary>, modifier: Modifier = Modifier) {
    val names = garminWatches(activities)
    if (names.isNotEmpty()) Credit(names.joinToString(), modifier)
}

internal fun garminWatches(activities: List<ActivitySummary>): List<String> =
    activities.filter { it.garminSourced }.map { it.device?.displayName() ?: "Garmin" }.distinct()

@Composable
private fun Credit(text: String, modifier: Modifier) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = modifier)
}
