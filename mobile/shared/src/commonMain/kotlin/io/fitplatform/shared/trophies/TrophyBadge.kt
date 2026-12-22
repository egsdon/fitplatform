package io.fitplatform.shared.trophies

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitMotion
import io.fitplatform.designsystem.rememberAppearing
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * A trophy's badge: a small coloured picture once earned; the same in grey before, with an orange edge for how far along.
 * Its shapes are made once for a size; only the edge is drawn again, as it comes in.
 */
@Composable
internal fun TrophyBadge(t: Trophy, modifier: Modifier = Modifier, size: Dp = 84.dp) {
    val ring = rememberAppearing(easing = FitMotion.Ease)
    val art = TrophyArt.of(t.kind)
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Spacer(
            Modifier.size(size).drawWithCache {
                val middle = Offset(this.size.width / 2, this.size.height / 2)
                val r = this.size.minDimension / 2
                val outline = badgeOutline(art.shape, middle, r)
                val inside = badgeOutline(art.shape, middle, r * 0.92f)
                val edge = 3.dp.toPx()
                onDrawBehind {
                    badge(art, t.earned, outline, inside)
                    val share = if (t.earned) 0f else t.share * ring()
                    if (share > 0f) drawPath(badgeOutline(art.shape, middle, r - edge / 2, share), FitColors.Accent, style = Stroke(edge, cap = StrokeCap.Round, join = StrokeJoin.Round))
                }
            },
        )
        art.mark?.let { m ->
            // Sized by the badge, not by the reader's text size: it is part of the picture, and its name stands under it.
            val fontSize = with(LocalDensity.current) { (size * (m.size / 100f)).toSp() }
            Text(
                m.text, Modifier.offset(y = size * ((m.y - 50f) / 100f)), color = if (t.earned) m.color else unearned(m.color), maxLines = 1, softWrap = false,
                style = MaterialTheme.typography.titleLarge.copy(fontSize = fontSize, lineHeight = fontSize, fontWeight = FontWeight.Bold),
            )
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
