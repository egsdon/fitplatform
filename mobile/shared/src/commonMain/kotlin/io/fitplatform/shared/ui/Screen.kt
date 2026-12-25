package io.fitplatform.shared.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitIcons
import io.fitplatform.designsystem.MessageBanner
import io.fitplatform.designsystem.RoundButton
import io.fitplatform.designsystem.part
import io.fitplatform.shared.UiText
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.action_back
import io.fitplatform.shared.resources.action_dismiss
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource

/** How tall a page's map is: a good part of the screen, with the page's main words still in view below it. */
@Composable
fun heroHeight(share: Float = 0.46f): Dp {
    val height = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }
    return (height * share).coerceIn(250.dp, 460.dp)
}

/** A page's name in its bar, large, for pages without a map on top. */
@Composable
fun RowScope.PageTitle(text: String) {
    Text(
        text,
        Modifier.weight(1f).padding(start = 6.dp).testTag(TestTags.SCREEN_TITLE).semantics { heading() },
        style = MaterialTheme.typography.headlineMedium,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
fun BackButton(onBack: () -> Unit) = RoundButton(FitIcons.Back, stringResource(Res.string.action_back), onBack, Modifier.testTag(TestTags.BACK))

/** The page's message, until it is dismissed. */
fun LazyListScope.messagePart(text: UiText?, isError: Boolean, onDismiss: () -> Unit, key: String = "message") {
    if (text == null) return
    part(key = key) {
        MessageBanner(
            text.resolve(), Modifier.padding(bottom = 16.dp), isError, TestTags.MESSAGE,
            dismissLabel = stringResource(Res.string.action_dismiss), onDismiss = onDismiss,
        )
    }
}

/** Only once it takes a while: what the phone has saved is there before that, and a spinner would just flash. */
fun LazyListScope.loadingPart() = part(key = "loading") {
    var late by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(SPINNER_AFTER_MS)
        late = true
    }
    Box(Modifier.fillMaxWidth().padding(56.dp).heightIn(min = 40.dp), contentAlignment = Alignment.Center) { if (late) CircularProgressIndicator(color = FitColors.White) }
}

private const val SPINNER_AFTER_MS = 400L
