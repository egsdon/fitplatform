package io.fitplatform.shared.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.garmin_derived
import org.jetbrains.compose.resources.stringResource

/**
 * What is derived in part from Garmin device-sourced data says so, near the top of what it is about: Garmin's API
 * brand guidelines, in Garmin's own words (docs/04-garmin-integration.md, 4.7).
 */
@Composable
fun GarminDerivedNote(modifier: Modifier = Modifier) {
    Text(
        stringResource(Res.string.garmin_derived),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier,
    )
}
