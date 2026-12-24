package io.fitplatform.shared.film

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import io.fitplatform.designsystem.FitBar
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitIcons
import io.fitplatform.designsystem.FitPrimaryButton
import io.fitplatform.designsystem.LocalAppearDelay
import io.fitplatform.designsystem.LocalPageEntrance
import io.fitplatform.designsystem.RoundButton
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.eyes_see
import io.fitplatform.shared.resources.film_failed
import io.fitplatform.shared.resources.film_making
import io.fitplatform.shared.resources.map_close
import io.fitplatform.shared.resources.share_button
import io.fitplatform.shared.ui.TestTags
import io.fitplatform.shared.ui.fullScreenDialog
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.jetbrains.compose.resources.stringResource

private const val MAP_PATIENCE_MS = 15_000L

/** Makes the video of [board] and opens the share sheet; false when it couldn't. */
internal suspend fun FilmSharer.share(board: FilmBoard, name: String, onProgress: (Float) -> Unit): Boolean {
    // Its map comes from the network: a little patience, then without.
    withTimeoutOrNull(MAP_PATIENCE_MS) { snapshotFlow { board.map }.first { it != null } }
    return share(name, onProgress) { at -> with(board) { draw(at) } }
}

/** How far the video is, while it is being made. */
@Composable
internal fun FilmMaking(made: Float) {
    Text(stringResource(Res.string.film_making, "${(made * 100).toInt()}%"), Modifier.padding(bottom = 10.dp), style = MaterialTheme.typography.bodyMedium, color = FitColors.Muted)
    FitBar(made, Modifier.padding(bottom = 16.dp), color = FitColors.Accent)
}

/** A film over the whole screen, with one button that shares it as a video called [name]. */
@Composable
internal fun FilmDialog(board: FilmBoard, name: String, /** The same through the runner's eyes. */ onEyes: (() -> Unit)? = null, onClose: () -> Unit) {
    val sharer = rememberFilmSharer()
    val scope = rememberCoroutineScope()
    var made by remember { mutableFloatStateOf(0f) }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    Dialog(onDismissRequest = onClose, properties = fullScreenDialog()) {
        CompositionLocalProvider(LocalPageEntrance provides null, LocalAppearDelay provides null) {
            Column(
                Modifier.fillMaxSize().background(FitColors.Ground).windowInsetsPadding(WindowInsets.safeDrawing).padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    RoundButton(FitIcons.Close, stringResource(Res.string.map_close), onClose)
                    if (onEyes != null) RoundButton(FitIcons.Eye, stringResource(Res.string.eyes_see), onEyes, Modifier.testTag(TestTags.RUN_EYES))
                }
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(vertical = 16.dp), contentAlignment = Alignment.Center) {
                    val width = minOf(maxWidth, maxHeight * 9f / 16f, 440.dp)
                    FilmPlayer(board, still = busy, Modifier.size(width, width * 16f / 9f).clip(MaterialTheme.shapes.large).testTag(TestTags.FILM))
                }
                if (busy) FilmMaking(made)
                if (failed) Text(stringResource(Res.string.film_failed), Modifier.padding(bottom = 12.dp), style = MaterialTheme.typography.bodyMedium, color = FitColors.Muted)
                FitPrimaryButton(
                    stringResource(Res.string.share_button),
                    onClick = {
                        failed = false
                        made = 0f
                        busy = true
                        scope.launch {
                            failed = !sharer.share(board, name) { made = it }
                            busy = false
                        }
                    },
                    modifier = Modifier.fillMaxWidth().testTag(TestTags.SHARE_PICTURE),
                    loading = busy,
                )
            }
        }
    }
}
