package io.fitplatform.shared.activities

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.designsystem.FitColors
import io.fitplatform.domain.ActivityDetail
import io.fitplatform.domain.ActivitySummary
import io.fitplatform.shared.UiText
import io.fitplatform.shared.calendar.TrainingFormat
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.charts_description
import io.fitplatform.shared.resources.charts_no_data
import io.fitplatform.shared.resources.detail_average
import io.fitplatform.shared.resources.detail_down
import io.fitplatform.shared.resources.detail_fastest
import io.fitplatform.shared.resources.detail_highest
import io.fitplatform.shared.resources.detail_lowest
import io.fitplatform.shared.resources.detail_up
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt

/**
 * One measurement through the activity: a white line over a faint ground, gaps left as gaps. Sliding along it moves
 * one cursor through every chart and the map; its value there is at the end of the title, its extremes are below.
 */
@Composable
internal fun MetricChart(
    charts: ChartData,
    series: ChartSeries,
    summary: ActivitySummary,
    detail: ActivityDetail?,
    units: UnitSystem,
    cursor: () -> Int?,
    onCursor: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val (left, right) = notes(series, summary, detail, units, charts)

    Column(modifier.fillMaxWidth().padding(bottom = 22.dp)) {
        Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(series.metric.title), Modifier.weight(1f).alignByBaseline(), style = MaterialTheme.typography.bodyLarge, color = FitColors.Muted)
            Readout(charts, series, units, cursor, Modifier.alignByBaseline())
        }
        Box(Modifier.fillMaxWidth().height(96.dp)) {
            Spacer(
                Modifier.fillMaxSize().keptAsPicture().drawWithCache {
                    val shape = SeriesShape(series, size.height, { charts.xOf(it, size) }, { series.yOf(it, EDGE.toPx(), size.height - EDGE.toPx()) })
                    onDrawBehind { draw(shape, FitColors.White, 2.dp, FitColors.Top) }
                },
            )
            CursorLine(charts, series, units, cursor, onCursor)
        }
        Row(Modifier.fillMaxWidth().padding(top = 5.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(left.orEmpty(), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = FitColors.Muted)
            Text(right.orEmpty(), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = FitColors.Muted, textAlign = TextAlign.End)
        }
    }
}

/** The room over and under a chart's line. */
private val EDGE = 4.dp

/** The value at the cursor in words; null without a cursor. */
@Composable
private fun valueAt(cursor: Int?, charts: ChartData, series: ChartSeries, units: UnitSystem): String? =
    if (cursor == null) null else Charts.format(series.metric, series.ys[cursor], units, charts.cadenceUnit)?.resolve() ?: stringResource(Res.string.charts_no_data)

@Composable
private fun Readout(charts: ChartData, series: ChartSeries, units: UnitSystem, cursor: () -> Int?, modifier: Modifier) {
    valueAt(cursor(), charts, series, units)?.let { Text(it, modifier, style = MaterialTheme.typography.titleLarge) }
}

/** What moves over a chart, in a layer of its own, so the line under it isn't drawn again with every step of a finger. */
@Composable
private fun CursorLine(charts: ChartData, series: ChartSeries, units: UnitSystem, cursor: () -> Int?, onCursor: (Int) -> Unit) {
    fun format(v: Double?) = Charts.format(series.metric, v, units, charts.cadenceUnit)
    val at = cursor()
    val description = stringResource(
        Res.string.charts_description, stringResource(series.metric.title),
        format(series.yMin)?.resolve().orEmpty(), format(series.yMax)?.resolve().orEmpty(), valueAt(at, charts, series, units).orEmpty(),
    ).trimEnd()
    Canvas(Modifier.fillMaxSize().semantics { contentDescription = description }.slide(charts, onCursor).graphicsLayer { }) {
        if (at == null) return@Canvas
        val x = charts.xOf(at, size)
        drawLine(FitColors.Accent, Offset(x, 0f), Offset(x, size.height), 2.dp.toPx())
        series.ys[at]?.let { v ->
            val y = series.yOf(v, EDGE.toPx(), size.height - EDGE.toPx())
            drawCircle(FitColors.Ground, 8.dp.toPx(), Offset(x, y))
            drawCircle(FitColors.Accent, 5.dp.toPx(), Offset(x, y))
        }
    }
}

