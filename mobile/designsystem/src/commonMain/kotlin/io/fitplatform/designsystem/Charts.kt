package io.fitplatform.designsystem

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow

/**
 * Series colors for charts, in a fixed order: the first series always gets the first color. Checked with the
 * palette validator against the card surface of each mode (lightness band, chroma, color-vision separation,
 * contrast); two hues, since no chart here has more series.
 */
object FitChartColors {
    val Light = listOf(Color(0xFF3D6B00), Color(0xFF0084A8))
    val Dark = listOf(Color(0xFF86AD12), Color(0xFF1A9CBD))
}

/** The series colors for the current theme, whichever mode the app was set to. */
@Composable
fun chartColors(): List<Color> = if (MaterialTheme.colorScheme.surface.luminance() < 0.5f) FitChartColors.Dark else FitChartColors.Light

/**
 * Round axis ticks from [min] to at least [max]: 1, 2 or 5 times a power of ten apart, about [count] steps.
 * With [min] 0 the axis starts at 0.
 */
fun niceTicks(min: Double, max: Double, count: Int = 3): List<Double> {
    // A flat series gets a narrow axis around its value; nothing at all, an axis from 0.
    val span = when {
        max > min -> max - min
        max != 0.0 -> kotlin.math.abs(max) * 0.05
        else -> 1.0
    }
    val raw = span / count
    val magnitude = 10.0.pow(floor(log10(raw)))
    val step = listOf(1.0, 2.0, 5.0, 10.0).map { it * magnitude }.first { it >= raw }
    val start = floor(min / step) * step
    val end = max(ceil(max / step) * step, start + step)
    return generateSequence(start) { it + step }.takeWhile { it <= end + step / 1000 }.toList()
}

/**
 * Bars, one per period, anchored to a zero baseline with rounded tops. Tap or drag across to pick one: the screen
 * says what the picked bar is. For screen readers each bar is an element that reads [barDescription], which
 * should say all that picking it would, so the elements aren't tappable: twelve weeks across a phone leaves each
 * one half the 48dp a tap target needs.
 *
 * [outlinedLast] draws the last bar as an outline: a period still in progress.
 */
@Composable
fun FitBarChart(
    values: List<Double>,
    selected: Int,
    onSelect: (Int) -> Unit,
    barDescription: @Composable (Int) -> String,
    tickLabel: @Composable (Double) -> String,
    xLabels: Map<Int, String>,
    modifier: Modifier = Modifier,
    outlinedLast: Boolean = false,
    height: Dp = 168.dp,
) {
    val color = chartColors().first()
    val grid = MaterialTheme.colorScheme.outlineVariant
    val ink = MaterialTheme.colorScheme.onSurfaceVariant
    val highlight = MaterialTheme.colorScheme.surfaceVariant
    val textStyle = MaterialTheme.typography.labelSmall.copy(color = ink)
    val measurer = rememberTextMeasurer()
    val ticks = remember(values) { niceTicks(0.0, values.maxOrNull() ?: 0.0) }
    val tickLabels = ticks.map { tickLabel(it) }
    val descriptions = values.indices.map { barDescription(it) }
    val gutter = gutterWidth(measurer, tickLabels, textStyle)
    val labelsHeight = 18.dp

    Box(modifier.fillMaxWidth().height(height)) {
        Canvas(
            Modifier.fillMaxSize()
                .pointerInput(values.size) { detectTapGestures { onSelect(indexAt(it.x, gutter.toPx(), size.width.toFloat(), values.size)) } }
                .pointerInput(values.size) {
                    detectHorizontalDragGestures { change, _ -> onSelect(indexAt(change.position.x, gutter.toPx(), size.width.toFloat(), values.size)) }
                },
        ) {
            val left = gutter.toPx()
            val bottom = size.height - labelsHeight.toPx()
            val top = 6.dp.toPx()
            val yMax = ticks.last()
            fun y(v: Double) = bottom - ((v / yMax) * (bottom - top)).toFloat()
            drawGrid(ticks, tickLabels, ::y, left, measurer, textStyle, grid)

            val slot = (size.width - left) / values.size
            val gap = max(2.dp.toPx(), slot * 0.25f)
            val width = max(1f, slot - gap)
            val radius = minOf(4.dp.toPx(), width / 2)
            drawRect(highlight, Offset(left + slot * selected, top), Size(slot, bottom - top))
            values.forEachIndexed { i, v ->
                if (v <= 0) return@forEachIndexed
                val x = left + slot * i + gap / 2
                val path = topRounded(x, y(v), width, bottom, radius)
                if (outlinedLast && i == values.lastIndex) {
                    drawPath(path, color, style = Stroke(1.5.dp.toPx()))
                } else {
                    drawPath(path, color)
                }
            }
            xLabels.forEach { (i, label) ->
                val laid = measurer.measure(label, textStyle)
                val cx = left + slot * (i + 0.5f) - laid.size.width / 2f
                drawText(laid, topLeft = Offset(cx.coerceIn(left, size.width - laid.size.width), bottom + 3.dp.toPx()))
            }
        }
        // One element per bar for screen readers, over the plot; only read, never tapped (see above).
        Row(Modifier.fillMaxSize().padding(start = gutter, bottom = labelsHeight)) {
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

/** One line of a [FitLineChart]: a value per x, null where there is none. */
class ChartSeries(val name: String, val values: List<Double?>, val color: Color, val dashed: Boolean = false)

/**
 * Lines over a shared x (days or weeks), on one axis. Tap or drag to pick an x: a crosshair and markers show it,
 * and the screen says the values. A point with no neighbours is drawn as a marker. For screen readers the chart is
 * one element described by [description]; the screen gives the picked values as text.
 */
@Composable
fun FitLineChart(
    series: List<ChartSeries>,
    selected: Int?,
    onSelect: (Int) -> Unit,
    tickLabel: @Composable (Double) -> String,
    xLabels: Map<Int, String>,
    description: String,
    modifier: Modifier = Modifier,
    zeroBased: Boolean = true,
    height: Dp = 168.dp,
) {
    val grid = MaterialTheme.colorScheme.outlineVariant
    val ink = MaterialTheme.colorScheme.onSurfaceVariant
    val surface = MaterialTheme.colorScheme.surfaceContainer
    val textStyle = MaterialTheme.typography.labelSmall.copy(color = ink)
    val measurer = rememberTextMeasurer()
    val count = series.maxOfOrNull { it.values.size } ?: 0
    val all = series.flatMap { s -> s.values.filterNotNull() }
    val ticks = remember(series) {
        if (zeroBased) niceTicks(minOf(0.0, all.minOrNull() ?: 0.0), all.maxOrNull() ?: 0.0)
        else niceTicks(all.minOrNull() ?: 0.0, all.maxOrNull() ?: 0.0)
    }
    val tickLabels = ticks.map { tickLabel(it) }
    val gutter = gutterWidth(measurer, tickLabels, textStyle)
    val labelsHeight = 18.dp
    val density = LocalDensity.current

    Canvas(
        modifier.fillMaxWidth().height(height)
            .semantics { contentDescription = description }
            .pointerInput(count) { detectTapGestures { onSelect(pointAt(it.x, gutter.toPx(), size.width.toFloat(), count)) } }
            .pointerInput(count) {
                detectHorizontalDragGestures { change, _ -> onSelect(pointAt(change.position.x, gutter.toPx(), size.width.toFloat(), count)) }
            },
    ) {
        if (count == 0) return@Canvas
        val left = gutter.toPx()
        val right = size.width - 6.dp.toPx()
        val bottom = size.height - labelsHeight.toPx()
        val top = 6.dp.toPx()
        val lo = ticks.first()
        val hi = ticks.last()
        fun y(v: Double) = bottom - (((v - lo) / (hi - lo)) * (bottom - top)).toFloat()
        fun x(i: Int) = if (count == 1) (left + right) / 2 else left + (right - left) * i / (count - 1)
        drawGrid(ticks, tickLabels, ::y, left, measurer, textStyle, grid)

        selected?.let { drawLine(ink, Offset(x(it), top), Offset(x(it), bottom), strokeWidth = 1.dp.toPx()) }
        val stroke = with(density) { 2.dp.toPx() }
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
                if (alone) marker(Offset(x(i), y(v)), s.color, surface)
                drawing = true
            }
            drawPath(
                path,
                s.color,
                style = Stroke(
                    width = stroke,
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                    pathEffect = if (s.dashed) PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx())) else null,
                ),
            )
            selected?.let { i -> s.values.getOrNull(i)?.let { v -> marker(Offset(x(i), y(v)), s.color, surface) } }
        }
        xLabels.forEach { (i, label) ->
            val laid = measurer.measure(label, textStyle)
            val cx = x(i) - laid.size.width / 2f
            drawText(laid, topLeft = Offset(cx.coerceIn(left, size.width - laid.size.width), bottom + 3.dp.toPx()))
        }
    }
}

