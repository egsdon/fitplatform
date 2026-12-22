package io.fitplatform.designsystem

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.drawscope.clipRect
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.max

/**
 * Bars, one per period, the one still going on ([ongoing], the last unless given) in orange and the picked one in white,
 * its value over it. Tap
 * or drag across to pick one: the screen says what the picked bar is. For screen readers each bar is an element that
 * reads [barDescription], which should say all that picking it would, so the elements aren't tappable: twelve weeks
 * across a phone leaves each one half the 48dp a tap target needs.
 */
@Composable
fun FitBarChart(
    values: List<Double>,
    selected: Int,
    onSelect: (Int) -> Unit,
    barDescription: @Composable (Int) -> String,
    valueLabel: @Composable (Double) -> String,
    xLabels: Map<Int, String>,
    modifier: Modifier = Modifier,
    height: Dp = 176.dp,
    /** The period still going on; null when all of them are over. */
    ongoing: Int? = values.lastIndex,
) {
    val labelStyle = MaterialTheme.typography.labelSmall.copy(color = FitColors.Muted)
    val valueStyle = MaterialTheme.typography.titleSmall
    val measurer = rememberTextMeasurer()
    val label = values.getOrNull(selected)?.let { valueLabel(it) }.orEmpty()
    val descriptions = values.indices.map { barDescription(it) }
    val labelsHeight = 22.dp
    val shares = movingShares(values.shares(0.0))

    Box(modifier.fillMaxWidth().height(height)) {
        Canvas(
            Modifier.fillMaxSize()
                .pointerInput(values.size) { detectTapGestures { onSelect(indexAt(it.x, size.width.toFloat(), values.size)) } }
                .pointerInput(values.size) {
                    detectHorizontalDragGestures { change, _ -> onSelect(indexAt(change.position.x, size.width.toFloat(), values.size)) }
                },
        ) {
            val bottom = size.height - labelsHeight.toPx()
            val top = 26.dp.toPx()
            val slot = size.width / values.size
            val gap = if (slot > 12.dp.toPx()) 5.dp.toPx() else 2.dp.toPx()
            val width = max(1f, slot - gap)
            values.forEachIndexed { i, v ->
                val h = max(4.dp.toPx(), shares.getOrNull(i)?.value?.let { it * (bottom - top) } ?: 0f)
                val color = when {
                    i == ongoing -> FitColors.Accent
                    i == selected -> FitColors.White
                    v <= 0 -> FitColors.Field
                    else -> FitColors.Ran
                }
                drawRoundRect(color, Offset(slot * i + gap / 2, bottom - h), Size(width, h), CornerRadius(minOf(7.dp.toPx(), width / 2, h / 2)))
                if (i == selected && v > 0) {
                    val laid = measurer.measure(label, valueStyle.copy(color = if (i == ongoing) FitColors.Accent else FitColors.White))
                    val x = slot * (i + 0.5f) - laid.size.width / 2f
                    drawText(laid, topLeft = Offset(x.coerceIn(0f, max(0f, size.width - laid.size.width)), bottom - h - laid.size.height - 3.dp.toPx()))
                }
            }
            xLabels.forEach { (i, text) ->
                val laid = measurer.measure(text, labelStyle)
                val x = slot * (i + 0.5f) - laid.size.width / 2f
                drawText(laid, topLeft = Offset(x.coerceIn(0f, max(0f, size.width - laid.size.width)), bottom + 5.dp.toPx()))
            }
        }
        // One element per bar for screen readers, over the plot; only read, never tapped (see above).
        Row(Modifier.fillMaxSize().padding(bottom = labelsHeight)) {
            values.indices.forEach { i ->
                Box(
                    Modifier.weight(1f).fillMaxHeight().semantics {
                        contentDescription = descriptions[i]
                        this.selected = i == selected
                    },
                )
            }
        }
    }
}

/** One of [LabeledBars]: its height from [value], words over and under it, and all of it in words for screen readers. */
class BarItem(
    val value: Double,
    val over: String?,
    val under: String,
    val description: String,
    val color: Color = FitColors.Bar,
    val overColor: Color = FitColors.White,
    val underColor: Color = FitColors.Muted,
)

/**
 * A few bars, each with its value over it and its name under it: the days of a week, the kilometres of a run. More
 * than fit scroll sideways. Heights run from [from] (a stub) to the largest value.
 */
