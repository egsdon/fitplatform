package io.fitplatform.backend.activity

import io.fitplatform.contracts.api.activity.EffortType
import io.fitplatform.contracts.api.activity.SplitDto
import io.fitplatform.contracts.api.activity.StreamMetric
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.round
import kotlin.math.roundToInt
import kotlin.math.roundToLong

data class BestEffort(val type: EffortType, val elapsedS: Double, val startOffsetS: Double)

/**
 * Metrics calculated from recorded samples. Inputs are columns from `Samples` (NaN = not recorded).
 * Every function returns null or an empty list when the data it needs is missing: nothing is guessed.
 */
object ActivityMetrics {

    /** A gap between samples longer than this is a pause (timer stopped or signal lost), never moving time. */
    const val MAX_GAP_S = 30.0

    /** Slower than this between two samples counts as standing still. */
    const val MOVING_SPEED_MPS = 0.5

    /** Faster than this over 1 km or more is a GPS error, not running. */
    private const val MAX_RUNNING_SPEED_MPS = 10.0

    private const val MIN_FINAL_SPLIT_M = 10.0

    /**
     * Cumulative moving time at each sample, or null when there is neither distance nor speed data
     * (e.g. strength training), where "moving" has no meaning.
     */
    fun movingTimeline(time: DoubleArray, distance: DoubleArray?, speed: DoubleArray?): DoubleArray? {
        if (distance == null && speed == null) return null
        val out = DoubleArray(time.size)
        for (i in 1 until time.size) {
            val dt = time[i] - time[i - 1]
            var moving = false
            if (dt > 0 && dt <= MAX_GAP_S) {
                val d0 = distance?.get(i - 1) ?: Double.NaN
                val d1 = distance?.get(i) ?: Double.NaN
                val v = when {
                    d0.isFinite() && d1.isFinite() -> (d1 - d0) / dt
                    speed != null && speed[i].isFinite() -> speed[i]
                    else -> Double.NaN
                }
                // No reading for this interval while the timer ran: counted as moving rather than dropped.
                moving = v.isNaN() || v >= MOVING_SPEED_MPS
            }
            out[i] = out[i - 1] + if (moving) dt else 0.0
        }
        return out
    }

    /** Splits of [length] metres (1 km, 1 mile). Needs distance; altitude and HR are optional. */
    fun splits(
        time: DoubleArray,
        moving: DoubleArray?,
        distance: DoubleArray?,
        altitude: DoubleArray?,
        hr: DoubleArray?,
        length: Double,
    ): List<SplitDto> {
        if (distance == null) return emptyList()
        val idx = time.indices.filter { distance[it].isFinite() }
        if (idx.size < 2) return emptyList()
        val d = DoubleArray(idx.size)
        var running = Double.NEGATIVE_INFINITY
        idx.forEachIndexed { k, i -> running = max(running, distance[i]); d[k] = running }
        val t = DoubleArray(idx.size) { time[idx[it]] }
        val mv = DoubleArray(idx.size) { moving?.get(idx[it]) ?: time[idx[it]] }
        val alt = altitude?.let { a -> forwardFilled(DoubleArray(idx.size) { a[idx[it]] }) }

        val start = d[0]
        val total = d.last() - start
        if (total < MIN_FINAL_SPLIT_M) return emptyList()
        val ends = buildList {
            var k = 1
            while (k * length <= total + 1e-6) {
                add(start + k * length)
                k++
            }
            if (total - (k - 1) * length >= MIN_FINAL_SPLIT_M) add(d.last())
        }

        val result = ArrayList<SplitDto>(ends.size)
        var prev = Point(0, start, t[0], mv[0], alt?.get(0))
        var cursor = 0
        for ((n, end) in ends.withIndex()) {
            while (cursor < d.size - 1 && d[cursor + 1] < end) cursor++
            val j = minOf(cursor + 1, d.size - 1)
            val f = if (d[j] > d[cursor]) ((end - d[cursor]) / (d[j] - d[cursor])).coerceIn(0.0, 1.0) else 1.0
            val point = Point(j, end, lerp(t[cursor], t[j], f), lerp(mv[cursor], mv[j], f), alt?.let { lerpOrNull(it[cursor], it[j], f) })

            val hrValues = if (hr == null) emptyList() else (prev.index..j).map { hr[idx[it]] }.filter(Double::isFinite)
            val dist = end - prev.distance
            val movingS = point.moving - prev.moving
            result += SplitDto(
                index = n + 1,
                distanceM = round1(dist),
                movingS = round1(movingS),
                elapsedS = round1(point.time - prev.time),
                avgSpeedMps = if (movingS > 0) round3(dist / movingS) else null,
                avgHr = hrValues.takeIf { it.isNotEmpty() }?.average()?.roundToInt(),
                elevationDiffM = if (point.altitude != null && prev.altitude != null) round1(point.altitude - prev.altitude) else null,
            )
            prev = point
        }
        return result
    }

