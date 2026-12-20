package io.fitplatform.designsystem

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/**
 * Something short that says [more] in a bubble beside it, as long as you hold it and a moment after a tap. A screen
 * reader reads [description], which should say both.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HoldForMore(more: String, description: String, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val state = rememberTooltipState()
    val scope = rememberCoroutineScope()
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.End, spacingBetweenTooltipAndAnchor = 10.dp),
        tooltip = {
            PlainTooltip(containerColor = FitColors.White, contentColor = FitColors.OnAccent) {
                Text(more, Modifier.padding(horizontal = 6.dp, vertical = 4.dp), style = MaterialTheme.typography.titleMedium)
            }
        },
        state = state,
        modifier = modifier,
    ) {
        Box(
            Modifier.heightIn(min = 48.dp).widthIn(min = 48.dp)
                .clickable(remember { MutableInteractionSource() }, indication = null) { scope.launch { state.show() } }
                .semantics(mergeDescendants = true) { contentDescription = description },
            contentAlignment = Alignment.CenterStart,
        ) { content() }
    }
}