@Composable
private fun gutterWidth(measurer: TextMeasurer, labels: List<String>, style: TextStyle): Dp {
    val density = LocalDensity.current
    val widest = labels.maxOfOrNull { measurer.measure(it, style).size.width } ?: 0
    return with(density) { widest.toDp() } + 8.dp
}

/** Grid lines at [ticks], each labelled with its entry in [labels]. */
private fun DrawScope.drawGrid(
    ticks: List<Double>,
    labels: List<String>,
    y: (Double) -> Float,
    left: Float,
    measurer: TextMeasurer,
    style: TextStyle,
    grid: Color,
) {
    ticks.forEachIndexed { i, t ->
        val ty = y(t)
        drawLine(grid, Offset(left, ty), Offset(size.width, ty), strokeWidth = 1f)
        val laid = measurer.measure(labels[i], style)
        drawText(laid, topLeft = Offset(left - 8.dp.toPx() - laid.size.width, ty - laid.size.height / 2f))
    }
}

/** A marker of at least 8 dp with a 2 dp ring of the surface, so it stands off the line it sits on. */
private fun DrawScope.marker(at: Offset, color: Color, surface: Color) {
    drawCircle(surface, radius = 6.dp.toPx(), center = at)
    drawCircle(color, radius = 4.dp.toPx(), center = at)
}

/** A bar from [bottom] up to [top] whose top corners are rounded and bottom corners square. */
private fun topRounded(x: Float, top: Float, width: Float, bottom: Float, radius: Float): Path {
    val r = minOf(radius, (bottom - top) / 2)
    return Path().apply {
        addRoundRect(
            RoundRect(
                left = x, top = top, right = x + width, bottom = bottom,
                topLeftCornerRadius = CornerRadius(r), topRightCornerRadius = CornerRadius(r),
                bottomRightCornerRadius = CornerRadius.Zero, bottomLeftCornerRadius = CornerRadius.Zero,
            ),
        )
    }
}

private fun indexAt(x: Float, left: Float, width: Float, count: Int): Int =
    (((x - left) / (width - left)) * count).toInt().coerceIn(0, count - 1)

private fun pointAt(x: Float, left: Float, width: Float, count: Int): Int =
    if (count <= 1) 0 else ((((x - left) / (width - left)) * (count - 1)) + 0.5f).toInt().coerceIn(0, count - 1)
