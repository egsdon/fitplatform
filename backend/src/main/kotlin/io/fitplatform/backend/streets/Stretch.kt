package io.fitplatform.backend.streets

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot

/** The recorded way of a run: where it was, and the seconds since it began. Points without a place are left out. */
class Track(at: DoubleArray, lat: DoubleArray, lng: DoubleArray) {
    private val valid = lat.indices.filter { it < at.size && it < lng.size && at[it].isFinite() && lat[it].isFinite() && lng[it].isFinite() }
    val size: Int get() = valid.size
    val seconds = DoubleArray(size) { at[valid[it]] }
    val points: List<Pair<Double, Double>> = valid.map { lat[it] to lng[it] }

    /** Metres from the first point to each. */
    val along = DoubleArray(size).also { for (i in 1 until size) it[i] = it[i - 1] + metersOver(points[i - 1], points[i]) }

    /** How far [place] is from the way between points [i] and [i] + 1, and how much of that way comes before it. */
    fun near(i: Int, place: Pair<Double, Double>): Pair<Double, Double> {
        val wide = cos(place.first * PI / 180)
        fun x(p: Pair<Double, Double>) = (p.second - place.second) * PER_DEGREE * wide
        fun y(p: Pair<Double, Double>) = (p.first - place.first) * PER_DEGREE
        val a = points[i]
        val b = points[i + 1]
        val dx = x(b) - x(a)
        val dy = y(b) - y(a)
        val long = dx * dx + dy * dy
        val t = if (long < 0.01) 0.0 else (-(x(a) * dx + y(a) * dy) / long).coerceIn(0.0, 1.0)
        return hypot(x(a) + dx * t, y(a) + dy * t) to t
    }

    fun secondsAt(i: Int, t: Double): Double = seconds[i] + (seconds[i + 1] - seconds[i]) * t
}

internal const val PER_DEGREE = 111_320.0

internal fun metersOver(a: Pair<Double, Double>, b: Pair<Double, Double>): Double =
    hypot((b.first - a.first) * PER_DEGREE, (b.second - a.second) * PER_DEGREE * cos((a.first + b.first) / 2 * PI / 180))

/** A segment to look for in runs: its [line], [meters] long, run from the first point to the last. */
class Stretch(line: List<Pair<Double, Double>>, private val meters: Double) {
    /** Points to pass in this order, about [EVERY_M] apart, the last one its end. */
    private val marks: List<Pair<Double, Double>> = buildList {
        add(line.first())
        var since = 0.0
        for (i in 1..line.lastIndex) {
            since += metersOver(line[i - 1], line[i])
            if (since >= EVERY_M && i < line.lastIndex) {
                add(line[i])
                since = 0.0
            }
        }
        add(line.last())
    }

    /** The fastest time a run took from start to end along the whole of it; null when it never did. */
    fun best(run: Track): Double? {
        var best: Double? = null
        var i = 0
        while (i < run.size - 1) {
            if (run.near(i, marks.first()).first > NEAR_M) {
                i++
                continue
            }
            val from = closest(run, i, marks.first())
            time(run, from)?.let { if (best == null || it < best) best = it }
            // On until it is away from the start again: each time past it is one try.
            while (i < run.size - 1 && run.near(i, marks.first()).first <= NEAR_M) i++
        }
        return best
    }

    /** Where, from piece [i] on, the way comes nearest to [place] before it leaves it. */
    private fun closest(run: Track, i: Int, place: Pair<Double, Double>): Pair<Int, Double> {
        var at = i
        var best = run.near(i, place)
        var k = i
        while (k < run.size - 1) {
            val n = run.near(k, place)
            if (n.first > NEAR_M) break
            if (n.first < best.first) {
                best = n
                at = k
            }
            k++
        }
        return at to best.second
    }

    private fun time(run: Track, from: Pair<Int, Double>): Double? {
        val (start, t) = from
        val begun = run.along[start]
        var mark = 1
        var i = start
        while (i < run.size - 1) {
            if (run.along[i] - begun > meters * 1.15 + 60) return null
            // Several marks can lie along one long piece.
            while (mark < marks.lastIndex && run.near(i, marks[mark]).first <= NEAR_M) mark++
            // A loop's end is its start: it only counts once most of the way is behind.
            if (mark == marks.lastIndex && run.along[i + 1] - begun >= meters * 0.85 - 30 && run.near(i, marks.last()).first <= NEAR_M) {
                val (end, u) = closest(run, i, marks.last())
                val seconds = run.secondsAt(end, u) - run.secondsAt(start, t)
                return seconds.takeIf { it > 0 && meters / it <= FASTEST_MPS }
            }
            i++
        }
        return null
    }

    private companion object {
        const val EVERY_M = 40.0
        const val NEAR_M = 25.0

        /** Nobody runs 300 m faster. */
        const val FASTEST_MPS = 9.5
    }
}
