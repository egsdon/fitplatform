package io.fitplatform.designsystem

import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.FloatState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlin.math.abs

/** A stone by the road with a [number] on it, [away] of a whole kilometre or mile from here. */
data class RoadStone(val number: String, val away: Float)

/** Someone on the road, [away] metres ahead, below zero behind. */
data class RoadLight(val away: Float, val color: Color)

/**
 * The road before a runner, from the horizon at its top to their feet at its foot. It moves at [speed], in metres a
 * second, and stands with less movement on. It is decoration: what it shows is written on the page too.
 */
@Composable
fun Road(speed: Float, modifier: Modifier = Modifier, bend: Float = 0f, stone: RoadStone? = null, light: RoadLight? = null) {
    val gone = metresGone(speed)
    val measurer = rememberTextMeasurer(4)
    val style = signType().number
    val number = remember(stone?.number, style) { stone?.let { measurer.measure(it.number, style, maxLines = 1) } }
    Spacer(
        modifier.clipToBounds().drawWithCache {
            val w = size.width
            val h = size.height
            fun middle(p: Float) = w / 2 + bend * w * 0.55f * (1 - p) * (1 - p)
            fun half(p: Float) = w * 0.56f * p
            fun strip(from: Float, to: Float) = Path().apply {
                for (i in 0..STEPS) (i / STEPS.toFloat()).let { p -> (middle(p) + half(p) * from).let { x -> if (i == 0) moveTo(x, 0f) else lineTo(x, h * p) } }
                for (i in STEPS downTo 0) (i / STEPS.toFloat()).let { p -> lineTo(middle(p) + half(p) * to, h * p) }
                close()
            }
            val road = strip(-1f, 1f)
            val left = strip(-1.05f, -1f)
            val right = strip(1f, 1.05f)
            val shape = Path().apply {
                addRoundRect(RoundRect(Rect(-STONE_W / 2, -STONE_H, STONE_W / 2, 0f), CornerRadius(STONE_W / 2), CornerRadius(STONE_W / 2), CornerRadius(4f), CornerRadius(4f)))
            }
            onDrawBehind {
                drawPath(road, FitColors.Raised)
                drawPath(left, TownColors.Yours)
                drawPath(right, TownColors.Yours)
                // Only these move, so only they are worked out for each picture.
                var from = -(gone.floatValue % DASH_EVERY_M)
                while (from < DASHES_TO_M) {
                    val near = depth(from)
                    val far = depth(from + DASH_M)
                    drawLine(FitColors.Muted, Offset(middle(near), h * near), Offset(middle(far), h * far), w * 0.02f * (near + far) / 2)
                    from += DASH_EVERY_M
                }
                if (light != null) light(light, ::middle, ::half)
                if (stone != null && number != null) {
                    val p = nearness(stone.away)
                    val large = (0.12f + p) * density
                    translate(middle(p) + half(p) * 1.12f + STONE_W / 2 * large, h * p) {
                        scale(large, Offset.Zero) {
                            drawPath(shape, FitColors.White)
                            val fits = minOf(STONE_W * 0.66f / number.size.width, STONE_H * 0.52f / number.size.height)
                            scale(fits, Offset.Zero) { drawText(number, TownColors.Ink, Offset(-number.size.width / 2f, -(STONE_H * 0.55f) / fits - number.size.height / 2f)) }
                        }
                    }
                }
            }
        },
    )
}

private fun DrawScope.light(light: RoadLight, middle: (Float) -> Float, half: (Float) -> Float) {
    val behind = light.away < 0
    val p = if (behind) 1f else nearness(light.away / LIGHT_REACH_M)
    val at = Offset(middle(p) - half(p) * 0.4f, size.height * p)
    // From behind only its glow is seen, the larger the closer it is.
    val reach = if (behind) size.width * (0.55f - 0.25f * (abs(light.away) / LIGHT_REACH_M).coerceAtMost(1f)) else (14 + 60 * p).dp.toPx()
    drawCircle(Brush.radialGradient(listOf(light.color.copy(alpha = 0.6f), light.color.copy(alpha = 0f)), at, reach), reach, at)
    if (!behind) drawCircle(light.color, (3 + 9 * p).dp.toPx(), at)
}

/**
 * How near something looks that is [away], a share of the farthest the road shows: 0 is the horizon, 1 is here. Nearer
 * than it would really look from afar, so that it can be seen coming all the way.
 */
fun nearness(away: Float): Float = (1 - away.coerceIn(0f, 1f)).let { 0.06f + 0.94f * it * it }

/** How far down the road a spot on the ground lies, so many metres from the runner. */
private fun depth(metres: Float) = CAMERA_M / (CAMERA_M + metres.coerceAtLeast(-CAMERA_M / 4))

/** The metres gone since the road began to move, while it does. */
@Composable
private fun metresGone(speed: Float): FloatState {
    val gone = remember { mutableFloatStateOf(0f) }
    val now by rememberUpdatedState(speed)
    val moving = speed > 0f
    LaunchedEffect(moving) {
        if (!moving || lessMovement()) return@LaunchedEffect
        var last = 0L
        while (true) {
            withFrameNanos { at ->
                // After the screen was off it goes on from where it was.
                if (last != 0L) gone.floatValue = (gone.floatValue + ((at - last) / 1e9f).coerceAtMost(0.1f) * now) % (DASH_EVERY_M * 1000)
                last = at
            }
            // Every other frame at 60 Hz: a run is long, and the battery notices.
            delay(FRAME_GAP_MS)
        }
    }
    return gone
}

private const val FRAME_GAP_MS = 20L
private const val STEPS = 14
private const val CAMERA_M = 4f
private const val DASH_EVERY_M = 9f
private const val DASH_M = 3f
private const val DASHES_TO_M = 150f
private const val LIGHT_REACH_M = 200f

/** Of a stone that is here, in dp. */
private const val STONE_W = 96f
private const val STONE_H = 124f