/** What stands under a chart's two ends: the activity's own figures, as the watch recorded them where it did. */
@Composable
private fun notes(series: ChartSeries, s: ActivitySummary, d: ActivityDetail?, units: UnitSystem, charts: ChartData): Pair<String?, String?> {
    @Composable
    fun say(words: StringResource, value: UiText?) = value?.let { stringResource(words, it.resolve()) }
    fun format(v: Double?) = Charts.format(series.metric, v, units, charts.cadenceUnit)
    val values = series.ys.filterNotNull()
    return when (series.metric) {
        ChartMetric.PACE -> say(Res.string.detail_average, format(s.avgSpeedMps)) to say(Res.string.detail_fastest, format(d?.maxSpeedMps ?: values.max()))
        ChartMetric.SPEED -> say(Res.string.detail_average, format(s.avgSpeedMps)) to say(Res.string.detail_highest, format(d?.maxSpeedMps ?: values.max()))
        ChartMetric.HEART_RATE -> say(Res.string.detail_lowest, format(values.min())) to say(Res.string.detail_highest, format(d?.maxHr?.toDouble() ?: values.max()))
        ChartMetric.ELEVATION -> {
            val up = say(Res.string.detail_up, ActivityFormat.elevation(s.totalAscentM, units))
            val down = say(Res.string.detail_down, ActivityFormat.elevation(d?.totalDescentM, units))
            if (up == null && down == null) {
                say(Res.string.detail_lowest, format(values.min())) to say(Res.string.detail_highest, format(values.max()))
            } else {
                up to down
            }
        }
        ChartMetric.CADENCE -> say(Res.string.detail_average, format(d?.avgCadence)) to say(Res.string.detail_highest, format(d?.maxCadence ?: values.max()))
        ChartMetric.POWER -> say(Res.string.detail_average, format(d?.avgPower?.toDouble())) to say(Res.string.detail_highest, format(d?.maxPower?.toDouble() ?: values.max()))
    }
}

/** The top of an activity without a map: its heart rate in orange, with the highest, or the moment picked, marked. */
@Composable
internal fun HeartRateTop(
    charts: ChartData,
    series: ChartSeries,
    units: UnitSystem,
    cursor: () -> Int?,
    onCursor: (Int) -> Unit,
    top: Dp,
    bottom: Dp,
    modifier: Modifier = Modifier,
) {
    val ticks = listOf(0.25, 0.5, 0.75).associateWith { at ->
        val x = charts.xs.first() + at * (charts.xs.last() - charts.xs.first())
        (if (charts.xAxis == XAxis.TIME) TrainingFormat.hoursMinutes(x.roundToInt()) else Charts.formatAxis(charts.xAxis, x, units)).resolve()
    }
    val measurer = rememberTextMeasurer()
    val tickStyle = MaterialTheme.typography.bodyMedium.copy(color = FitColors.Muted)
    Box(modifier.fillMaxSize()) {
        Spacer(
            Modifier.fillMaxSize().keptAsPicture().drawWithCache {
                val shape = SeriesShape(series, size.height, { charts.xOf(it, size) }, { series.yOf(it, (top + 34.dp).toPx(), size.height - (bottom + 46.dp).toPx()) })
                onDrawBehind {
                    draw(shape, FitColors.Accent, 3.5.dp, FitColors.Raised)
                    ticks.forEach { (at, text) -> middled(measurer, text, tickStyle, (at * size.width).toFloat(), size.height - (bottom + 28.dp).toPx()) }
                }
            },
        )
        HeartRateMark(charts, series, units, cursor, onCursor, top, bottom)
    }
}

