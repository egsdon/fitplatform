package io.fitplatform.designsystem

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlin.math.pow

/** A day on a street: [lit] when you ran it, [next] when it is the one that goes out next. */
class Lamp(val daysAgo: Int, val lit: Boolean, val next: Boolean)

/** The last [days] days, today first. [ran] and [next] are days ago; [next] is as the server says. */
fun lamps(ran: Set<Int>, next: Int?, days: Int = 30): List<Lamp> = (0 until days).map { Lamp(it, lit = it in ran, next = it == next && it in ran) }

/**
 * A street at night with a lamp for each day, today's the nearest. The one that goes out next has a ring; when that is
 * [tonight] it blinks as the page opens, and stays half lit.
 */
@Composable
fun LampStreet(lamps: List<Lamp>, tonight: Boolean, description: String, modifier: Modifier = Modifier) {
    val last = remember { Animatable(1f) }
    LaunchedEffect(tonight) { if (tonight) last.goOut() else last.snapTo(1f) }
    Spacer(
        modifier.fillMaxWidth().height(220.dp).semantics { contentDescription = description }.drawWithCache {
            val end = size.height * 0.16f
            val middle = size.width / 2
            val road = Path().apply {
                moveTo(middle, end)
                lineTo(size.width * 0.94f, size.height)
                lineTo(size.width * 0.06f, size.height)
                close()
            }
            val spots = lamps.map { lamp ->
                val near = 0.93f.pow(lamp.daysAgo)
                val foot = Offset(middle + (if (lamp.daysAgo % 2 == 0) -1 else 1) * size.width * 0.42f * near, end + (size.height * 0.96f - end) * near)
                Spot(lamp, near, foot, foot - Offset(0f, size.height * 0.62f * near), size.width * 0.17f * near)
            }.asReversed()
            onDrawBehind {
                drawPath(road, FitColors.Raised)
                for (s in spots) {
                    val much = if (!s.lamp.lit) 0f else if (s.lamp.next) last.value else 1f
                    if (much > 0f) drawOval(s.ground, Offset(s.foot.x - s.reach, s.foot.y - s.reach * 0.28f), Size(s.reach * 2, s.reach * 0.56f), alpha = 0.5f * much)
                    drawLine(TownColors.Nobody, s.foot, s.head, (4.dp.toPx() * s.near).coerceAtLeast(1f), StrokeCap.Round)
                    val bulb = (7.dp.toPx() * s.near).coerceAtLeast(1.5.dp.toPx())
                    drawCircle(TownColors.Nobody, bulb, s.head)
                    if (much > 0f) {
                        drawCircle(s.air, s.reach * 0.7f, s.head, alpha = 0.6f * much)
                        drawCircle(TownColors.Lamp, bulb, s.head, alpha = much)
                    }
                    if (s.lamp.next) drawCircle(FitColors.White, bulb + 4.dp.toPx(), s.head, style = Stroke(1.5.dp.toPx()))
                }
            }
        },
    )
}

/** Blinks three times, then stays half lit. */
internal suspend fun Animatable<Float, AnimationVector1D>.goOut() {
    if (lessMovement()) return snapTo(0.5f)
    repeat(3) {
        animateTo(0.1f, tween(180))
        animateTo(1f, tween(180))
    }
    animateTo(0.5f, tween(180))
}

private class Spot(val lamp: Lamp, val near: Float, val foot: Offset, val head: Offset, val reach: Float) {
    private val light = listOf(TownColors.Lamp, TownColors.Lamp.copy(alpha = 0f))
    val ground = Brush.radialGradient(light, foot, reach)
    val air = Brush.radialGradient(light, head, reach * 0.7f)
}
