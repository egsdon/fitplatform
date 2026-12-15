package io.fitplatform.designsystem

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics

/**
 * Material's pull to refresh, with its indicator left out of accessibility while it's hidden above the content.
 * Material keeps the indicator in the tree there, and iOS exposes its 16dp progress arc as an unlabeled element at the
 * top of the screen (Apple's accessibility audit: "hit area is too small"). Pulled or refreshing, it's there as usual.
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
            val shown = isRefreshing || state.distanceFraction > 0f
            PullToRefreshDefaults.Indicator(
                state = state,
                isRefreshing = isRefreshing,
                modifier = Modifier.align(Alignment.TopCenter).then(if (shown) Modifier else Modifier.clearAndSetSemantics { }),
            )
        },
        content = content,
    )
}
