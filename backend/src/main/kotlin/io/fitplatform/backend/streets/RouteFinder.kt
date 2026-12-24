package io.fitplatform.backend.streets

import io.fitplatform.contracts.api.streets.RouteStreetDto
import java.util.PriorityQueue
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.math.sin

/** A loop: its corners, how long it is, how much of it goes along streets not run yet, and the streets it takes. */
class FoundRoute(val points: List<Pair<Double, Double>>, val meters: Double, val newMeters: Double, internal val edges: Set<Int>, val streets: List<RouteStreetDto>)

/**
 * Loops through a town along streets not run yet. The streets are a net of corners; a loop goes from the start through
 * three places on a circle and back, each time the way that is cheapest when a new street costs less than one already
 * run and going the same way twice costs more. Many circles are tried, and the best loops are kept.
 */
class RouteFinder(private val streets: List<Street>, private val isNew: (street: Int, meters: Double) -> Boolean) {
    private val nodes = ArrayList<Pair<Double, Double>>()
    private val ids = HashMap<Long, Int>()
    private val from = ArrayList<Int>()
    private val to = ArrayList<Int>()
    private val length = ArrayList<Double>()
    private val street = ArrayList<Int>()
    /** How much of each isn't run yet: a long one can be so in part. */
    private val newMeters = ArrayList<Double>()
    private val origin = streets.firstOrNull()?.points?.first() ?: (0.0 to 0.0)
    private val perLng = METERS_PER_DEGREE * cos(origin.first * PI / 180)
    private val next: List<IntArray>
    private val xs: DoubleArray
    private val ys: DoubleArray

    /** Whether a corner belongs to the largest part of the net: from there every other one can be reached. */
    private val inNet: BooleanArray

    init {
        streets.forEachIndexed { i, s ->
            var at = 0.0
            s.points.zipWithNext { a, b ->
                val m = hypot((b.second - a.second) * perLng, (b.first - a.first) * METERS_PER_DEGREE)
                val p = node(a)
                val q = node(b)
                if (p != q) {
                    from += p
                    to += q
                    length += m
                    street += i
                    val parts = ceil(m / PART_M).toInt()
                    newMeters += m * (0 until parts).count { isNew(i, at + m * (it + 0.5) / parts) } / parts
                }
                at += m
            }
        }
        val beside = List(nodes.size) { ArrayList<Int>(4) }
        for (e in from.indices) {
            beside[from[e]] += e
            beside[to[e]] += e
        }
        next = beside.map { it.toIntArray() }
        xs = DoubleArray(nodes.size) { (nodes[it].second - origin.second) * perLng }
        ys = DoubleArray(nodes.size) { (nodes[it].first - origin.first) * METERS_PER_DEGREE }
        inNet = largestPart()
    }

    fun loops(start: Pair<Double, Double>, meters: Double, count: Int = 3): List<FoundRoute> {
        val home = nearest((start.second - origin.second) * perLng, (start.first - origin.first) * METERS_PER_DEGREE) ?: return emptyList()
        val found = (0 until DIRECTIONS).mapNotNull { loop(home, meters, 2 * PI * it / DIRECTIONS) }.filter { abs(it.meters - meters) <= meters * CLOSE_ENOUGH }
        val picked = ArrayList<FoundRoute>()
        for (r in found.sortedByDescending { it.newMeters - abs(it.meters - meters) / 2 }) {
            // Another one should be another one.
            if (picked.all { p -> r.edges.count { it in p.edges } < r.edges.size * ALIKE }) picked += r
            if (picked.size == count) break
        }
        return picked
    }

    /** From [start] along the new streets, each time the nearest one left, and back; null when none can be reached. */
    fun through(start: Pair<Double, Double>): FoundRoute? {
        val home = nearest((start.second - origin.second) * perLng, (start.first - origin.first) * METERS_PER_DEGREE) ?: return null
        val left = from.indices.filterTo(HashSet()) { newMeters[it] > 0 && inNet[from[it]] }
        val used = HashSet<Int>()
        val way = ArrayList<Int>()
        var at = home
        var won = 0.0
        while (left.isNotEmpty() && won < ENOUGH) {
            fun far(n: Int) = hypot(xs[n] - xs[at], ys[n] - ys[at])
            val e = left.minBy { minOf(far(from[it]), far(to[it])) }
            val (near, end) = if (far(from[e]) <= far(to[e])) from[e] to to[e] else to[e] to from[e]
            val leg = (path(at, near, used) ?: return null) + e
            way += leg
            used += leg
            leg.forEach { if (left.remove(it)) won += newMeters[it] }
            at = end
        }
        way += path(at, home, used) ?: return null
        return route(home, way, turning = true)?.takeIf { it.newMeters > 0 }
    }

    private fun round(home: Int, stops: List<Int>): FoundRoute? {
        val used = HashSet<Int>()
        val way = ArrayList<Int>()
        var at = home
        for (stop in stops + home) {
            val leg = path(at, stop, used) ?: return null
            way += leg
            used += leg
            at = stop
        }
        return route(home, way)
    }

