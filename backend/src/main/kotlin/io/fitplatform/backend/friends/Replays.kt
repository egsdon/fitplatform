package io.fitplatform.backend.friends

import io.fitplatform.contracts.api.friends.ReplaysDto
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt

/** Where someone was, and when, in seconds from the first point. */
internal class Track(val points: List<Pair<Double, Double>>, val seconds: List<Int>)

/** Finds where two runs went the same way, wherever each of them began and ended. */
internal object Replays {
    /** The longest stretch both ran in the same direction, each as it was run and its clock from 0; null when it is too short. */
    fun common(a: Track, b: Track): Pair<Track, Track>? {
        val one = even(a)
        val two = even(b)
        if (one.size < STEPS || two.size < STEPS) return null
        // For each pair of places near each other the steps the two have come together until there, and where that began.
        var before = arrayOfNulls<Way>(two.size)
        var best = Way(0, 0, 0)
        var end = 0 to 0
        for (i in one.indices) {
            val now = arrayOfNulls<Way>(two.size)
            for (j in two.indices) {
                if (!near(one[i], two[j])) continue
                var way = Way(0, i, j)
                if (j > 0) before[j - 1]?.let { way = it.on() }
                before[j]?.let { if (it.steps + 1 > way.steps) way = it.on() }
                if (j > 0) now[j - 1]?.let { if (it.steps > way.steps) way = it }
                now[j] = way
                if (way.steps > best.steps) {
                    best = way
                    end = i to j
                }
            }
            before = now
        }
        if (best.steps < STEPS) return null
        return cut(one, best.i, end.first) to cut(two, best.j, end.second)
    }

    private class Way(val steps: Int, val i: Int, val j: Int) {
        fun on() = Way(steps + 1, i, j)
    }

    private class Place(val lat: Double, val lng: Double, val at: Double)

    private fun cut(way: List<Place>, from: Int, to: Int): Track {
        val part = way.subList(from, to + 1)
        return Track(part.map { it.lat to it.lng }, part.map { (it.at - part.first().at).roundToInt() })
    }

    private fun near(a: Place, b: Place): Boolean {
        val north = (b.lat - a.lat) * PER_DEGREE
        if (north > NEAR_M || north < -NEAR_M) return false
        val east = (b.lng - a.lng) * PER_DEGREE * cos(a.lat * PI / 180)
        return north * north + east * east <= NEAR_M * NEAR_M
    }

    /** A place every [STEP_M] metres. */
    private fun even(t: Track): List<Place> {
        val out = ArrayList<Place>()
        var next = 0.0
        var gone = 0.0
        t.points.zipWithNext().forEachIndexed { k, (p, q) ->
            val step = metersBetween(p, q)
            while (step > 0 && next <= gone + step) {
                val part = (next - gone) / step
                out += Place(p.first + (q.first - p.first) * part, p.second + (q.second - p.second) * part, t.seconds[k] + (t.seconds[k + 1] - t.seconds[k]) * part)
                next += STEP_M
            }
            gone += step
        }
        return out
    }

    private fun metersBetween(p: Pair<Double, Double>, q: Pair<Double, Double>): Double =
        kotlin.math.hypot((q.first - p.first) * PER_DEGREE, (q.second - p.second) * PER_DEGREE * cos((p.first + q.first) / 2 * PI / 180))

    const val STEP_M = 20
    private const val STEPS = ReplaysDto.LEAST_M / STEP_M

    /** Two watches on one pavement, or on both sides of a street. */
    private const val NEAR_M = 40.0
    private const val PER_DEGREE = 111_195.0
}
