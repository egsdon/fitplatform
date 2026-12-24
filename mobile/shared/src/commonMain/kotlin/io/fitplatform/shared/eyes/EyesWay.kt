package io.fitplatform.shared.eyes

import androidx.compose.ui.geometry.Offset
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin

/** Which way someone looks: a step of length 1. */
class Heading(val east: Double, val north: Double)

/**
 * A recorded way as eyes go along it: without the shaking of the GPS, and with its corners rounded. Places are (latitude,
 * longitude), and everything along it is in metres from its start.
 */
class EyesWay private constructor(private val points: List<Pair<Double, Double>>, private val ground: Ground) {
    private val far = points.zipWithNext(ground::meters).runningFold(0.0, Double::plus)
    val meters: Double get() = far.last()
    val line: List<Pair<Double, Double>> get() = points

    fun at(m: Double): Pair<Double, Double> = along(points, far, m)

    fun towards(m: Double): Heading {
        val from = m.coerceIn(0.0, meters - AHEAD)
        return ground.heading(at(from), at(from + AHEAD))
    }

    /** [m] along the way and [right] beside it. */
    fun beside(m: Double, right: Double): Pair<Double, Double> = towards(m).let { ground.moved(at(m), it.north * right, -it.east * right) }

    fun moved(from: Pair<Double, Double>, east: Double, north: Double) = ground.moved(from, east, north)

    /** Where [them] is for someone at [m]: how far ahead, and how far to the right. */
    fun seenFrom(m: Double, them: Pair<Double, Double>): Pair<Double, Double> {
        val h = towards(m)
        val (east, north) = ground.between(at(m), them)
        return east * h.east + north * h.north to east * h.north - north * h.east
    }

    /** Flat ground: a run is too short for the earth to be round. */
    private class Ground(lat: Double) {
        private val perLng = PER_LAT * cos(lat * PI / 180)
        fun between(a: Pair<Double, Double>, b: Pair<Double, Double>) = (b.second - a.second) * perLng to (b.first - a.first) * PER_LAT
        fun meters(a: Pair<Double, Double>, b: Pair<Double, Double>) = between(a, b).let { hypot(it.first, it.second) }
        fun moved(from: Pair<Double, Double>, east: Double, north: Double) = from.first + north / PER_LAT to from.second + east / perLng
        fun heading(a: Pair<Double, Double>, b: Pair<Double, Double>): Heading {
            val (x, y) = between(a, b)
            val d = hypot(x, y)
            return if (d < 0.01) Heading(0.0, 1.0) else Heading(x / d, y / d)
        }
    }

    companion object {
        private const val PER_LAT = 111_320.0

        /** How far ahead the eyes look. */
        private const val AHEAD = 16.0
        private const val STEP = 4.0

        /** This many steps before and after count for where one is. */
        private const val WIDE = 5
        private const val SHORTEST = 60.0

        /** Null for a way too short to run through. */
        fun of(recorded: List<Pair<Double, Double>>): EyesWay? {
            val ground = Ground((recorded.firstOrNull() ?: return null).first)
            val far = recorded.zipWithNext(ground::meters).runningFold(0.0, Double::plus)
            if (far.last() < SHORTEST) return null
            val even = generateSequence(0.0) { (it + STEP).takeIf { m -> m < far.last() } }.map { along(recorded, far, it) }.toList() + recorded.last()
            val steady = even.indices.map { i ->
                val wide = minOf(WIDE, i, even.lastIndex - i)
                val near = even.subList(i - wide, i + wide + 1)
                near.sumOf { it.first } / near.size to near.sumOf { it.second } / near.size
            }
            return EyesWay(steady, ground).takeIf { it.meters >= SHORTEST / 2 }
        }

        private fun along(points: List<Pair<Double, Double>>, far: List<Double>, m: Double): Pair<Double, Double> {
            val i = far.binarySearch(m).let { if (it < 0) -it - 2 else it }.coerceIn(0, points.size - 2)
            val long = far[i + 1] - far[i]
            val part = if (long <= 0) 0.0 else ((m - far[i]) / long).coerceIn(0.0, 1.0)
            val (a, b) = points[i] to points[i + 1]
            return a.first + (b.first - a.first) * part to a.second + (b.second - a.second) * part
        }
    }
}

/** Where someone's feet are in the picture, and how many pixels a metre is there. */
class Spot(val feet: Offset, val metre: Float)

/** The map's camera at the height of a runner's eyes, in a picture [tall] dp high. */
class EyesCamera(lat: Double, tall: Double) {
    /** Metres on the ground for a dp in the middle of the picture. */
    val metre = 78_271.517 * cos(lat * PI / 180) / 2.0.pow(ZOOM)

    /** From the eyes to what is in the middle of the picture; the map looks from one and a half times its height. */
    private val reach = FOCUS * tall * metre
    val pitch = acos(HEIGHT / reach) * 180 / PI

    /** How far ahead on the ground the middle of the picture is. */
    val center = reach * sin(pitch * PI / 180)

    /** Someone [ahead] and to the [right] in metres; null when they are behind, too close or too far to be seen. */
    fun spot(ahead: Double, right: Double, width: Float, height: Float): Spot? {
        if (ahead !in NEAREST..FURTHEST) return null
        val down = (90 - pitch) * PI / 180
        val metre = FOCUS * height / (ahead * cos(down) + HEIGHT * sin(down))
        return Spot(Offset((width / 2 + right * metre).toFloat(), (height / 2 + (HEIGHT * cos(down) - ahead * sin(down)) * metre).toFloat()), metre.toFloat())
    }

    companion object {
        const val ZOOM = 21.0
        private const val HEIGHT = 1.7
        private const val FOCUS = 1.5
        private const val NEAREST = 4.0
        private const val FURTHEST = 150.0
    }
}
