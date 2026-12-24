package io.fitplatform.shared.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.unit.dp
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitMotion
import io.fitplatform.designsystem.lessMovement
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.app_name
import kotlin.math.pow
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/** Once for each start of the app: not again on coming back to it, or when the phone is turned. */
private var played = false

/**
 * The app's sign as it opens. It is blank at first, just as the phone itself shows it while the app loads
 * (Android's theme, the iPhone's launch screen); then the road runs up it, and you run down that road into the app, which
 * is already there underneath. A tap goes straight in. [ready]: there is a page to go to.
 */
@Composable
fun Opening(ready: Boolean) {
    var showing by remember { mutableStateOf(!played) }
    if (!showing) return
    val run = remember { Animatable(0f) }
    val into = remember { Animatable(0f) }
    var tapped by remember { mutableStateOf(false) }
    val page by rememberUpdatedState(ready)
    LaunchedEffect(Unit) {
        played = true
        if (!lessMovement()) {
            // The first page is put together in these frames: nothing moves yet that could stutter.
            repeat(FRAMES_FIRST) { withFrameNanos { } }
            coroutineScope {
                val road = launch {
                    run.animateTo(1f, tween(RUN_MS, easing = LinearEasing))
                    delay(REST_MS)
                }
                val tap = launch {
                    snapshotFlow { tapped }.first { it }
                    road.cancel()
                }
                road.join()
                tap.cancel()
            }
            snapshotFlow { page }.first { it }
            into.animateTo(1f, tween(INTO_MS, easing = LinearEasing))
        }
        showing = false
    }
    // Nothing underneath is touched by accident.
    Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { tapped = true } }.clearAndSetSemantics { testTag = TestTags.OPENING }) {
        Spacer(
            Modifier.fillMaxSize().drawWithCache {
                fun path(data: String) = PathParser().parsePathString(data).toPath()
                val sign = path(SIGN)
                val road = path(ROAD)
                val dashes = DASHES.map(::path)
                val part = SIZE.toPx() / PARTS
                onDrawBehind {
                    val now = OpeningFrame(run.value, into.value)
                    if (now.shade == 0f) return@onDrawBehind
                    drawRect(FitColors.Ground, alpha = now.shade)
                    withTransform({
                        translate(size.width / 2 - PARTS / 2 * part, size.height / 2 - PARTS / 2 * part)
                        scale(part, part, Offset.Zero)
                        scale(now.size, now.size, INTO)
                    }) {
                        drawPath(sign, FitColors.Accent, alpha = now.shade)
                        clipRect(0f, ROAD_END - (ROAD_END - ROAD_START) * now.road, PARTS, PARTS) { drawPath(road, FitColors.Ground, alpha = now.shade) }
                        dashes.forEachIndexed { n, dash -> now.dash(n).let { if (it > 0f) drawPath(dash, FitColors.White, alpha = it * now.shade) } }
                    }
                }
            },
        )
        Text(
            stringResource(Res.string.app_name),
            Modifier.align(Alignment.Center).offset(y = 116.dp).graphicsLayer { alpha = OpeningFrame(run.value, into.value).name },
            style = MaterialTheme.typography.headlineMedium,
        )
    }
}

/** What shows of the opening: [run] is how much of the road has come, [into] how far down it you are. */
internal class OpeningFrame(val run: Float, val into: Float) {
    private fun part(from: Float, to: Float, of: Float = run) = ((of - from) / (to - from)).coerceIn(0f, 1f)

    val road = FitMotion.Ease.transform(part(0f, 0.7f))

    /** From the near one, 0, to the far one, 2. They stay behind as you go in. */
    fun dash(n: Int) = part(0.4f + n * 0.15f, 0.7f + n * 0.15f) * (1 - part(0.2f, 0.6f, into))
    val name = part(0.4f, 0.8f) * (1 - part(0f, 0.25f, into))
    val size = MOST.pow(into)
    val shade = 1 - part(0.7f, 1f, into)
}

private const val FRAMES_FIRST = 3
private const val RUN_MS = 620
private const val REST_MS = 120L
private const val INTO_MS = 340

/** How many times its size the sign has at the end: the road fills the screen. */
private const val MOST = 36f

/** The sign's drawing is this many parts wide and high, and [SIZE] on the screen, as Android draws an app's opening. */
private const val PARTS = 108f
private val SIZE = 288.dp

/** On the road between two of its dashes. */
private val INTO = Offset(58.5f, 57f)
private const val ROAD_START = 33f
private const val ROAD_END = 79.1f

// The app's icon, part by part: mobile/androidApp/src/main/res/drawable/ic_launcher_foreground.xml.
private const val SIGN =
    "M50.11,26.39 L51.25,25.52 L52.58,24.97 L54.00,24.78 L55.42,24.97 L56.75,25.52 L57.89,26.39 L81.61,50.11 L82.48,51.25 L83.03,52.58 L83.22,54.00 L83.03,55.42 L82.48,56.75 " +
    "L81.61,57.89 L57.89,81.61 L56.75,82.48 L55.42,83.03 L54.00,83.22 L52.58,83.03 L51.25,82.48 L50.11,81.61 L26.39,57.89 L25.52,56.75 L24.97,55.42 L24.78,54.00 L24.97,52.58 " +
    "L25.52,51.25 L26.39,50.11 Z"
private const val ROAD =
    "M48.49,33.00 L48.33,36.44 L48.47,39.88 L48.89,43.31 L49.52,46.75 L50.28,50.19 L51.07,53.62 L51.74,57.06 L52.17,60.50 L52.23,63.94 L51.79,67.38 L50.78,70.81 L49.14,74.25 " +
    "L48.51,75.19 L51.24,77.91 L52.23,78.63 L53.39,79.01 L54.61,79.01 L55.77,78.63 L56.76,77.91 L69.98,64.69 L69.62,63.94 L67.57,60.50 L65.26,57.06 L62.81,53.62 L60.36,50.19 " +
    "L58.04,46.75 L55.97,43.31 L54.21,39.88 L52.85,36.44 L51.89,33.00 Z"

/** From the near one to the far one. */
private val DASHES = listOf(
    "M57.38,57.00 L58.51,60.00 L59.40,63.00 L59.98,66.00 L62.72,66.00 L61.95,63.00 L60.87,60.00 L59.57,57.00 Z",
    "M52.52,45.50 L53.31,47.50 L54.14,49.50 L55.02,51.50 L56.86,51.50 L55.86,49.50 L54.90,47.50 L54.00,45.50 Z",
    "M50.22,37.00 L50.45,38.33 L50.73,39.67 L51.07,41.00 L52.26,41.00 L51.84,39.67 L51.48,38.33 L51.16,37.00 Z",
)
