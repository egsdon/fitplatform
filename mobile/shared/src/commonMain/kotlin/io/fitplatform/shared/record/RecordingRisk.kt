package io.fitplatform.shared.record

import androidx.compose.runtime.Composable
import org.jetbrains.compose.resources.StringResource

/** Something on this phone that can cut a recording short, and the way to its setting. */
class RecordingRisk(val text: StringResource, val button: StringResource, val open: () -> Unit)

/** Looked at each time the page comes to the front; null when all is well. */
@Composable
expect fun rememberRecordingRisk(): RecordingRisk?
