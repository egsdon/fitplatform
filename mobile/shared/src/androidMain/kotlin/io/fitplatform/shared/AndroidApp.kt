package io.fitplatform.shared

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId

/**
 * [App] for Android. Test tags become resource ids in Android's accessibility layer, so UI Automator,
 * the Play Console's pre-launch report and accessibility checks can name what they look at.
 */
@Composable
fun AndroidApp() {
    Box(Modifier.semantics { testTagsAsResourceId = true }) { App() }
}