@Composable
fun LabeledBars(
    items: List<BarItem>,
    modifier: Modifier = Modifier,
    height: Dp = 160.dp,
    from: Double = 0.0,
    minBarWidth: Dp = 38.dp,
    onClick: ((Int) -> Unit)? = null,
) {
    if (items.isEmpty()) return
    val shares = movingShares(items.map { it.value }.shares(from))
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val gap = 7.dp
        val width = maxOf(minBarWidth, (maxWidth - gap * (items.size - 1)) / items.size)
        Row(
            Modifier.then(if (width * items.size + gap * (items.size - 1) > maxWidth + 1.dp) Modifier.horizontalScroll(rememberScrollState()) else Modifier)
                .height(height),
            horizontalArrangement = Arrangement.spacedBy(gap),
            verticalAlignment = Alignment.Bottom,
        ) {
            items.forEachIndexed { i, bar ->
                val share = shares.getOrNull(i)?.value?.coerceIn(0f, 1f) ?: 0f
                Column(
                    Modifier.width(width).fillMaxHeight()
                        .then(if (onClick != null) Modifier.selectable(false, interactionSource = null, indication = null) { onClick(i) } else Modifier)
                        .clearAndSetSemantics { contentDescription = bar.description },
                    verticalArrangement = Arrangement.Bottom,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    // The space left over goes above the bar, so its label sits right on top of it.
                    if (share < 1f) Box(Modifier.weight(1f - share))
                    TightText(bar.over.orEmpty(), color = bar.overColor)
                    Box(Modifier.padding(top = 3.dp).fillMaxWidth().height(5.dp).background(bar.color, RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp)))
                    if (share > 0f) Box(Modifier.weight(share).fillMaxWidth().background(bar.color, RoundedCornerShape(bottomStart = 8.dp, bottomEnd = 8.dp)))
                    TightText(bar.under, Modifier.padding(top = 5.dp), color = bar.underColor)
                }
            }
        }
    }
}

/** One line of a [FitLineChart]: a value per x, null where there is none. */
class LineSeries(val name: String, val values: List<Double?>, val color: Color)

/**
 * Lines over a shared x (days or weeks), on one scale. Tap or drag to pick an x: a white line and dots show it,
 * and the screen says the values, or [selectedLabel] does, in a bubble at the top. A point with no neighbours is
 * drawn as a dot. For screen readers the chart is one element described by [description]; the screen gives the picked
 * values as text.
 */
@Composable
fun FitLineChart(
    series: List<LineSeries>,
    selected: Int?,
    onSelect: (Int) -> Unit,
    xLabels: Map<Int, String>,
    description: String,
    modifier: Modifier = Modifier,
    height: Dp = 150.dp,
    selectedLabel: String? = null,
    /** What the height stands for at least: smaller changes stay small. */
    minSpan: Double = 1.0,
) {
    val bubbleStyle = MaterialTheme.typography.titleSmall.copy(color = FitColors.OnAccent)
    val textStyle = MaterialTheme.typography.labelSmall.copy(color = FitColors.Muted)
    val measurer = rememberTextMeasurer()
    val count = series.maxOfOrNull { it.values.size } ?: 0
    val all = series.flatMap { s -> s.values.filterNotNull() }
    val labelsHeight = 22.dp
    val drawn = rememberAppearing(easing = FitMotion.Ease)

    Canvas(
        modifier.fillMaxWidth().height(height)
            .semantics { contentDescription = description }
            .pointerInput(count) { detectTapGestures { onSelect(pointAt(it.x, size.width.toFloat(), count)) } }
            .pointerInput(count) {
                detectHorizontalDragGestures { change, _ -> onSelect(pointAt(change.position.x, size.width.toFloat(), count)) }
            },
    ) {
        if (count == 0 || all.isEmpty()) return@Canvas
        val edge = 7.dp.toPx()
        val right = size.width - edge
        val bottom = size.height - labelsHeight.toPx() - edge
        val spare = ((minSpan - (all.max() - all.min())) / 2).coerceAtLeast(0.0)
        val lo = all.min() - spare
        val hi = all.max() + spare
        fun y(v: Double) = bottom - (((v - lo) / (hi - lo)) * (bottom - edge)).toFloat()
        fun x(i: Int) = if (count == 1) (edge + right) / 2 else edge + (right - edge) * i / (count - 1)

        selected?.let { drawLine(FitColors.White, Offset(x(it), 0f), Offset(x(it), bottom + edge), strokeWidth = 1.5.dp.toPx()) }
        // Drawn from the left as the page comes up.
        val p = drawn()
        if (p < 1f) clipRect(right = edge + (right - edge) * p + edge) { lines(series, { x(it) }, { y(it) }) } else lines(series, { x(it) }, { y(it) })
        selected?.let { i -> series.firstOrNull()?.values?.getOrNull(i)?.let { v -> dot(Offset(x(i), y(v)), FitColors.White) } }
        if (selected != null && selectedLabel != null) {
            val laid = measurer.measure(selectedLabel, bubbleStyle)
            val pad = Offset(10.dp.toPx(), 5.dp.toPx())
            val bubble = Size(laid.size.width + 2 * pad.x, laid.size.height + 2 * pad.y)
            val at = Offset((x(selected) - bubble.width / 2).coerceIn(0f, max(0f, size.width - bubble.width)), -bubble.height + edge)
            drawRoundRect(FitColors.White, at, bubble, CornerRadius(bubble.height / 2))
            drawText(laid, topLeft = at + pad)
        }
        xLabels.forEach { (i, label) ->
            val laid = measurer.measure(label, textStyle)
            drawText(laid, topLeft = Offset((x(i) - laid.size.width / 2f).coerceIn(0f, max(0f, size.width - laid.size.width)), size.height - labelsHeight.toPx() + 5.dp.toPx()))
        }
    }
}