    /** One loop towards [angle], its circle made larger or smaller until the loop is about as long as asked for. */
    private fun loop(home: Int, meters: Double, angle: Double): FoundRoute? {
        var radius = meters / (2 * PI * DETOUR)
        var best: FoundRoute? = null
        repeat(TRIES) {
            val centerX = xs[home] + radius * cos(angle)
            val centerY = ys[home] + radius * sin(angle)
            val stops = (1..3).mapNotNull { q -> (angle + PI + q * PI / 2).let { nearest(centerX + radius * cos(it), centerY + radius * sin(it)) } }
            val r = round(home, stops) ?: return best
            if (best.let { it == null || abs(r.meters - meters) < abs(it.meters - meters) }) best = r
            if (abs(r.meters - meters) <= meters * CLOSE) return best
            radius *= (meters / r.meters).coerceIn(0.5, 2.0)
        }
        return best
    }

    /** The cheapest way, as the streets along it. */
    private fun path(start: Int, end: Int, used: Set<Int>): List<Int>? {
        if (start == end) return emptyList()
        val cost = HashMap<Int, Double>()
        val came = HashMap<Int, Int>()
        val done = HashSet<Int>()
        val queue = PriorityQueue<Pair<Double, Int>>(compareBy { it.first })
        cost[start] = 0.0
        queue += 0.0 to start
        while (queue.isNotEmpty()) {
            val (c, n) = queue.poll()
            if (!done.add(n)) continue
            if (n == end) break
            for (e in next[n]) {
                val m = if (from[e] == n) to[e] else from[e]
                val all = c + length[e] * if (e in used) TWICE else 1 - (1 - NEW) * newMeters[e] / length[e]
                if (all < (cost[m] ?: Double.MAX_VALUE)) {
                    cost[m] = all
                    came[m] = e
                    queue += all to m
                }
            }
        }
        val way = ArrayList<Int>()
        var at = end
        while (at != start) {
            val e = came[at] ?: return null
            way += e
            at = if (from[e] == at) to[e] else from[e]
        }
        return way.asReversed()
    }

    /** The loop without its there-and-backs, the way to a stop that isn't on it; [turning] keeps those with something new. */
    private fun route(home: Int, way: List<Int>, turning: Boolean = false): FoundRoute? {
        val kept = ArrayList<Int>()
        for (e in way) if (kept.lastOrNull() == e && !(turning && newMeters[e] > 0)) kept.removeLast() else kept += e
        if (kept.isEmpty()) return null
        val edges = kept.toSet()
        var at = home
        val points = arrayListOf(nodes[home])
        val along = ArrayList<RouteStreetDto>()
        var meters = 0.0
        for (e in kept) {
            val name = streets[street[e]].name
            if (along.isEmpty() || along.last().name != name) along += RouteStreetDto(meters.roundToInt(), name)
            meters += length[e]
            at = if (from[e] == at) to[e] else from[e]
            points += nodes[at]
        }
        return FoundRoute(points, meters, newMeters(edges), edges, along)
    }

    /** How much of a route is new here, wherever it was found: in the same streets. */
    fun newMeters(edges: Set<Int>): Double = edges.sumOf { newMeters[it] }

    private fun node(p: Pair<Double, Double>): Int {
        // Streets that meet share a corner, to the precision they are stored in.
        val key = (p.first * 1e5).roundToLong() * 100_000_000L + (p.second * 1e5).roundToLong()
        return ids.getOrPut(key) { nodes.add(p); nodes.size - 1 }
    }

    private fun nearest(x: Double, y: Double): Int? = nodes.indices.filter { inNet[it] }.minByOrNull { hypot(xs[it] - x, ys[it] - y) }

    private fun largestPart(): BooleanArray {
        val part = IntArray(nodes.size) { -1 }
        val sizes = ArrayList<Int>()
        for (n in nodes.indices) {
            if (part[n] >= 0) continue
            val stack = arrayListOf(n)
            part[n] = sizes.size
            var size = 0
            while (stack.isNotEmpty()) {
                val a = stack.removeLast()
                size++
                for (e in next[a]) (if (from[e] == a) to[e] else from[e]).let { b -> if (part[b] < 0) { part[b] = sizes.size; stack += b } }
            }
            sizes += size
        }
        val largest = sizes.indices.maxByOrNull { sizes[it] }
        return BooleanArray(nodes.size) { part[it] == largest }
    }

    private companion object {
        const val METERS_PER_DEGREE = 111_320.0
        const val DIRECTIONS = 16
        const val TRIES = 6

        /** How much longer streets are than the circle. */
        const val DETOUR = 1.25

        /** Close enough to stop trying, and at all. */
        const val CLOSE = 0.04
        const val CLOSE_ENOUGH = 0.12

        /** What a metre costs along a new street, and along one this loop has been on. */
        const val NEW = 0.4
        const val TWICE = 4.0
        const val ALIKE = 0.6

        /** Pieces a street between two corners is looked at in. */
        const val PART_M = 25.0

        /** Enough to win in one run. */
        const val ENOUGH = 4_000.0
    }
}
