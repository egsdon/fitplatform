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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Material's pull to refresh, with its spinner only for someone who pulled ([Pull]) and its indicator left out of
 * accessibility. iOS exposes the indicator's 16dp progress arc as an unlabeled element (Apple's accessibility audit:
 * "hit area is too small"), also hidden above the content, where Material keeps it in the tree.
 * It does nothing when tapped, and screen reader users refresh with their own gesture, so nothing is lost.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FitPullToRefreshBox(
    /** Whether the page is fetching, asked by a pull or by itself. */
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val state = rememberPullToRefreshState()
    val pull = remember { Pull() }
    val busy by rememberUpdatedState(isRefreshing)
    if (pull.waiting) LaunchedEffect(pull) { pull.putAway(snapshotFlow { busy }) }
    PullToRefreshBox(
        isRefreshing = pull.waiting,
        onRefresh = { pull.pulled(); onRefresh() },
        modifier = modifier,
        state = state,
        indicator = {
            PullToRefreshDefaults.Indicator(
                state = state,
                isRefreshing = pull.waiting,
                modifier = Modifier.align(Alignment.TopCenter).windowInsetsPadding(WindowInsets.statusBars).clearAndSetSemantics { },
                containerColor = FitColors.Lifted,
                color = FitColors.White,
            )
        },
        content = content,
    )
}

/** The spinner answers a pull: a page that looks for news by itself, as on opening, doesn't show it. */
internal class Pull {
    var waiting by mutableStateOf(false)
        private set

    fun pulled() {
        waiting = true
    }

    /** Puts the spinner away once the page is done with what was pulled for. */
    suspend fun putAway(busy: Flow<Boolean>) {
        // A page that had nothing to fetch never gets busy.
        withTimeoutOrNull(STARTS_WITHIN_MS) { busy.first { it } }
        busy.first { !it }
        waiting = false
    }

    private companion object {
        const val STARTS_WITHIN_MS = 500L
    }
}
