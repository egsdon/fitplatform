package io.fitplatform.designsystem

import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** The dark street map's colours, for what is drawn to look like it. */
object MapColors {
    val Block = Color(0xFF17181B)
    val Street = Color(0xFF26282D)
    val Park = Color(0xFF1C1F1E)
    val Water = Color(0xFF0A0B0D)
}

/** Corners of an invented loop, as parts of the width and height. */
private val LOOP = listOf(0.30f to 0.86f, 0.24f to 0.62f, 0.14f to 0.64f, 0.10f to 0.42f, 0.33f to 0.36f, 0.31f to 0.22f, 0.55f to 0.16f, 0.66f to 0.22f, 0.70f to 0.42f, 0.84f to 0.58f, 0.80f to 0.74f)

/**
 * A city that doesn't exist, in the map's colours: behind the sign-in screens and wherever there is no run to show.
 * Never behind a real route, whose streets are the real ones or none. [loopFrom] adds a drawn route, as
 * decoration, below that height: clear of a name on top.
 */
@Composable
fun Streets(modifier: Modifier = Modifier, loopFrom: Dp? = null) {
    Spacer(
        modifier.clipToBounds().drawWithCache {
            val w = size.width
            val h = size.height
            val gap = 46.dp.toPx()
            val river = Path().apply {
                moveTo(w * 0.62f, -gap)
                cubicTo(w * 0.72f, h * 0.22f, w * 0.80f, h * 0.30f, w * 0.90f, h * 0.48f)
                cubicTo(w * 0.98f, h * 0.64f, w * 0.88f, h * 0.80f, w * 0.96f, h + gap)
            }
            val highest = LOOP.minOf { it.second }
            val lowest = LOOP.maxOf { it.second }
            val from = (loopFrom?.toPx() ?: 0f).coerceIn(highest * h, h / 2)
            val loop = LOOP.map { (x, y) -> Offset(x * w, from + (y - highest) / (lowest - highest) * (lowest * h - from)) }
            val route = Path().apply {
                loop.forEachIndexed { i, p -> if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) }
                close()
            }
            onDrawBehind {
                drawRect(MapColors.Block)
                rotate(-14f, Offset(w / 2, h / 2)) {
                    val reach = maxOf(w, h)
                    var i = 0
                    var x = w / 2 - reach
                    while (x < w / 2 + reach) {
                        drawLine(MapColors.Street, Offset(x, h / 2 - reach), Offset(x, h / 2 + reach), strokeWidth = (if (i % 4 == 0) 9 else 4).dp.toPx())
                        if (i % 5 == 2) drawRect(MapColors.Park, Offset(x + 3.dp.toPx(), h * 0.3f + (i % 3) * gap), Size(gap - 6.dp.toPx(), gap * 1.3f))
                        x += gap
                        i++
                    }
                    var y = h / 2 - reach
                    i = 0
                    while (y < h / 2 + reach) {
                        drawLine(MapColors.Street, Offset(w / 2 - reach, y), Offset(w / 2 + reach, y), strokeWidth = (if (i % 3 == 0) 9 else 4).dp.toPx())
                        y += gap * 1.3f
                        i++
                    }
                }
                drawPath(river, MapColors.Park, style = Stroke(86.dp.toPx(), cap = StrokeCap.Round))
                drawPath(river, MapColors.Water, style = Stroke(46.dp.toPx(), cap = StrokeCap.Round))
                if (loopFrom != null) {
                    val round = PathEffect.cornerPathEffect(14.dp.toPx())
                    drawPath(route, MapColors.Block, style = Stroke(10.dp.toPx(), join = StrokeJoin.Round, pathEffect = round))
                    drawPath(route, FitColors.Accent, style = Stroke(5.dp.toPx(), join = StrokeJoin.Round, pathEffect = round))
                    val start = (loop.first() + loop.last()) / 2f
                    drawCircle(MapColors.Block, 8.dp.toPx(), start)
                    drawCircle(FitColors.White, 5.5.dp.toPx(), start)
                }
            }
        },
    )
}

/** A ring of dashes: something that was planned and didn't happen. */
internal fun Modifier.dashedRing(color: Color = FitColors.Ring) = drawBehind {
    val width = 2.dp.toPx()
    drawCircle(
        color,
        radius = (size.minDimension - width) / 2,
        style = Stroke(width, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()))),
    )
}
