package io.fitplatform.shared.activities

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.designsystem.FitCard
import io.fitplatform.domain.ActivityDetail
import io.fitplatform.domain.ActivitySummary
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.action_clear
import io.fitplatform.shared.resources.charts_after_start
import io.fitplatform.shared.resources.charts_at
import io.fitplatform.shared.resources.charts_avg
import io.fitplatform.shared.resources.charts_description
import io.fitplatform.shared.resources.charts_gain
import io.fitplatform.shared.resources.charts_hint
import io.fitplatform.shared.resources.charts_no_data
import io.fitplatform.shared.resources.charts_title
import io.fitplatform.shared.resources.route_shape
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import org.jetbrains.compose.resources.stringResource

private val AxisLabelWidth = 68.dp

/**
 * Pace, heart rate, elevation, cadence and power, one small chart each on the same x axis (no shared y axis).
 * Touching any chart moves one cursor across all of them and the route; the readouts show the values there.
 */
@Composable
fun ChartsCard(
    charts: ChartData,
    summary: ActivitySummary,
    detail: ActivityDetail?,
    units: UnitSystem,
    cursor: Int?,
    onCursor: (Int?) -> Unit,
) {
    FitCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                if (cursor == null) {
                    Text(stringResource(Res.string.charts_title), style = MaterialTheme.typography.titleMedium)
                    Text(
                        stringResource(Res.string.charts_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Text(stringResource(Res.string.charts_at, cursorPlace(charts, cursor, units)), style = MaterialTheme.typography.titleMedium)
                    Text(
                        cursorTime(charts, cursor, units),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (cursor != null) TextButton(onClick = { onCursor(null) }) { Text(stringResource(Res.string.action_clear)) }
        }
        charts.series.forEach { series ->
            Spacer(Modifier.height(16.dp))
            val readout = if (cursor != null) {
                Charts.format(series.metric, series.ys[cursor], units, charts.cadenceUnit) ?: stringResource(Res.string.charts_no_data)
            } else {
                overall(series.metric, summary, detail, units, charts)
            }
            SeriesChart(charts, series, readout, units, cursor, onCursor)
        }
        Row(Modifier.fillMaxWidth().padding(end = AxisLabelWidth, top = 4.dp)) {
            val axis = { i: Int ->
                if (charts.xAxis == XAxis.DISTANCE) ActivityFormat.distanceShort(charts.xs[i], units) else ActivityFormat.duration(charts.xs[i])!!
            }
            AxisText(axis(0), TextAlign.Start, Modifier.weight(1f))
            AxisText(axis(charts.indexAtFraction(0.5)), TextAlign.Center, Modifier.weight(1f))
            AxisText(axis(charts.size - 1), TextAlign.End, Modifier.weight(1f))
        }
    }
}

/** Distance (or time) at the cursor, for the card's title. */
private fun cursorPlace(charts: ChartData, i: Int, units: UnitSystem): String =
    if (charts.xAxis == XAxis.DISTANCE) ActivityFormat.distance(charts.xs[i], units)!! else ActivityFormat.duration(charts.xs[i])!!

@Composable
private fun cursorTime(charts: ChartData, i: Int, units: UnitSystem): String {
    val elapsed = charts.time[i]?.let { stringResource(Res.string.charts_after_start, ActivityFormat.duration(it)!!) }
    val distance = charts.distance?.get(i)?.takeIf { charts.xAxis == XAxis.TIME }?.let { ActivityFormat.distance(it, units) }
    return listOfNotNull(elapsed, distance).joinToString(" · ")
}

/** With no cursor: the whole activity's value, as the watch recorded it. */
@Composable
private fun overall(metric: ChartMetric, s: ActivitySummary, d: ActivityDetail?, units: UnitSystem, charts: ChartData): String? {
    val value = when (metric) {
        ChartMetric.PACE -> ActivityFormat.pace(s.avgSpeedMps, units)
        ChartMetric.SPEED -> ActivityFormat.speed(s.avgSpeedMps, units)
        ChartMetric.HEART_RATE -> s.avgHr?.let { "$it bpm" }
        ChartMetric.ELEVATION -> ActivityFormat.elevation(s.totalAscentM, units)
        ChartMetric.CADENCE -> Charts.format(metric, d?.avgCadence, units, charts.cadenceUnit)
        ChartMetric.POWER -> d?.avgPower?.let { "$it W" }
    } ?: return null
    return stringResource(if (metric == ChartMetric.ELEVATION) Res.string.charts_gain else Res.string.charts_avg, value)
}

@Composable
private fun AxisText(text: String, align: TextAlign, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = align,
        maxLines = 1,
        modifier = modifier,
    )
}

@Composable
private fun SeriesChart(
    charts: ChartData,
    series: ChartSeries,
    readout: String?,
    units: UnitSystem,
    cursor: Int?,
    onCursor: (Int?) -> Unit,
) {
    val setCursor by rememberUpdatedState(onCursor)
    val area = series.metric == ChartMetric.ELEVATION
    val mark = if (area) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary
    val grid = MaterialTheme.colorScheme.outlineVariant
    val cursorLine = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
    val ring = MaterialTheme.colorScheme.surfaceContainer
    val top = Charts.format(series.metric, series.yMax, units, charts.cadenceUnit).orEmpty()
    val bottom = Charts.format(series.metric, series.yMin, units, charts.cadenceUnit).orEmpty()
    val title = stringResource(series.metric.title)
    val description = stringResource(Res.string.charts_description, title, bottom, top, readout.orEmpty()).trimEnd()

    Column {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            readout?.let { Text(it, style = MaterialTheme.typography.titleSmall) }
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth().height(84.dp)) {
            Canvas(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .semantics { contentDescription = description }
                    .pointerInput(charts) {
                        detectTapGestures { o -> setCursor(charts.indexAtFraction(o.x / size.width.toDouble())) }
                    }
                    .pointerInput(charts) {
                        detectHorizontalDragGestures(
                            onDragStart = { o -> setCursor(charts.indexAtFraction(o.x / size.width.toDouble())) },
                        ) { change, _ ->
                            change.consume()
                            setCursor(charts.indexAtFraction(change.position.x / size.width.toDouble()))
                        }
                    },
            ) {
                drawSeries(charts, series, area, mark, grid)
                if (cursor != null) drawCursor(charts, series, cursor, cursorLine, mark, ring)
            }
            Column(
                Modifier.width(AxisLabelWidth).fillMaxHeight().padding(start = 8.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                AxisText(top, TextAlign.Start)
                AxisText(bottom, TextAlign.Start)
            }
        }
    }
}

private fun DrawScope.yOf(series: ChartSeries, v: Double): Float {
    val t = (v.coerceIn(series.yMin, series.yMax) - series.yMin) / (series.yMax - series.yMin)
    return (size.height - t * size.height).toFloat()
}

private fun DrawScope.xOf(charts: ChartData, i: Int): Float = (charts.fractionOf(i) * size.width).toFloat()

/** Solid hairline grid, then the series as a 2 dp line (elevation: a light area under a thin line). Gaps stay gaps. */
private fun DrawScope.drawSeries(charts: ChartData, series: ChartSeries, area: Boolean, mark: Color, grid: Color) {
    val hairline = 1.dp.toPx()
    for (y in listOf(0f, size.height / 2, size.height)) {
        drawLine(grid, Offset(0f, y), Offset(size.width, y), strokeWidth = hairline)
    }
    val line = Path()
    val fill = Path()
    var runStart = -1f
    var lastX = 0f
    fun closeRun() {
        if (runStart >= 0 && area) {
            fill.lineTo(lastX, size.height)
            fill.lineTo(runStart, size.height)
            fill.close()
        }
        runStart = -1f
    }
    series.ys.forEachIndexed { i, v ->
        if (v == null) {
            closeRun()
            return@forEachIndexed
        }
        val x = xOf(charts, i)
        val y = yOf(series, v)
        if (runStart < 0) {
            line.moveTo(x, y)
            if (area) { fill.moveTo(x, size.height); fill.lineTo(x, y) }
            runStart = x
        } else {
            line.lineTo(x, y)
            if (area) fill.lineTo(x, y)
        }
        lastX = x
    }
    closeRun()
    if (area) drawPath(fill, mark.copy(alpha = 0.18f))
    drawPath(
        line,
        mark,
        style = Stroke(width = if (area) 1.5.dp.toPx() else 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
    )
}

private fun DrawScope.drawCursor(charts: ChartData, series: ChartSeries, i: Int, line: Color, mark: Color, ring: Color) {
    val x = xOf(charts, i)
    drawLine(line, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1.dp.toPx())
    val v = series.ys[i] ?: return
    val center = Offset(x, yOf(series, v))
    drawCircle(ring, radius = 6.dp.toPx(), center = center)
    drawCircle(mark, radius = 4.dp.toPx(), center = center)
}

/**
 * The route's shape from the GPS samples (or the simplified list polyline when there are no samples),
 * with start, finish and the chart cursor. Not a map: there are no tiles underneath.
 */
@Composable
fun RouteShape(points: List<Pair<Double, Double>?>, cursor: Int?, modifier: Modifier = Modifier) {
    val fixes = remember(points) { points.filterNotNull() }
    if (fixes.size < 2) return
    val line = MaterialTheme.colorScheme.primary
    val ring = MaterialTheme.colorScheme.surfaceContainer
    val finish = MaterialTheme.colorScheme.onSurface
    val description = stringResource(Res.string.route_shape)
    Canvas(modifier.semantics { contentDescription = description }) {
        // Equirectangular projection: accurate enough across one activity.
        val midLat = (fixes.minOf { it.first } + fixes.maxOf { it.first }) / 2
        val kx = cos(midLat * PI / 180)
        val minX = fixes.minOf { it.second * kx }
        val maxX = fixes.maxOf { it.second * kx }
        val minY = fixes.minOf { it.first }
        val maxY = fixes.maxOf { it.first }
        val pad = 12.dp.toPx()
        val span = max(maxX - minX, maxY - minY).takeIf { it > 0 } ?: return@Canvas
        val scale = minOf(size.width - 2 * pad, size.height - 2 * pad) / span
        val offX = (size.width - (maxX - minX) * scale) / 2
        val offY = (size.height - (maxY - minY) * scale) / 2
        fun at(p: Pair<Double, Double>) = Offset(
            (offX + (p.second * kx - minX) * scale).toFloat(),
            (size.height - offY - (p.first - minY) * scale).toFloat(),
        )
        val path = Path()
        var open = false
        for (p in points) {
            if (p == null) { open = false; continue }
            val o = at(p)
            if (open) path.lineTo(o.x, o.y) else path.moveTo(o.x, o.y)
            open = true
        }
        drawPath(path, line, style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        val start = at(fixes.first())
        val end = at(fixes.last())
        drawCircle(ring, 7.dp.toPx(), end)
        drawCircle(finish, 5.dp.toPx(), end)
        drawCircle(ring, 7.dp.toPx(), start)
        drawCircle(line, 5.dp.toPx(), start)
        cursor?.let { points.getOrNull(it) }?.let { p ->
            val c = at(p)
            drawCircle(ring, 9.dp.toPx(), c)
            drawCircle(finish, 7.dp.toPx(), c)
            drawCircle(line, 4.dp.toPx(), c)
        }
    }
}
