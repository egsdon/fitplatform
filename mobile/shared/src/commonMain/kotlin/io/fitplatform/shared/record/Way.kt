package io.fitplatform.shared.record

import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.contracts.api.streets.RouteStreetDto
import io.fitplatform.contracts.units.Units
import io.fitplatform.shared.UiText
import io.fitplatform.shared.activities.ActivityFormat
import io.fitplatform.shared.activities.decodePolyline
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.cue_feet
import io.fitplatform.shared.resources.cue_metres
import io.fitplatform.shared.resources.value_ft
import io.fitplatform.shared.resources.value_m
import io.fitplatform.shared.resources.way_back
import io.fitplatform.shared.resources.way_left
import io.fitplatform.shared.resources.way_right
import io.fitplatform.shared.resources.way_say_back
import io.fitplatform.shared.resources.way_say_done
import io.fitplatform.shared.resources.way_say_left
import io.fitplatform.shared.resources.way_say_off
import io.fitplatform.shared.resources.way_say_on
import io.fitplatform.shared.resources.way_say_right
import io.fitplatform.shared.resources.way_say_soon_back
import io.fitplatform.shared.resources.way_say_soon_left
import io.fitplatform.shared.resources.way_say_soon_right
import io.fitplatform.shared.uiText
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt

enum class Turn { LEFT, RIGHT, BACK }

/** A turn [atM] metres along the route, into [street] where that has a name. */
data class WayTurn(val atM: Double, val turn: Turn, val street: String? = null)

/** How it stands with the route a recording follows. */
data class WayState(
    /** The route, as an encoded polyline. */
    val line: String,
    val lengthM: Double,
    /** How far along; null until you come to it. */
    val alongM: Double? = null,
    val off: Boolean = false,
    val next: WayTurn? = null,
    val done: Boolean = false,
    /** The streets of yours that go soon unless this is run. */
    val saves: Set<String> = emptySet(),
) {
    val leftM: Double get() = lengthM - (alongM ?: 0.0)
    val toNextM: Double? get() = next?.let { it.atM - (alongM ?: 0.0) }
}

/** What to say on the way. */
sealed interface WayCue {
    data class Soon(val turn: Turn, val meters: Double) : WayCue
    data class Now(val turn: Turn) : WayCue
    data object Off : WayCue
    data object On : WayCue
    data object Done : WayCue
}

/**
 * Follows a route from one position to the next: how far along, which turn comes, and what to say. A route may cross or
 * run back over itself, so it looks near where it was before anywhere else. A loop past [streets] goes either way round.
 */
class WayFollower(line: String, internal val streets: List<RouteStreetDto> = emptyList(), saves: Set<String> = emptySet(), back: Boolean = false) {
    private var points = decodePolyline(line).let { if (back) it.reversed() else it }
    private val origin = points.first()
    private var xs = DoubleArray(0)
    private var ys = DoubleArray(0)
    private var at = DoubleArray(0)

    var turns: List<WayTurn> = emptyList()
        private set

    /** Whether it is run from its end to its start. */
    var back = back
        private set

    init {
        measure()
    }

    private val length = at.last()
    var state = WayState(line, length, saves = saves)
        private set

    private var misses = 0
    private fun measure() {
        xs = points.map(::x).toDoubleArray()
        ys = points.map(::y).toDoubleArray()
        at = DoubleArray(points.size).also { for (i in 1 until it.size) it[i] = it[i - 1] + hypot(xs[i] - xs[i - 1], ys[i] - ys[i - 1]) }
        val whole = at.last()
        val along = if (!back) streets else streets.mapIndexed { i, s -> RouteStreetDto((whole - (streets.getOrNull(i + 1)?.fromM?.toDouble() ?: whole)).roundToInt(), s.name) }.reversed()
        turns = turns(whole, along)
    }

    /** At the beginning of a loop, but going along its end: how far along that is the other way round. */
    private fun fromItsEnd(px: Double, py: Double, was: Double): Double? {
        if (streets.isEmpty() || was > START_M || hypot(xs.last() - xs[0], ys.last() - ys[0]) > NEAR_M) return null
        return nearest(px, py, length - START_M, length, length)?.takeIf { it.second <= NEAR_M }?.let { length - it.first }
    }

    /** The turns before these were said. */
    private var soon = 0
    private var now = 0

    /** What a list with one value for each point of the route is [along] it. */
    internal fun valueAt(along: Double, values: List<Int>): Double {
        val i = (1 until at.size).firstOrNull { at[it] >= along } ?: at.lastIndex
        val t = if (at[i] == at[i - 1]) 0.0 else ((along - at[i - 1]) / (at[i] - at[i - 1])).coerceIn(0.0, 1.0)
        return values[i - 1] + (values[i] - values[i - 1]) * t
    }

