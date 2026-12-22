package io.fitplatform.shared.activities

import io.fitplatform.contracts.api.activity.CadenceUnit
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.activity.StreamMetric
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.designsystem.FitTone
import io.fitplatform.domain.ActivityStreams
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.metric_cadence
import io.fitplatform.shared.resources.metric_elevation
import io.fitplatform.shared.resources.metric_heart_rate
import io.fitplatform.shared.resources.metric_pace
import io.fitplatform.shared.resources.metric_power
import io.fitplatform.shared.resources.metric_speed
import io.fitplatform.shared.resources.value_rpm
import io.fitplatform.shared.resources.value_spm
import io.fitplatform.shared.UiText
import io.fitplatform.shared.uiText
import kotlin.math.roundToLong
import org.jetbrains.compose.resources.StringResource

/** What the charts are drawn against. Distance when every sample has one, otherwise time. */
enum class XAxis { DISTANCE, TIME }

enum class ChartMetric(val title: StringResource, val tone: FitTone) {
    PACE(Res.string.metric_pace, FitTone.RUN),
    SPEED(Res.string.metric_speed, FitTone.RUN),
    HEART_RATE(Res.string.metric_heart_rate, FitTone.NIGHT),
    ELEVATION(Res.string.metric_elevation, FitTone.DAY),
    CADENCE(Res.string.metric_cadence, FitTone.RUN),
    POWER(Res.string.metric_power, FitTone.RUN),
}

/**
 * One chart: samples on the shared x axis and the y range to draw. [ys] keeps the recording's gaps as null.
 * Pace is plotted as speed (faster is higher) and only labelled as pace, so stops don't stretch the scale.
 */
class ChartSeries(
    val metric: ChartMetric,
    val ys: List<Double?>,
    val yMin: Double,
    val yMax: Double,
)

/** Every chart of one activity, aligned sample by sample, so one cursor index reads them all. */
class ChartData(
    val xAxis: XAxis,
    val xs: List<Double>,
    /** Seconds from the start, per sample. */
    val time: List<Double?>,
    /** Meters from the start, per sample; null without distance. */
    val distance: List<Double?>?,
    val series: List<ChartSeries>,
    val cadenceUnit: CadenceUnit?,
    /** (lat, lng) per sample, null where there was no fix; empty without GPS. */
    val route: List<Pair<Double, Double>?>,
) {
    val size: Int get() = xs.size

    /** The sample nearest to [x] on the x axis. */
    fun indexAt(x: Double): Int {
        var lo = 0
        var hi = xs.lastIndex
        while (lo < hi) {
            val mid = (lo + hi) / 2
            if (xs[mid] < x) lo = mid + 1 else hi = mid
        }
        return if (lo > 0 && x - xs[lo - 1] < xs[lo] - x) lo - 1 else lo
    }

    /** The sample at [fraction] (0..1) of the chart's width. */
    fun indexAtFraction(fraction: Double): Int = indexAt(xs.first() + fraction.coerceIn(0.0, 1.0) * (xs.last() - xs.first()))

    /** Where each [length] meters were done, for the map; every second, fifth, … one when there are too many to read. */
    fun distanceMarks(length: Double): List<RouteMark> {
        val along = distance ?: return emptyList()
        if (route.isEmpty()) return emptyList()
        val most = along.lastOrNull { it != null } ?: return emptyList()
        val every = listOf(1, 2, 5, 10, 20, 50, 100, 200).first { most / (length * it) < 13 || it == 200 }
        return generateSequence(every) { it + every }.takeWhile { it * length <= most }.mapNotNull { n ->
            val i = along.indexOfFirst { it != null && it >= n * length }
            (i..minOf(i + 10, route.lastIndex)).firstNotNullOfOrNull { route[it] }?.let { RouteMark("$n", it) }
        }.toList()
    }

    /** Where sample [index] sits across the chart's width, 0..1. */
    fun fractionOf(index: Int): Double {
        val span = xs.last() - xs.first()
        return if (span <= 0) 0.0 else (xs[index] - xs.first()) / span
    }
}

object Charts {

    /** Slower than 20 min/km is standing around, not a pace: the pace chart's floor. */
    private const val PACE_FLOOR_MPS = 1000.0 / (20 * 60)

