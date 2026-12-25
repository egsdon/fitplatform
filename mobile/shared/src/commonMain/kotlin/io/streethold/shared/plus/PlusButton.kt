package io.streethold.shared.plus

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.streethold.designsystem.FitColors
import io.streethold.designsystem.FitIcons
import io.streethold.shared.profile.PlusGold
import io.streethold.shared.resources.Res
import io.streethold.shared.resources.plus_card_line
import io.streethold.shared.resources.plus_manage
import io.streethold.shared.resources.plus_short
import io.streethold.shared.resources.plus_title
import io.streethold.shared.ui.TestTags
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject

/** The way to Plus on top of Home: small, in its own light orange. */
@Composable
internal fun PlusPill(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val name = stringResource(Res.string.plus_title)
    // Easy to hit, though it looks smaller.
    Box(modifier.heightIn(min = 48.dp), Alignment.Center) {
        Surface(onClick, Modifier.testTag(TestTags.PLUS_BUTTON).semantics { contentDescription = name }, shape = CircleShape, color = FitColors.Done, contentColor = FitColors.OnAccent) {
            Row(Modifier.heightIn(min = 36.dp).padding(start = 10.dp, end = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Icon(FitIcons.Sparkle, null, Modifier.size(18.dp))
                Text(stringResource(Res.string.plus_short), style = MaterialTheme.typography.titleSmall)
            }
        }
    }
}

/** The same as a card, with what is in it. Whoever has it isn't sold it again: only its edge is gold then. */
@Composable
internal fun PlusCard(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val plus by koinInject<PlusBook>().state.collectAsStateWithLifecycle()
    val yours = plus?.active == true
    Surface(
        onClick, modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = if (yours) FitColors.Top else FitColors.Done,
        contentColor = if (yours) FitColors.White else FitColors.OnAccent, border = if (yours) BorderStroke(1.5.dp, Brush.linearGradient(PlusGold)) else null,
    ) {
        Row(Modifier.padding(horizontal = 18.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Icon(FitIcons.Sparkle, null, Modifier.size(28.dp), tint = if (yours) FitColors.Done else FitColors.OnAccent)
            Column(Modifier.weight(1f)) {
                Text(stringResource(Res.string.plus_title), style = MaterialTheme.typography.titleMedium)
                Text(
                    plus?.takeIf { yours }?.let { if (it.store != null) stringResource(Res.string.plus_manage) else it.words() } ?: stringResource(Res.string.plus_card_line),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            Icon(FitIcons.ChevronRight, null, Modifier.size(20.dp))
        }
    }
}
