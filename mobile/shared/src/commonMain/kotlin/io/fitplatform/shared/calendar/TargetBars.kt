package io.fitplatform.shared.calendar

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.plan.StepComparisonDto
import io.fitplatform.contracts.api.plan.TargetMetric
import io.fitplatform.contracts.workout.StepIntent
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitMotion
import io.fitplatform.designsystem.rememberAppearing
import org.jetbrains.compose.resources.stringResource

/** What each step asked for and the average that was run in it, on one scale: faster, or a higher heart rate, is up. */
internal class TargetChart(val steps: List<Part>, val lowest: Double, val highest: Double) {
    class Part(val intent: StepIntent, val seconds: Double, val min: Double?, val max: Double?, val average: Double?)

    companion object {
        /** Null when no step has both a target in pace or heart rate and an average to set against it. */
        fun of(steps: List<StepComparisonDto>): TargetChart? {
            val metric = listOf(TargetMetric.SPEED, TargetMetric.HEART_RATE)
                .maxBy { m -> steps.count { it.targetRange?.metric == m } }
            val parts = steps.map { s ->
                val range = s.targetRange?.takeIf { it.metric == metric }
                Part(
                    s.intent,
                    s.actual?.durationSeconds?.takeIf { it > 0 } ?: WorkoutWords.seconds(s.duration).toDouble(),
                    range?.min, range?.max,
                    if (metric == TargetMetric.SPEED) s.actual?.avgSpeedMps?.takeIf { it > 0 } else s.actual?.avgHr?.toDouble(),
                )
            }
            if (parts.none { it.average != null && (it.min != null || it.max != null) }) return null
            val all = parts.flatMap { listOfNotNull(it.min, it.max, it.average) }
            val low = all.min()
            val high = all.max()
            val margin = ((high - low) * 0.12).coerceAtLeast(high * 0.02)
            return TargetChart(parts, low - margin, high + margin)
        }
    }
}

/** [chart] drawn: the targets as grey blocks, what was run as an orange line from one step's average to the next. */
@Composable
internal fun TargetBars(chart: TargetChart, description: String, modifier: Modifier = Modifier) {
    val drawn = rememberAppearing(easing = FitMotion.Ease)
    Column(modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = description }) {
        Canvas(Modifier.fillMaxWidth().height(140.dp)) {
            val p = drawn()
            val gap = 5.dp.toPx()
            val total = chart.steps.sumOf { it.seconds }
            val least = total * 0.02
            val sizes = chart.steps.map { maxOf(it.seconds, least) }
            val room = size.width - gap * (sizes.size - 1)
            val unit = room / sizes.sum()
            fun y(v: Double) = (size.height * (1 - (v - chart.lowest) / (chart.highest - chart.lowest))).toFloat()
            val line = Path()
            var drawing = false
            var last = Offset.Zero
            var x = 0f
            chart.steps.forEachIndexed { i, step ->
                val width = (sizes[i] * unit).toFloat()
                if (step.min != null || step.max != null) {
                    val top = y(step.max ?: chart.highest)
                    val bottom = y(step.min ?: chart.lowest)
                    val height = maxOf(bottom - top, 10.dp.toPx())
                    val radius = minOf(9.dp.toPx(), width / 2)
                    drawRoundRect(FitColors.BarLow, Offset(x, (top + bottom - height) / 2), Size(width, height), CornerRadius(radius, radius), alpha = (p * 2.5f).coerceAtMost(1f))
                }
                if (step.average == null) {
                    drawing = false
                } else {
                    // Flat where the step's average is, easing from one step to the next.
                    val ease = minOf(width / 4, 14.dp.toPx())
                    val from = Offset(x + if (drawing) ease else 0f, y(step.average))
                    if (drawing) {
                        val middle = (last.x + from.x) / 2
                        line.cubicTo(middle, last.y, middle, from.y, from.x, from.y)
                    } else {
                        line.moveTo(from.x, from.y)
                    }
                    last = Offset(x + width - if (i < chart.steps.lastIndex) ease else 0f, from.y)
                    line.lineTo(last.x, last.y)
                    drawing = true
                }
                x += width + gap
            }
            clipRect(right = if (p < 1f) size.width * p + 6.dp.toPx() else size.width) {
                drawPath(line, FitColors.Top, style = Stroke(9.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                drawPath(line, FitColors.Accent, style = Stroke(4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
        if (chart.steps.size in 2..4) {
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                chart.steps.forEach { step ->
                    Text(
                        stringResource(WorkoutWords.purpose(step.intent, Sport.RUNNING)), Modifier.weight(step.seconds.toFloat().coerceAtLeast(1f)),
                        style = MaterialTheme.typography.labelMedium, color = FitColors.Muted, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
