package io.fitplatform.shared.activities

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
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
    cursor: Int?,
    onCursor: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val title = stringResource(series.metric.title)
    fun format(v: Double?) = Charts.format(series.metric, v, units, charts.cadenceUnit)
    val readout = if (cursor == null) null else format(series.ys[cursor])?.resolve() ?: stringResource(Res.string.charts_no_data)
    val low = format(series.yMin)?.resolve().orEmpty()
    val high = format(series.yMax)?.resolve().orEmpty()
    val description = stringResource(Res.string.charts_description, title, low, high, readout.orEmpty()).trimEnd()
    val (left, right) = notes(series, summary, detail, units, charts)

    Column(modifier.fillMaxWidth().padding(bottom = 22.dp)) {
        Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, Modifier.weight(1f).alignByBaseline(), style = MaterialTheme.typography.bodyLarge, color = FitColors.Muted)
            if (readout != null) Text(readout, Modifier.alignByBaseline(), style = MaterialTheme.typography.titleLarge)
        }
        Canvas(Modifier.fillMaxWidth().height(96.dp).semantics { contentDescription = description }.slide(charts, onCursor)) {
            fun x(i: Int) = (charts.fractionOf(i) * size.width).toFloat()
            fun y(v: Double) = series.yOf(v, 4.dp.toPx(), size.height - 4.dp.toPx())
            drawSeries(series, ::x, ::y, FitColors.White, 2.dp, FitColors.Top)
            if (cursor != null) {
                drawLine(FitColors.Accent, Offset(x(cursor), 0f), Offset(x(cursor), size.height), 2.dp.toPx())
                series.ys[cursor]?.let { v ->
                    drawCircle(FitColors.Ground, 8.dp.toPx(), Offset(x(cursor), y(v)))
                    drawCircle(FitColors.Accent, 5.dp.toPx(), Offset(x(cursor), y(v)))
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 5.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(left.orEmpty(), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = FitColors.Muted)
            Text(right.orEmpty(), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = FitColors.Muted, textAlign = TextAlign.End)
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
    cursor: Int?,
    onCursor: (Int) -> Unit,
    top: Dp,
    bottom: Dp,
    modifier: Modifier = Modifier,
) {
    val highest = remember(series) { series.ys.indices.maxBy { series.ys[it] ?: Double.NEGATIVE_INFINITY } }
    val marked = cursor?.takeIf { series.ys[it] != null } ?: highest
    val words = Charts.format(series.metric, series.ys[marked], units, null)?.resolve().orEmpty()
    val low = Charts.format(series.metric, series.yMin, units, null)?.resolve().orEmpty()
    val high = Charts.format(series.metric, series.yMax, units, null)?.resolve().orEmpty()
    val description = stringResource(Res.string.charts_description, stringResource(series.metric.title), low, high, words)
    val ticks = listOf(0.25, 0.5, 0.75).associateWith { at ->
        val x = charts.xs.first() + at * (charts.xs.last() - charts.xs.first())
        (if (charts.xAxis == XAxis.TIME) TrainingFormat.hoursMinutes(x.roundToInt()) else Charts.formatAxis(charts.xAxis, x, units)).resolve()
    }
    val measurer = rememberTextMeasurer()
    val valueStyle = MaterialTheme.typography.titleMedium.copy(color = FitColors.White)
    val tickStyle = MaterialTheme.typography.bodyMedium.copy(color = FitColors.Muted)
    Canvas(modifier.fillMaxSize().semantics { contentDescription = description }.slide(charts, onCursor)) {
        fun x(i: Int) = (charts.fractionOf(i) * size.width).toFloat()
        fun y(v: Double) = series.yOf(v, (top + 34.dp).toPx(), size.height - (bottom + 46.dp).toPx())
        drawSeries(series, ::x, ::y, FitColors.Accent, 3.5.dp, FitColors.Raised)
        ticks.forEach { (at, text) -> middled(measurer, text, tickStyle, (at * size.width).toFloat(), size.height - (bottom + 28.dp).toPx()) }
        val at = Offset(x(marked), y(series.ys[marked]!!))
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

/** The line, broken where nothing was recorded, over its own faint ground. */
private fun DrawScope.drawSeries(series: ChartSeries, x: (Int) -> Float, y: (Double) -> Float, color: Color, width: Dp, ground: Color) {
    val line = Path()
    val under = Path()
    var from = -1f
    var last = 0f
    fun close() {
        if (from >= 0) {
            under.lineTo(last, size.height)
            under.lineTo(from, size.height)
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
            under.moveTo(px, size.height)
            from = px
        } else {
            line.lineTo(px, py)
        }
        under.lineTo(px, py)
        last = px
    }
    close()
    drawPath(under, ground)
    drawPath(line, color, style = Stroke(width.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
}
