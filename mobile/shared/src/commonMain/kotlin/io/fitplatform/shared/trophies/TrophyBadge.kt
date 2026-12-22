package io.fitplatform.shared.trophies

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitMotion
import io.fitplatform.designsystem.rememberAppearing
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * A trophy's badge: orange once earned; grey before, with an orange ring for how far along. Its mark is a few
 * characters ("21.1") or a small drawing (a sun for the early bird).
 */
@Composable
internal fun TrophyBadge(t: Trophy, modifier: Modifier = Modifier, size: Dp = 72.dp) {
    val ring = rememberAppearing(easing = FitMotion.Ease)
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size)) {
            if (t.earned) {
                drawCircle(FitColors.Accent)
            } else {
                val width = 3.dp.toPx()
                drawCircle(FitColors.Top)
                drawCircle(FitColors.Field, radius = this.size.minDimension / 2 - width / 2, style = Stroke(width))
                val share = t.share * ring()
                if (share > 0f) {
                    drawArc(
                        FitColors.Accent, -90f, 360f * share, useCenter = false,
                        topLeft = Offset(width / 2, width / 2), size = Size(this.size.width - width, this.size.height - width),
                        style = Stroke(width, cap = StrokeCap.Round),
                    )
                }
            }
        }
        val color = if (t.earned) FitColors.OnAccent else FitColors.Muted
        val mark = TrophyWords.mark(t.kind)
        if (mark != null) {
            val factor = when (mark.length) {
                in 0..2 -> 0.36f
                3 -> 0.3f
                4 -> 0.25f
                else -> 0.21f
            }
            Text(
                mark, color = color, maxLines = 1, softWrap = false,
                style = MaterialTheme.typography.titleLarge.copy(fontSize = (size.value * factor).sp, lineHeight = (size.value * factor * 1.1f).sp, fontWeight = FontWeight.Bold),
            )
        } else {
            Icon(TrophyWords.icon(t.kind), null, Modifier.size(size * 0.42f), tint = color)
        }
    }
}

/** Short orange strokes flying out from a badge [size] across, once, as the page comes up: something was just earned. */
@Composable
internal fun Modifier.burst(size: Dp): Modifier {
    val p = rememberAppearing(durationMillis = 900, after = FitMotion.INSIDE_MS + 300, easing = FitMotion.Ease)
    return drawBehind {
        val t = p()
        if (t <= 0f || t >= 1f) return@drawBehind
        val r = size.toPx() / 2
        val from = r + 3.dp.toPx() + 12.dp.toPx() * t
        val length = 7.dp.toPx() * (1f - t) + 1.dp.toPx()
        repeat(RAYS) { i ->
            val angle = 2 * PI * i / RAYS - PI / 2
            val dx = cos(angle).toFloat()
            val dy = sin(angle).toFloat()
            drawLine(
                FitColors.Accent, Offset(center.x + dx * from, center.y + dy * from), Offset(center.x + dx * (from + length), center.y + dy * (from + length)),
                strokeWidth = 2.5.dp.toPx(), cap = StrokeCap.Round, alpha = 1f - t,
            )
        }
    }
}

private const val RAYS = 10