/** Each of [series] as a line through its values, and a dot where a value has no neighbours. */
private fun DrawScope.lines(series: List<LineSeries>, x: (Int) -> Float, y: (Double) -> Float) {
    series.forEach { s ->
        val path = Path()
        var drawing = false
        s.values.forEachIndexed { i, v ->
            if (v == null) {
                drawing = false
                return@forEachIndexed
            }
            if (drawing) path.lineTo(x(i), y(v)) else path.moveTo(x(i), y(v))
            val alone = s.values.getOrNull(i - 1) == null && s.values.getOrNull(i + 1) == null
            if (alone) dot(Offset(x(i), y(v)), s.color)
            drawing = true
        }
        drawPath(path, s.color, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

/** Each value as a share of the way from [from] (a stub) up to the largest. */
internal fun List<Double>.shares(from: Double): List<Float> {
    val most = maxOrNull() ?: return emptyList()
    return map { v -> if (most > from) ((v - from) / (most - from)).coerceIn(0.0, 1.0).toFloat() else 0f }
}

/** Whether a chart has grown in yet. */
private class Grown {
    var yes = false
}

/**
 * Bar heights, 0 to 1 of the tallest, read as they are drawn. They grow from nothing one after another as the page
 * comes up, and move from where they are when the values change; bars of a new count grow anew.
 */
@Composable
private fun movingShares(shares: List<Float>): List<Animatable<Float, AnimationVector1D>> {
    val appear = LocalAppearDelay.current
    val grown = remember { Grown() }
    val bars = remember(shares.size) { shares.map { Animatable(if (appear == null && !grown.yes) it else 0f) } }
    LaunchedEffect(bars, shares) {
        val wait = if (grown.yes) 0 else (appear ?: 0) + FitMotion.INSIDE_MS
        grown.yes = true
        val step = minOf(40, 480 / maxOf(1, shares.size))
        shares.forEachIndexed { i, v ->
            launch { bars[i].animateTo(v, tween(FitMotion.DRAW_MS - 150, wait + i * step, FitMotion.Ease)) }
        }
    }
    return bars
}

/** A dot with a ring of the page's colour, so it stands off the line it sits on. */
private fun DrawScope.dot(at: Offset, color: Color) {
    drawCircle(FitColors.Ground, radius = 7.dp.toPx(), center = at)
    drawCircle(color, radius = 4.5.dp.toPx(), center = at)
}

private fun indexAt(x: Float, width: Float, count: Int): Int = ((x / width) * count).toInt().coerceIn(0, count - 1)

private fun pointAt(x: Float, width: Float, count: Int): Int =
    if (count <= 1) 0 else ((x / width) * (count - 1) + 0.5f).toInt().coerceIn(0, count - 1)