    /** Where the route is [along] it. */
    internal fun placeAt(along: Double): Pair<Double, Double> = between((1 until at.size).firstOrNull { at[it] >= along } ?: at.lastIndex) { i -> (along - at[i - 1]) to (at[i] - at[i - 1]) }

    /** Where such a list, which only grows, reaches [value]. */
    internal fun placeOf(value: Double, values: List<Int>): Pair<Double, Double> =
        between((1 until values.size).firstOrNull { values[it] >= value } ?: values.lastIndex) { i -> (value - values[i - 1]) to (values[i] - values[i - 1]).toDouble() }

    private fun between(i: Int, share: (Int) -> Pair<Double, Double>): Pair<Double, Double> {
        val (part, all) = share(i)
        val t = if (all <= 0.0) 0.0 else (part / all).coerceIn(0.0, 1.0)
        val (a, b) = points[i - 1] to points[i]
        return a.first + (b.first - a.first) * t to a.second + (b.second - a.second) * t
    }

    /** Whether [values] has one for each point. */
    internal fun fits(values: List<Int>): Boolean = values.size == points.size

    /** Moves on to this position and gives what to say. */
    fun move(lat: Double, lng: Double, speedMps: Double?): List<WayCue> {
        val s = state
        if (s.done) return emptyList()
        val px = x(lat to lng)
        val py = y(lat to lng)
        val was = s.alongM
        if (was == null) {
            // Its start first: a loop's end is in the same place.
            val here = nearest(px, py, 0.0, START_M, 0.0)?.takeIf { it.second <= NEAR_M } ?: nearest(px, py, 0.0, length, 0.0)?.takeIf { it.second <= NEAR_M } ?: return emptyList()
            return moved(here.first, speedMps, emptyList())
        }
        val near = if (s.off) null else nearest(px, py, was - BACK_M, was + AHEAD_M, was)?.takeIf { it.second <= FAR_M }
        if (near != null) {
            misses = 0
            return moved(near.first, speedMps, emptyList())
        }
        fromItsEnd(px, py, was)?.let { along ->
            back = !back
            points = points.reversed()
            measure()
            misses = 0
            soon = 0
            now = 0
            return moved(along, speedMps, if (s.off) listOf(WayCue.On) else emptyList())
        }
        // Off it, or a stretch without GPS: anywhere further on will do.
        val again = nearest(px, py, was - BACK_M, length, was)?.takeIf { it.second <= NEAR_M }
        if (again != null) {
            misses = 0
            return moved(again.first, speedMps, if (s.off) listOf(WayCue.On) else emptyList())
        }
        if (s.off || ++misses < MISSES) return emptyList()
        state = s.copy(off = true, next = null)
        return listOf(WayCue.Off)
    }

    private fun moved(along: Double, speedMps: Double?, said: List<WayCue>): List<WayCue> {
        val speed = (speedMps ?: 0.0).coerceAtLeast(2.0)
        if (along >= length - END_M) {
            state = state.copy(alongM = length, off = false, next = null, done = true)
            return listOf(WayCue.Done)
        }
        val i = turns.indexOfFirst { it.atM > along - PASSED_M }
        val next = turns.getOrNull(i)
        state = state.copy(alongM = along, off = false, next = next)
        if (next == null) return said
        val to = next.atM - along
        return when {
            i >= now && to <= maxOf(NOW_M, speed * 5) -> {
                now = i + 1
                soon = i + 1
                said + WayCue.Now(next.turn)
            }
            i >= soon && to <= maxOf(SOON_M, speed * 16) -> {
                soon = i + 1
                said + WayCue.Soon(next.turn, to)
            }
            else -> said
        }
    }

    /** The place on the route between [from] and [to] metres nearest to a position, and how far off it is. Of two as near, the one next after [was]. */
    private fun nearest(px: Double, py: Double, from: Double, to: Double, was: Double): Pair<Double, Double>? {
        var best: Pair<Double, Double>? = null
        var least = Double.MAX_VALUE
        for (i in 1 until at.size) {
            if (at[i] < from) continue
            if (at[i - 1] > to) break
            val dx = xs[i] - xs[i - 1]
            val dy = ys[i] - ys[i - 1]
            val long = dx * dx + dy * dy
            val t = if (long == 0.0) 0.0 else (((px - xs[i - 1]) * dx + (py - ys[i - 1]) * dy) / long).coerceIn(0.0, 1.0)
            val along = at[i - 1] + (at[i] - at[i - 1]) * t
            val away = hypot(px - xs[i - 1] - dx * t, py - ys[i - 1] - dy * t)
            val worth = away + (if (along >= was) along - was else (was - along) * 4) * 0.05
            if (worth < least) {
                least = worth
                best = along to away
            }
        }
        return best
    }