@Composable
private fun HeartRateMark(charts: ChartData, series: ChartSeries, units: UnitSystem, cursor: () -> Int?, onCursor: (Int) -> Unit, top: Dp, bottom: Dp) {
    fun format(v: Double?) = Charts.format(series.metric, v, units, null)
    val highest = remember(series) { series.ys.indices.maxBy { series.ys[it] ?: Double.NEGATIVE_INFINITY } }
    val marked = cursor()?.takeIf { series.ys[it] != null } ?: highest
    val words = format(series.ys[marked])?.resolve().orEmpty()
    val description = stringResource(
        Res.string.charts_description, stringResource(series.metric.title),
        format(series.yMin)?.resolve().orEmpty(), format(series.yMax)?.resolve().orEmpty(), words,
    )
    val measurer = rememberTextMeasurer()
    val valueStyle = MaterialTheme.typography.titleMedium.copy(color = FitColors.White)
    Canvas(Modifier.fillMaxSize().semantics { contentDescription = description }.slide(charts, onCursor).graphicsLayer { }) {
        val at = Offset(charts.xOf(marked, size), series.yOf(series.ys[marked]!!, (top + 34.dp).toPx(), size.height - (bottom + 46.dp).toPx()))
        drawCircle(FitColors.Top, 9.dp.toPx(), at)
        drawCircle(FitColors.White, 6.dp.toPx(), at)
        middled(measurer, words, valueStyle, at.x, at.y - 34.dp.toPx())
    }
}

/** [text] centred on [x] as far as the edges allow, from [y] down. */
private fun DrawScope.middled(measurer: TextMeasurer, text: String, style: TextStyle, x: Float, y: Float) {
    val laid = measurer.measure(text, style)
    val edge = 16.dp.toPx()
    drawText(laid, topLeft = Offset((x - laid.size.width / 2f).coerceIn(edge, maxOf(edge, size.width - laid.size.width - edge)), y))
}

private fun ChartData.xOf(index: Int, size: Size): Float = (fractionOf(index) * size.width).toFloat()

private fun ChartSeries.yOf(v: Double, top: Float, bottom: Float): Float =
    (bottom - (v.coerceIn(yMin, yMax) - yMin) / (yMax - yMin) * (bottom - top)).toFloat()

/** Tap or slide across to pick a moment; sliding up and down still scrolls the page. */
@Composable
private fun Modifier.slide(charts: ChartData, onCursor: (Int) -> Unit): Modifier {
    val pick by rememberUpdatedState(onCursor)
    return pointerInput(charts) { detectTapGestures { o -> pick(charts.indexAtFraction(o.x / size.width.toDouble())) } }
        .pointerInput(charts) {
            detectHorizontalDragGestures(onDragStart = { o -> pick(charts.indexAtFraction(o.x / size.width.toDouble())) }) { change, _ ->
                change.consume()
                pick(charts.indexAtFraction(change.position.x / size.width.toDouble()))
            }
        }
}

/** A line, broken where nothing was recorded, and the ground under it, worked out once for a size. */
private class SeriesShape(series: ChartSeries, height: Float, x: (Int) -> Float, y: (Double) -> Float) {
    val line = Path()
    val under = Path()

    init {
        var from = -1f
        var last = 0f
        fun close() {
            if (from >= 0) {
                under.lineTo(last, height)
                under.lineTo(from, height)
                under.close()
            }
            from = -1f
        }
        series.ys.forEachIndexed { i, v ->
            if (v == null) return@forEachIndexed close()
            val px = x(i)
            val py = y(v)
            if (from < 0) {
                line.moveTo(px, py)
                under.moveTo(px, height)
                from = px
            } else {
                line.lineTo(px, py)
            }
            under.lineTo(px, py)
            last = px
        }
        close()
    }
}

private fun DrawScope.draw(shape: SeriesShape, color: Color, width: Dp, ground: Color) {
    drawPath(shape.under, ground)
    drawPath(shape.line, color, style = Stroke(width.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
}
