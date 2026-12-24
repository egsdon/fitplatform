package io.fitplatform.shared.record

import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.fit.TrackPoint
import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** Where the phone says it is. [atMs]: on [Gps]'s own clock. [accuracyM]: how far off it may be. */
class Fix(val atMs: Long, val lat: Double, val lng: Double, val accuracyM: Double)

/**
 * Turns the phone's positions into a path and its length. A position the phone isn't sure of is left out; so are the
 * small steps of a phone lying still, and a jump nobody could run.
 */
class Tracker(private val sport: Sport, points: List<TrackPoint> = emptyList()) {
    private val all = points.toMutableList()
    val points: List<TrackPoint> get() = all
    val distanceM: Double get() = all.lastOrNull()?.distanceM ?: 0.0

    /** The last position used; null after a pause, so the way made during it doesn't count. */
    private var last: Fix? = null
    private var jumps = 0

    fun pause() {
        last = null
        jumps = 0
    }

    /** The point it makes, or null when it adds nothing. */
    fun add(fix: Fix, elapsedMs: Long, hr: Int? = null): TrackPoint? {
        if (fix.accuracyM > MAX_ACCURACY_M || elapsedMs <= (all.lastOrNull()?.elapsedMs ?: -1)) return null
        val from = last
        var step = 0.0
        if (from != null) {
            step = meters(from.lat, from.lng, fix.lat, fix.lng)
            if (step < (fix.accuracyM / 2).coerceIn(MIN_STEP_M, MAX_STEP_M)) return null
            val seconds = (fix.atMs - from.atMs) / 1000.0
            if (seconds <= 0) return null
            if (step / seconds > if (sport == Sport.CYCLING) MAX_RIDE_MPS else MAX_FOOT_MPS) {
                // Once is a mistake. Again and again, the one before was: go on from here, without the jump.
                if (++jumps < MAX_JUMPS) return null
                step = 0.0
            }
        }
        jumps = 0
        last = fix
        return TrackPoint(elapsedMs, fix.lat, fix.lng, distanceM + step, hr).also { all += it }
    }

    /** On a treadmill: only the time and the pulse. */
    fun beat(elapsedMs: Long, hr: Int?): TrackPoint = TrackPoint(elapsedMs, null, null, distanceM, hr).also { all += it }

    /** Over the last [WINDOW_MS]; null when there is too little to say. */
    fun speedMps(elapsedMs: Long): Double? {
        val end = all.lastOrNull()?.takeIf { elapsedMs - it.elapsedMs <= STALE_MS } ?: return null
        var i = all.size - 1
        while (i > 0 && end.elapsedMs - all[i - 1].elapsedMs <= WINDOW_MS) i--
        val ms = end.elapsedMs - all[i].elapsedMs
        return if (ms < MIN_WINDOW_MS) null else ((end.distanceM - all[i].distanceM) * 1000 / ms).takeIf { it >= MIN_SPEED_MPS }
    }

    companion object {
        const val MAX_ACCURACY_M = 25.0
        private const val MIN_STEP_M = 2.0
        private const val MAX_STEP_M = 8.0
        private const val MAX_FOOT_MPS = 12.0
        private const val MAX_RIDE_MPS = 30.0
        private const val MAX_JUMPS = 5
        private const val WINDOW_MS = 20_000L
        private const val MIN_WINDOW_MS = 8_000L
        private const val STALE_MS = 10_000L
        private const val MIN_SPEED_MPS = 0.5
        private const val EARTH_M = 6_371_000.0

        internal fun meters(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Double {
            val r = PI / 180
            val h = sin((lat2 - lat1) * r / 2).pow(2) + cos(lat1 * r) * cos(lat2 * r) * sin((lng2 - lng1) * r / 2).pow(2)
            return 2 * EARTH_M * asin(sqrt(h.coerceAtMost(1.0)))
        }
    }
}
