package io.fitplatform.shared.rank

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.fitplatform.designsystem.FitColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

internal fun RankTier.color(): Color = when (this) {
    RankTier.BRONZE -> Color(0xFFB97844)
    RankTier.SILVER -> Color(0xFFA9B2C3)
    RankTier.GOLD -> Color(0xFFFFC857)
    RankTier.PLATINUM -> Color(0xFF7CC4D8)
    RankTier.DIAMOND -> Color(0xFF4F8FEA)
    RankTier.LEGEND -> Color(0xFFE2504B)
}

private val Mark = Color(0xFF1B1830)
private val Star = Color(0xFFFFC857)

/** A shield in the tier's metal: a chevron for each division climbed, a star at the top. Grey without a rank. */
@Composable
internal fun RankBadge(tier: RankTier?, division: Int?, modifier: Modifier = Modifier, size: Dp = 84.dp) {
    Spacer(
        modifier.size(size).drawWithCache {
            val u = this.size.minDimension / 100f
            val outline = shield(u, 0f)
            val inside = shield(u, 6f)
            val ground = tier?.color() ?: FitColors.Field
            val edge = lerp(ground, Color.White, if (tier == null) 0.1f else 0.45f)
            val fold = lerp(ground, Mark, 0.16f)
            val marks = division?.let { d ->
                val n = 4 - d
                (0 until n).map { i ->
                    val y = 50f + (i - (n - 1) / 2f) * 17f
                    Path().apply { moveTo(30f * u, (y + 8f) * u); lineTo(50f * u, (y - 6f) * u); lineTo(70f * u, (y + 8f) * u) }
                }
            }.orEmpty()
            val star = if (tier == RankTier.LEGEND) star(u) else null
            val stroke = Stroke(8f * u, cap = StrokeCap.Round, join = StrokeJoin.Round)
            onDrawBehind {
                drawPath(outline, edge)
                drawPath(inside, ground)
                clipRect(left = 50f * u) { drawPath(inside, fold) }
                marks.forEach { drawPath(it, Mark, style = stroke) }
                star?.let { drawPath(it, Star) }
            }
        },
    )
}

/** A hundred units wide and high, [by] in from its edge. */
private fun shield(u: Float, by: Float) = Path().apply {
    val l = (11f + by) * u
    val r = (89f - by) * u
    val t = (12f + by) * u
    moveTo(50f * u, (2f + by) * u)
    quadraticTo(70f * u, t, r, t)
    lineTo(r, 50f * u)
    quadraticTo(r, 80f * u, 50f * u, (98f - by * 1.15f) * u)
    quadraticTo(l, 80f * u, l, 50f * u)
    lineTo(l, t)
    quadraticTo(30f * u, t, 50f * u, (2f + by) * u)
    close()
}

private fun star(u: Float) = Path().apply {
    repeat(10) { i ->
        val a = PI.toFloat() * i / 5 - PI.toFloat() / 2
        val d = if (i % 2 == 0) 27f else 12f
        val p = Offset((50f + cos(a) * d) * u, (50f + sin(a) * d) * u)
        if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y)
    }
    close()
}