    /** Where the way changes direction within a few steps; a long bend is no turn. */
    private fun turns(length: Double, streets: List<RouteStreetDto>): List<WayTurn> {
        val found = mutableListOf<Pair<Double, Double>>()
        for (i in 1 until at.lastIndex) {
            val s = at[i]
            if (s < ARM_M || s > length - ARM_M) continue
            val (ax, ay) = place(s - ARM_M)
            val (bx, by) = place(s + ARM_M)
            val before = atan2(xs[i] - ax, ys[i] - ay)
            val after = atan2(bx - xs[i], by - ys[i])
            val angle = ((after - before) * 180 / PI + 540).mod(360.0) - 180
            if (abs(angle) < SHARP) continue
            val last = found.lastOrNull()
            // One corner is often drawn with a few points: its sharpest stands for it.
            if (last != null && s - last.first < ARM_M && (last.second > 0) == (angle > 0)) {
                if (abs(angle) > abs(last.second)) found[found.lastIndex] = s to angle
            } else {
                found += s to angle
            }
        }
        return found.map { (s, angle) -> WayTurn(s, if (abs(angle) > ROUND) Turn.BACK else if (angle > 0) Turn.RIGHT else Turn.LEFT, streets.lastOrNull { it.fromM <= s + NAME_M }?.name) }
    }

    private fun place(s: Double): Pair<Double, Double> {
        val i = (1 until at.size).firstOrNull { at[it] >= s } ?: at.lastIndex
        val t = if (at[i] == at[i - 1]) 0.0 else ((s - at[i - 1]) / (at[i] - at[i - 1])).coerceIn(0.0, 1.0)
        return xs[i - 1] + (xs[i] - xs[i - 1]) * t to ys[i - 1] + (ys[i] - ys[i - 1]) * t
    }

    private fun x(p: Pair<Double, Double>) = (p.second - origin.second) * METERS_PER_DEGREE * cos(origin.first * PI / 180)
    private fun y(p: Pair<Double, Double>) = (p.first - origin.first) * METERS_PER_DEGREE

    companion object {
        private const val METERS_PER_DEGREE = 111_195.0
        private const val START_M = 200.0
        private const val NEAR_M = 30.0
        private const val FAR_M = 45.0
        private const val BACK_M = 40.0
        private const val AHEAD_M = 120.0
        internal const val END_M = 15.0
        private const val PASSED_M = 5.0
        private const val NOW_M = 15.0
        private const val SOON_M = 50.0
        private const val ARM_M = 18.0
        private const val SHARP = 45.0
        private const val ROUND = 150.0
        private const val MISSES = 4

        /** The server measures the way a little differently, and a corner is not one point. */
        private const val NAME_M = 15.0

        /** Null when [line] is no route. */
        fun of(line: String, streets: List<RouteStreetDto> = emptyList(), saves: Set<String> = emptySet(), back: Boolean = false): WayFollower? = runCatching { WayFollower(line, streets, saves, back) }.getOrNull()?.takeIf { it.length > END_M * 4 }
    }
}

internal object WayWords {
    /** "Left in 120 m"; null with no turn ahead. */
    fun turn(w: WayState, units: UnitSystem): UiText? {
        val far = far(w.toNextM ?: return null, units)
        return uiText(when (w.next?.turn ?: return null) { Turn.LEFT -> Res.string.way_left; Turn.RIGHT -> Res.string.way_right; Turn.BACK -> Res.string.way_back }, far)
    }

    fun say(cue: WayCue, units: UnitSystem): UiText = when (cue) {
        is WayCue.Soon -> uiText(
            when (cue.turn) {
                Turn.LEFT -> Res.string.way_say_soon_left
                Turn.RIGHT -> Res.string.way_say_soon_right
                Turn.BACK -> Res.string.way_say_soon_back
            },
            if (units == UnitSystem.IMPERIAL) UiText.Counted(Res.plurals.cue_feet, tens(cue.meters * FEET)) else UiText.Counted(Res.plurals.cue_metres, tens(cue.meters)),
        )
        is WayCue.Now -> uiText(
            when (cue.turn) {
                Turn.LEFT -> Res.string.way_say_left
                Turn.RIGHT -> Res.string.way_say_right
                Turn.BACK -> Res.string.way_say_back
            },
        )
        WayCue.Off -> uiText(Res.string.way_say_off)
        WayCue.On -> uiText(Res.string.way_say_on)
        WayCue.Done -> uiText(Res.string.way_say_done)
    }

    /** "120 m" while it is near, "1.4 km" further away. */
    fun far(meters: Double, units: UnitSystem): UiText = when {
        meters >= Units.METERS_PER_KM -> ActivityFormat.distanceShort(meters, units)
        units == UnitSystem.IMPERIAL -> uiText(Res.string.value_ft, "${tens(meters * FEET)}")
        else -> uiText(Res.string.value_m, "${tens(meters)}")
    }

    private fun tens(n: Double): Int = (n / 10).roundToInt().coerceAtLeast(1) * 10
    private const val FEET = 3.28084
}
