package io.fitplatform.shared.calendar

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.contracts.workout.WorkoutDefinition
import io.fitplatform.contracts.workout.WorkoutText
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitMotion
import io.fitplatform.designsystem.rememberAppearing
import io.fitplatform.shared.resolve

/**
 * A workout drawn: its steps as bars, or a lap of the track for one steady run, which as a bar is only a block of
 * orange. With [labels] it says its parts, or the pace to hold.
 */
@Composable
internal fun WorkoutPicture(definition: WorkoutDefinition, units: UnitSystem, height: Dp, modifier: Modifier = Modifier, labels: Boolean = false) {
    val only = remember(definition) { definition.blocks().flatten().singleOrNull() }
    if (only != null && definition.sport in ON_FOOT) {
        val words = if (labels) (WorkoutWords.target(only.target, definition.sport, units) ?: WorkoutWords.label(only)).resolve() else null
        TrackPicture(WorkoutText.summary(definition, units), words, modifier.height(height))
    } else {
        WorkoutBars(definition, units, height, modifier, labels)
    }
}

private val ON_FOOT = setOf(Sport.RUNNING, Sport.WALKING, Sport.HIKING)

/** A running track from above, one lap of it in orange, and [words] on the grass. */
@Composable
private fun TrackPicture(description: String, words: String?, modifier: Modifier) {
    val drawn = rememberAppearing(easing = FitMotion.Ease)
    Box(modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = description }, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val large = size.height > 90.dp.toPx()
            val lane = (if (large) 11.dp else 6.dp).toPx()
            val line = (if (large) 6.dp else 4.dp).toPx()
            val h = size.height - line
            val w = minOf(size.width - line, h * 2.5f)
            val left = (size.width - w) / 2
            val top = line / 2

            /** Once round, [inset] from the outside, the way races go: from the finish line to the right. */
            fun lap(inset: Float) = Path().apply {
                val r = h / 2 - inset
                val (l, t) = left + inset to top + inset
                val right = left + w - inset
                val bottom = top + h - inset
                moveTo(size.width / 2, bottom)
                lineTo(right - r, bottom)
                arcTo(Rect(right - 2 * r, t, right, bottom), 90f, -180f, false)
                lineTo(l + r, t)
                arcTo(Rect(l, t, l + 2 * r, bottom), 270f, -180f, false)
                lineTo(size.width / 2, bottom)
            }

            val lanes = if (large) 4 else 3
            repeat(lanes) { i -> drawPath(lap(i * lane), FitColors.BarLow, style = Stroke(1.5.dp.toPx())) }
            val finish = size.width / 2
            drawLine(FitColors.Muted, Offset(finish, top + h), Offset(finish, top + h - (lanes - 1) * lane), 2.dp.toPx())

            val mine = lap(lane)
            val measure = PathMeasure().apply { setPath(mine, false) }
            val run = Path()
            measure.getSegment(0f, measure.length * drawn(), run, true)
            drawPath(run, FitColors.Accent, style = Stroke(line, cap = StrokeCap.Round))
        }
        if (words != null) Text(words.replaceFirstChar(Char::uppercase), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center, maxLines = 1)
    }
}