    private data class Point(val index: Int, val distance: Double, val time: Double, val moving: Double, val altitude: Double?)

    /** Fastest stretch of each standard distance, by elapsed time, for runs. */
    fun bestEfforts(time: DoubleArray, distance: DoubleArray?): List<BestEffort> {
        if (distance == null) return emptyList()
        val idx = time.indices.filter { distance[it].isFinite() }
        if (idx.size < 2) return emptyList()
        val d = DoubleArray(idx.size)
        var running = Double.NEGATIVE_INFINITY
        idx.forEachIndexed { k, i -> running = max(running, distance[i]); d[k] = running }
        val t = DoubleArray(idx.size) { time[idx[it]] }
        val total = d.last() - d[0]

        return EffortType.entries.filter { it.distanceM <= total }.mapNotNull { type ->
            val target = type.distanceM
            var best = Double.POSITIVE_INFINITY
            var bestStart = 0.0
            var i = 0
            for (j in 1 until d.size) {
                while (i + 1 < j && d[j] - d[i + 1] >= target) i++
                if (d[j] - d[i] < target) continue
                // The effort starts exactly `target` metres before sample j, between samples i and i+1.
                val startDistance = d[j] - target
                val f = if (d[i + 1] > d[i]) (startDistance - d[i]) / (d[i + 1] - d[i]) else 0.0
                val startTime = lerp(t[i], t[i + 1], f.coerceIn(0.0, 1.0))
                val elapsed = t[j] - startTime
                if (elapsed > 0 && elapsed < best && target / elapsed <= MAX_RUNNING_SPEED_MPS) {
                    best = elapsed
                    bestStart = startTime
                }
            }
            if (best.isFinite()) BestEffort(type, round1(best), round1(bestStart)) else null
        }
    }

    /**
     * Edwards' training impulse: minutes in each heart-rate zone (50-60, 60-70, 70-80, 80-90, 90-100 % of
     * max HR) weighted 1 to 5. Needs the user's max HR and at least a minute of heart-rate data.
     */
    fun edwardsTrimp(time: DoubleArray, hr: DoubleArray?, maxHr: Int?): Double? {
        if (hr == null || maxHr == null || maxHr <= 0) return null
        var load = 0.0
        var covered = 0.0
        for (i in 1 until time.size) {
            val dt = time[i] - time[i - 1]
            if (dt <= 0 || dt > MAX_GAP_S || !hr[i].isFinite()) continue
            val pct = hr[i] / maxHr
            val weight = when {
                pct >= 0.9 -> 5
                pct >= 0.8 -> 4
                pct >= 0.7 -> 3
                pct >= 0.6 -> 2
                pct >= 0.5 -> 1
                else -> 0
            }
            load += dt / 60.0 * weight
            covered += dt
        }
        return if (covered >= 60) round1(load) else null
    }

    /** The route simplified to at most [maxPoints] points (Douglas-Peucker), as an encoded polyline. */
    fun simplifiedPolyline(lat: DoubleArray?, lng: DoubleArray?, maxPoints: Int = 200): String? {
        if (lat == null || lng == null) return null
        var points = lat.indices.filter { lat[it].isFinite() && lng[it].isFinite() }.map { lat[it] to lng[it] }
        if (points.size < 2) return null
        if (points.size > 5000) {
            val step = points.size / 5000.0
            points = (0 until 5000).map { points[(it * step).toInt()] } + points.last()
        }
        val minLat = points.minOf { it.first }
        val maxLat = points.maxOf { it.first }
        val minLng = points.minOf { it.second }
        val maxLng = points.maxOf { it.second }
        val lngScale = cos(Math.toRadians((minLat + maxLat) / 2))
        val diagonal = hypot(maxLat - minLat, (maxLng - minLng) * lngScale)
        var epsilon = max(diagonal * 0.001, 1e-6)
        var simplified = douglasPeucker(points, epsilon, lngScale)
        while (simplified.size > maxPoints) {
            epsilon *= 1.5
            simplified = douglasPeucker(points, epsilon, lngScale)
        }
        return encodePolyline(simplified)
    }

