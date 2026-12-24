package io.fitplatform.shared.town

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.unit.dp
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.TownColors
import io.fitplatform.designsystem.lessMovement
import kotlin.math.abs
import kotlin.math.pow

/**
 * No town yet: blocks of houses in the dark, clearly a drawing. One lamp is lit; while the streets are [looking]ed up
 * they go on one by one, and out again.
 */
@Composable
internal fun DarkTownTop(looking: Boolean, words: @Composable ColumnScope.() -> Unit) = UnderTheSky(words, ground = { DarkTown(looking) })

@Composable
private fun DarkTown(looking: Boolean) {
    val lit = remember { Animatable(1f) }
    LaunchedEffect(looking) {
        if (!looking || lessMovement()) return@LaunchedEffect lit.snapTo(if (looking) CORNERS.size / 2f else 1f)
        while (true) {
            lit.snapTo(1f)
            lit.animateTo(CORNERS.size + 2f, tween(CORNERS.size * 420, easing = LinearEasing))
        }
    }
    Spacer(
        Modifier.fillMaxSize().drawWithCache {
            /** A corner of the grid: [across] streets beside the middle one, [away] streets from the nearest. */
            fun corner(across: Float, away: Float): Offset {
                val near = 0.66f.pow(away)
                return Offset(size.width / 2 + across * size.width * 0.44f * near, size.height * (1.02f * near - 0.06f))
            }
            val blocks = Path().apply {
                for (away in 0..5) for (across in -5..4) {
                    val left = across + 0.08f
                    val right = across + 0.92f
                    val front = away + 0.1f
                    val back = away + 0.88f
                    corner(left, front).let { moveTo(it.x, it.y) }
                    listOf(corner(right, front), corner(right, back), corner(left, back)).forEach { lineTo(it.x, it.y) }
                    close()
                }
            }
            val lamps = CORNERS.map { (across, away) -> corner(across, away) to 0.66f.pow(away) }
            onDrawBehind {
                drawPath(blocks, FitColors.Raised)
                lamps.forEachIndexed { i, (at, near) ->
                    // Each takes a moment to come on.
                    val much = (lit.value - i).coerceIn(0f, 1f)
                    val wide = 60.dp.toPx() * near
                    if (much > 0f) for (ring in 1..4) (wide * ring / 4).let { r -> drawOval(TownColors.Lamp, Offset(at.x - r, at.y - r * 0.4f), Size(r * 2, r * 0.8f), alpha = 0.09f * much) }
                    drawCircle(if (much > 0f) TownColors.Lamp else TownColors.Nobody, 4.5.dp.toPx() * near.coerceAtLeast(0.4f), at, alpha = if (much > 0f) 0.4f + 0.6f * much else 1f)
                }
            }
        },
    )
}

/** Where the lamps stand, in the order they go on: from the nearest outwards. */
private val CORNERS: List<Pair<Float, Float>> = (1..4).flatMap { away -> (-2..2).map { it.toFloat() to away.toFloat() } }.sortedBy { (across, away) -> away + abs(across) * 0.8f }
