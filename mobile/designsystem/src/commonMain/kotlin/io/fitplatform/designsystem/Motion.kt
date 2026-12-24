package io.fitplatform.designsystem

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import kotlin.time.TimeSource
import kotlinx.coroutines.currentCoroutineContext

/** How things move here: quickly, on one curve, without bouncing. */
object FitMotion {
    /** Off quickly, landing gently. */
    val Ease: Easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)

    /** A part of a page rising into place. */
    const val RISE_MS = 420

    /** Between one part and the next as a page comes up. */
    const val STEP_MS = 45

    /** Bars growing, lines and routes being drawn. */
    const val DRAW_MS = 700

    /** What is in a part starts moving this long after the part does. */
    const val INSIDE_MS = 140

    /** At most this many parts wait for the ones before them: those further down come in with the last. */
    internal const val MOST_STEPS = 7

    /** Parts that come up this close together come one after another; after a longer pause the next starts at once. */
    internal const val BURST_MS = 160L
}

/** Someone has turned animations off on the phone. */
internal suspend fun lessMovement(): Boolean = currentCoroutineContext()[MotionDurationScale]?.scaleFactor == 0f

/**
 * Whether a page is still coming up, so what shows on it now should move into place, and in what order. Once the page
 * has been scrolled, or has been there a moment, what comes up just is there: rows scrolled to don't fly in.
 */
@Stable
class PageEntrance internal constructor(
    private val fresh: () -> Boolean,
    private val now: () -> Long = monotonicMillis(),
) {
    private var lastAt = Long.MIN_VALUE
    private var inBurst = 0

    /** Whether what comes up now should move in. */
    val moving: Boolean get() = fresh()

    /** How long the part coming up now waits for those before it; null when it should simply be there. */
    fun nextDelay(): Int? {
        if (!fresh()) return null
        val at = now()
        if (lastAt == Long.MIN_VALUE || at - lastAt > FitMotion.BURST_MS) inBurst = 0
        lastAt = at
        return minOf(inBurst++, FitMotion.MOST_STEPS) * FitMotion.STEP_MS
    }
}

private fun monotonicMillis(): () -> Long {
    val start = TimeSource.Monotonic.markNow()
    return { start.elapsedNow().inWholeMilliseconds }
}

/** The page being built, if any; outside a page, such as in a picture made to share, nothing moves. */
val LocalPageEntrance = staticCompositionLocalOf<PageEntrance?> { null }

/** When the part around something started moving in; null when it is just there, so neither should what is in it. */
val LocalAppearDelay = staticCompositionLocalOf<Int?> { null }

/**
 * How far something in a part has come in, 0 to 1, read as it is drawn so nothing is laid out again. It starts
 * [after] its part does and takes [durationMillis]; it is 1 from the start where the part doesn't move.
 */
@Composable
fun rememberAppearing(
    durationMillis: Int = FitMotion.DRAW_MS,
    after: Int = FitMotion.INSIDE_MS,
    easing: Easing = LinearEasing,
): () -> Float {
    val delay = LocalAppearDelay.current
    val shown = remember { Animatable(if (delay == null) 1f else 0f) }
    if (delay != null) {
        LaunchedEffect(Unit) { shown.animateTo(1f, tween(durationMillis, delay + after, easing)) }
    }
    return remember(shown) { { shown.value } }
}

/** A part rising into place after [delay]; see [PageEntrance]. */
@Composable
internal fun Modifier.risingIn(delay: Int?): Modifier {
    if (delay == null) return this
    val shown = remember { Animatable(0f) }
    LaunchedEffect(Unit) { shown.animateTo(1f, tween(FitMotion.RISE_MS, delay, FitMotion.Ease)) }
    val rise = with(LocalDensity.current) { 22.dp.toPx() }
    return graphicsLayer {
        val p = shown.value
        alpha = p
        translationY = (1f - p) * rise
    }
}

/** The [order]th of a row of small things, such as the days of a week, growing into place one after another. */
@Composable
fun Modifier.poppingIn(order: Int): Modifier {
    val delay = LocalAppearDelay.current ?: return this
    val shown = remember { Animatable(0f) }
    LaunchedEffect(Unit) { shown.animateTo(1f, tween(360, delay + FitMotion.INSIDE_MS + order * 40, FitMotion.Ease)) }
    return graphicsLayer {
        val p = shown.value
        alpha = p
        val scale = 0.6f + 0.4f * p
        scaleX = scale
        scaleY = scale
    }
}

/** What is pressed sinks a touch under the finger. */
@Composable
fun Modifier.sinksWhenPressed(source: InteractionSource): Modifier {
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.975f else 1f, tween(if (pressed) 90 else 220, easing = FitMotion.Ease), label = "press")
    return graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/**
 * A large number whose figures roll up into place as its page comes up, one after another, and roll again where they
 * change: "21.1 km", "4:10", "62 %". Read by screen readers, and found by tests, as the whole of [text].
 */
@Composable
fun RollingText(text: String, modifier: Modifier = Modifier, style: TextStyle = LocalTextStyle.current, color: Color = Color.Unspecified) {
    val delay = LocalAppearDelay.current
    Row(modifier.clearAndSetSemantics { this.text = AnnotatedString(text) }) {
        // Counted from the end, so the ones stay the ones when "9.8" becomes "10.2".
        text.forEachIndexed { i, c ->
            key(text.length - i) { RollingFigure(c, style, color, delay?.let { it + FitMotion.INSIDE_MS + i * 35 }) }
        }
    }
}

@Composable
private fun RollingFigure(c: Char, style: TextStyle, color: Color, enterAfter: Int?) {
    val shown = remember { Animatable(if (enterAfter == null) 1f else 0f) }
    if (enterAfter != null) LaunchedEffect(Unit) { shown.animateTo(1f, tween(FitMotion.RISE_MS, enterAfter, FitMotion.Ease)) }
    AnimatedContent(
        c,
        Modifier.clipToBounds().graphicsLayer {
            val p = shown.value
            alpha = p
            translationY = (1f - p) * size.height * 0.8f
        },
        transitionSpec = {
            (slideInVertically(tween(320, easing = FitMotion.Ease)) { it } + fadeIn(tween(200)))
                .togetherWith(slideOutVertically(tween(320, easing = FitMotion.Ease)) { -it } + fadeOut(tween(160)))
                .using(SizeTransform(clip = true))
        },
        label = "figure",
    ) { figure ->
        Text(figure.toString(), style = style, color = color, maxLines = 1, softWrap = false)
    }
}