    /**
     * Turns the server's aligned streams into charts, in a fixed order. A metric gets a chart only when it has
     * at least two recorded samples; nothing is interpolated. Returns null without a time stream.
     */
    fun build(streams: ActivityStreams, sport: Sport): ChartData? {
        val time = streams[StreamMetric.TIME_OFFSET] ?: return null
        if (time.size < 2 || time.any { it == null }) return null
        val distance = streams[StreamMetric.DISTANCE]?.takeIf { it.size == time.size }
        val byDistance = distance != null && distance.none { it == null } && distance.last()!! > distance.first()!!
        val xs = (distance.takeIf { byDistance } ?: time).map { it!! }

        val series = buildList {
            streams[StreamMetric.SPEED]?.let { speed ->
                if (ActivityFormat.usesPace(sport)) {
                    series(ChartMetric.PACE, speed, minSpan = 0.3, floor = PACE_FLOOR_MPS)?.let(::add)
                } else {
                    series(ChartMetric.SPEED, speed, minSpan = 1.0, floor = 0.0)?.let(::add)
                }
            }
            streams[StreamMetric.HR]?.let { series(ChartMetric.HEART_RATE, it, minSpan = 10.0)?.let(::add) }
            streams[StreamMetric.ALTITUDE]?.let { series(ChartMetric.ELEVATION, it, minSpan = 10.0)?.let(::add) }
            streams[StreamMetric.CADENCE]?.let { series(ChartMetric.CADENCE, it, minSpan = 10.0)?.let(::add) }
            streams[StreamMetric.POWER]?.let { series(ChartMetric.POWER, it, minSpan = 20.0)?.let(::add) }
        }.filter { it.ys.size == xs.size }

        val lat = streams[StreamMetric.LAT]
        val lng = streams[StreamMetric.LNG]
        val route = if (lat != null && lng != null && lat.size == xs.size && lng.size == xs.size) {
            lat.indices.map { i -> val a = lat[i]; val b = lng[i]; if (a != null && b != null) a to b else null }
                .takeIf { points -> points.count { it != null } >= 2 } ?: emptyList()
        } else {
            emptyList()
        }

        return ChartData(
            xAxis = if (byDistance) XAxis.DISTANCE else XAxis.TIME,
            xs = xs,
            time = time,
            distance = distance,
            series = series,
            cadenceUnit = streams.cadenceUnit,
            route = route,
        )
    }

    /**
     * The y range spans the recorded values, at least [minSpan] wide so a flat line stays flat instead of
     * magnifying sensor noise, with a little headroom. Values below [floor] are drawn at the floor.
     */
    private fun series(metric: ChartMetric, ys: List<Double?>, minSpan: Double, floor: Double? = null): ChartSeries? {
        val values = ys.filterNotNull()
        if (values.size < 2) return null
        var lo = values.min().let { if (floor != null) maxOf(it, floor) else it }
        var hi = maxOf(values.max(), lo)
        if (hi - lo < minSpan) {
            val mid = (hi + lo) / 2
            lo = mid - minSpan / 2
            hi = mid + minSpan / 2
            if (floor != null && lo < floor) { hi += floor - lo; lo = floor }
        }
        val pad = (hi - lo) * 0.08
        val yMin = if (floor != null) maxOf(floor, lo - pad) else lo - pad
        return ChartSeries(metric, ys, yMin, hi + pad)
    }

    /** The value as the chart's readout shows it, in the user's units; null for a gap. */
    fun format(metric: ChartMetric, value: Double?, units: UnitSystem, cadenceUnit: CadenceUnit?): UiText? {
        if (value == null) return null
        return when (metric) {
            ChartMetric.PACE -> ActivityFormat.pace(value, units)
            ChartMetric.SPEED -> ActivityFormat.speed(value, units)
            ChartMetric.HEART_RATE -> ActivityFormat.bpm(value.roundToLong())
            ChartMetric.ELEVATION -> ActivityFormat.elevation(value, units)
            ChartMetric.CADENCE ->
                uiText(if (cadenceUnit == CadenceUnit.RPM) Res.string.value_rpm else Res.string.value_spm, value.roundToLong().toString())
            ChartMetric.POWER -> ActivityFormat.watts(value.roundToLong())
        }
    }

    /** "2.45 km" or "12:03", for the cursor. */
    fun formatX(axis: XAxis, x: Double, units: UnitSystem): UiText =
        if (axis == XAxis.DISTANCE) ActivityFormat.distance(x, units)!! else UiText.Plain(ActivityFormat.duration(x)!!)

    /** "2.5 km" or "12:03", for the axis under the charts. */
    fun formatAxis(axis: XAxis, x: Double, units: UnitSystem): UiText =
        if (axis == XAxis.DISTANCE) ActivityFormat.distanceShort(x, units) else UiText.Plain(ActivityFormat.duration(x)!!)
}