    private fun douglasPeucker(points: List<Pair<Double, Double>>, epsilon: Double, lngScale: Double): List<Pair<Double, Double>> {
        val keep = BooleanArray(points.size)
        keep[0] = true
        keep[points.size - 1] = true
        val stack = ArrayDeque<Pair<Int, Int>>().apply { add(0 to points.size - 1) }
        while (stack.isNotEmpty()) {
            val (a, b) = stack.removeLast()
            var worst = -1.0
            var worstIndex = -1
            for (k in a + 1 until b) {
                val dist = perpendicular(points[k], points[a], points[b], lngScale)
                if (dist > worst) {
                    worst = dist
                    worstIndex = k
                }
            }
            if (worstIndex >= 0 && worst > epsilon) {
                keep[worstIndex] = true
                stack.add(a to worstIndex)
                stack.add(worstIndex to b)
            }
        }
        return points.filterIndexed { i, _ -> keep[i] }
    }

    private fun perpendicular(p: Pair<Double, Double>, a: Pair<Double, Double>, b: Pair<Double, Double>, lngScale: Double): Double {
        val px = p.second * lngScale
        val ax = a.second * lngScale
        val bx = b.second * lngScale
        val dx = bx - ax
        val dy = b.first - a.first
        val len2 = dx * dx + dy * dy
        if (len2 == 0.0) return hypot(px - ax, p.first - a.first)
        val u = (((px - ax) * dx + (p.first - a.first) * dy) / len2).coerceIn(0.0, 1.0)
        return hypot(px - (ax + u * dx), p.first - (a.first + u * dy))
    }

    /** Google encoded polyline algorithm, precision 5. */
    fun encodePolyline(points: List<Pair<Double, Double>>): String {
        val sb = StringBuilder()
        var prevLat = 0L
        var prevLng = 0L
        for ((la, ln) in points) {
            val lat = (la * 1e5).roundToLong()
            val lng = (ln * 1e5).roundToLong()
            encodeSigned(lat - prevLat, sb)
            encodeSigned(lng - prevLng, sb)
            prevLat = lat
            prevLng = lng
        }
        return sb.toString()
    }

    private fun encodeSigned(value: Long, sb: StringBuilder) {
        var v = if (value < 0) (value shl 1).inv() else value shl 1
        while (v >= 0x20) {
            sb.append(((0x20L or (v and 0x1f)) + 63).toInt().toChar())
            v = v shr 5
        }
        sb.append((v + 63).toInt().toChar())
    }

    /**
     * Reduces aligned columns to at most [maxPoints] samples. Each output sample is one bucket of
     * consecutive samples: mean of the recorded values, except time, distance and position, which are
     * taken from the bucket's middle sample so the route stays on the recorded path.
     */
    fun downsample(columns: Map<StreamMetric, DoubleArray>, maxPoints: Int): Map<StreamMetric, List<Double?>> {
        val n = columns.values.firstOrNull()?.size ?: return emptyMap()
        if (n <= maxPoints) return columns.mapValues { (_, v) -> v.map { x -> x.takeIf(Double::isFinite) } }
        return columns.mapValues { (metric, values) ->
            List(maxPoints) { b ->
                val from = (b.toLong() * n / maxPoints).toInt()
                val to = ((b + 1).toLong() * n / maxPoints).toInt()
                when (metric) {
                    StreamMetric.TIME_OFFSET, StreamMetric.DISTANCE, StreamMetric.LAT, StreamMetric.LNG ->
                        middleFinite(values, from, to)
                    else -> {
                        var sum = 0.0
                        var count = 0
                        for (k in from until to) if (values[k].isFinite()) { sum += values[k]; count++ }
                        if (count == 0) null else round3(sum / count)
                    }
                }
            }
        }
    }

    private fun middleFinite(values: DoubleArray, from: Int, to: Int): Double? {
        val mid = (from + to - 1) / 2
        if (values[mid].isFinite()) return values[mid]
        for (offset in 1..(to - from)) {
            if (mid - offset >= from && values[mid - offset].isFinite()) return values[mid - offset]
            if (mid + offset < to && values[mid + offset].isFinite()) return values[mid + offset]
        }
        return null
    }

    private fun forwardFilled(values: DoubleArray): DoubleArray {
        var last = values.firstOrNull(Double::isFinite) ?: return values
        return DoubleArray(values.size) { i -> if (values[i].isFinite()) values[i].also { last = it } else last }
    }

    private fun lerp(a: Double, b: Double, f: Double) = a + (b - a) * f
    private fun lerpOrNull(a: Double, b: Double, f: Double): Double? =
        if (a.isFinite() && b.isFinite()) lerp(a, b, f) else null

    fun round1(v: Double) = round(v * 10) / 10
    fun round3(v: Double) = round(v * 1000) / 1000
}
