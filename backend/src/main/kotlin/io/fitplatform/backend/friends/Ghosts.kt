package io.fitplatform.backend.friends

import io.fitplatform.backend.streets.Doorstep
import java.util.UUID
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt

/** Makes a run something to race: its way without both ends, and when the runner was where. */
internal object Ghosts {
    /** The points and the seconds at each, or null when too little is left. [door]: the runner's, see [Doorstep]; null for the runner alone, who sees all of it. */
    fun of(door: UUID?, at: DoubleArray?, lat: DoubleArray?, lng: DoubleArray?): Pair<List<Pair<Double, Double>>, List<Int>>? {
        if (at == null || lat == null || lng == null) return null
        val valid = lat.indices.filter { it < at.size && it < lng.size && at[it].isFinite() && lat[it].isFinite() && lng[it].isFinite() }
        if (valid.isEmpty()) return null
        val doors = if (door == null) emptyList() else listOf(valid.first(), valid.last()).map { Doorstep.around(door, lat[it], lng[it]) }
        fun away(i: Int) = doors.all { (la, ln) -> meters(lat[i], lng[i], la, ln) > Doorstep.HIDDEN_M }
        val from = valid.indexOfFirst(::away)
        val to = valid.indexOfLast(::away)
        if (from < 0) return null
        val points = mutableListOf(valid[from].let { lat[it] to lng[it] })
        val seconds = mutableListOf(0)
        var moving = 0.0
        var length = 0.0
        var kept = valid[from]
        for (k in from + 1..to) {
            val i = valid[k]
            val before = valid[k - 1]
            val step = meters(lat[before], lng[before], lat[i], lng[i])
            val took = at[i] - at[before]
            // A watch that was paused: the clock went on, the runner didn't.
            if (took <= PAUSE_S || step / took > WALK_MPS) moving += took
            val since = meters(lat[kept], lng[kept], lat[i], lng[i])
            if (since < STEP_M && k < to) continue
            points += lat[i] to lng[i]
            seconds += moving.roundToInt()
            length += since
            kept = i
        }
        return if (length < LEAST_M) null else points to seconds
    }

    private fun meters(aLat: Double, aLng: Double, bLat: Double, bLng: Double): Double =
        hypot((bLat - aLat) * PER_DEGREE, (bLng - aLng) * PER_DEGREE * cos((aLat + bLat) / 2 * PI / 180))

    private const val PER_DEGREE = 111_195.0
    private const val STEP_M = 15.0
    private const val PAUSE_S = 10.0
    private const val WALK_MPS = 0.8
    private const val LEAST_M = 1_000.0
}
