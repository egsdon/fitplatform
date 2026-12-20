package io.fitplatform.designsystem

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics

/**
 * Material's pull to refresh, with its indicator left out of accessibility. iOS exposes the indicator's 16dp progress
 * arc as an unlabeled element (Apple's accessibility audit: "hit area is too small"): hidden above the content,
 * where Material keeps it in the tree, and while a screen refreshes on its own, as a run's page does on opening.
 * It does nothing when tapped, and screen reader users refresh with their own gesture, so nothing is lost.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FitPullToRefreshBox(
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val state = rememberPullToRefreshState()
    PullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = onRefresh,
        modifier = modifier,
        state = state,
        indicator = {
            PullToRefreshDefaults.Indicator(
                state = state,
                isRefreshing = isRefreshing,
                modifier = Modifier.align(Alignment.TopCenter).windowInsetsPadding(WindowInsets.statusBars).clearAndSetSemantics { },
                containerColor = FitColors.Lifted,
                color = FitColors.White,
            )
        },
        content = content,
    )
}
