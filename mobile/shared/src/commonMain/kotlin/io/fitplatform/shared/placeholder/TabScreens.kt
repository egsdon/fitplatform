package io.fitplatform.shared.placeholder

import androidx.compose.runtime.Composable
import io.fitplatform.designsystem.EmptyState
import io.fitplatform.designsystem.FitIcons
import io.fitplatform.shared.ui.TabPage

// These tabs have no data source yet. Their empty states say what will appear and when,
// rather than showing invented numbers.

@Composable
fun ProgressScreen() = TabPage(title = "Progress") {
    EmptyState(
        icon = FitIcons.Progress,
        title = "No progress data yet",
        message = "Weekly volume, pace and heart-rate trends, personal records and race predictions " +
            "appear here once you have activities.",
    )
}
