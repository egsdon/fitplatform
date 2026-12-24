package io.fitplatform.designsystem

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.keyframes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

/** Whose a street is, as its sign shows it. */
sealed interface SignState {
    data object Yours : SignState

    /** Yours, and about to be lost: it hangs by one screw. */
    data object Loose : SignState
    data class Theirs(val color: Color) : SignState
    data object Nobody : SignState
}

/** How crooked a sign hangs, in degrees. */
fun tilt(state: SignState): Float = if (state == SignState.Loose) 7f else 0f

/**
 * A street's sign: its [name], and under it [why] it hangs loose or who holds it. One that is [new] swings in once, from
 * its left screw; with less movement on it is there at once.
 */
@Composable
fun StreetSign(name: String, state: SignState, modifier: Modifier = Modifier, why: String? = null, new: Boolean = false, onClick: (() -> Unit)? = null) {
    val type = signType()
    val rest = tilt(state)
    val swing = remember { Animatable(if (new) -14f else 0f) }
    LaunchedEffect(Unit) { if (new) swing.settle() }
    val press = remember { MutableInteractionSource() }
    val plate = when (state) {
        SignState.Yours, SignState.Loose -> TownColors.Yours
        is SignState.Theirs -> state.color
        SignState.Nobody -> null
    }
    val words = plate?.let(TownColors::textOn) ?: FitColors.Muted
    Box(
        modifier
            .then(if (onClick != null) Modifier.sinksWhenPressed(press).clickable(press, indication = null, role = Role.Button, onClick = onClick).minimumInteractiveComponentSize() else Modifier.semantics(mergeDescendants = true) { })
            // A crooked sign reaches lower on its right: it takes that room too.
            .layout { measurable, constraints ->
                val p = measurable.measure(constraints)
                layout(p.width, p.height + (sin(rest * PI / 180) * p.width).roundToInt()) { p.place(0, 0) }
            }
            .graphicsLayer {
                rotationZ = rest + swing.value
                transformOrigin = TransformOrigin(SCREW.toPx() / size.width, 0.5f)
            }
            .widthIn(max = 220.dp)
            .drawBehind {
                if (plate == null) {
                    val dash = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()))
                    val half = 1.dp.toPx()
                    drawRoundRect(TownColors.Nobody, Offset(half, half), Size(size.width - half * 2, size.height - half * 2), CornerRadius(5.dp.toPx()), Stroke(2.dp.toPx(), pathEffect = dash))
                    return@drawBehind
                }
                drawRoundRect(plate, cornerRadius = CornerRadius(5.dp.toPx()))
                val inset = 3.5.dp.toPx()
                drawRoundRect(words, Offset(inset, inset), Size(size.width - inset * 2, size.height - inset * 2), CornerRadius(3.dp.toPx()), Stroke(1.dp.toPx()))
                val screw = SCREW.toPx()
                drawCircle(words, 2.dp.toPx(), Offset(screw, size.height / 2))
                if (state != SignState.Loose) drawCircle(words, 2.dp.toPx(), Offset(size.width - screw, size.height / 2))
            }
            .padding(horizontal = 17.dp, vertical = 8.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Column {
            Text(name, style = type.name, color = words, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (why != null) Text(why, style = type.why, color = words, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Swings less and less until it hangs straight. */
internal suspend fun Animatable<Float, AnimationVector1D>.settle() {
    if (lessMovement()) return snapTo(0f)
    animateTo(0f, keyframes { durationMillis = FitMotion.DRAW_MS; 8f at 230; -4f at 420; 2f at 570 })
}

/** From a sign's edge to the middle of its screw. */
private val SCREW = 9.dp
