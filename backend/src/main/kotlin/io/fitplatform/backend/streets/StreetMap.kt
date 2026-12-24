package io.fitplatform.backend.streets

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * A town's streets cut into pieces of about [PIECE_M] metres, and which of them a run went along: near enough for GPS
 * between houses, and in the street's direction, so that crossing a street isn't running it.
 */
class StreetMap(streets: List<List<Pair<Double, Double>>>) {
    private class Piece(val street: Int, val points: List<Pair<Double, Double>>, val ax: Double, val ay: Double, val bx: Double, val by: Double, val meters: Double)

    private val origin = streets.firstOrNull()?.first() ?: (0.0 to 0.0)
    private val perLng = METERS_PER_DEGREE * cos(origin.first * PI / 180)
    private fun x(p: Pair<Double, Double>) = (p.second - origin.second) * perLng
    private fun y(p: Pair<Double, Double>) = (p.first - origin.first) * METERS_PER_DEGREE

    private val pieces: List<Piece> = streets.flatMapIndexed { i, line -> cut(i, line) }
    private val firstPiece: Map<Int, Int> = HashMap<Int, Int>().also { m -> pieces.forEachIndexed { i, p -> m.putIfAbsent(p.street, i) } }
    private val cells = HashMap<Long, MutableList<Int>>().also { cells ->
        pieces.forEachIndexed { i, p ->
            for (cx in cell(minOf(p.ax, p.bx) - NEAR_M)..cell(maxOf(p.ax, p.bx) + NEAR_M)) {
                for (cy in cell(minOf(p.ay, p.by) - NEAR_M)..cell(maxOf(p.ay, p.by) + NEAR_M)) cells.getOrPut(key(cx, cy)) { mutableListOf() } += i
            }
        }
    }

    val all: IntRange get() = pieces.indices

    /** The index of the street a piece belongs to. */
    fun street(piece: Int): Int = pieces[piece].street

    /** The piece of [street] that is [meters] along it. */
    fun pieceAt(street: Int, meters: Double): Int? = firstPiece[street]?.let { first -> (first + (meters / pieces[first].meters).toInt()).takeIf { it < pieces.size && pieces[it].street == street } ?: (first until pieces.size).takeWhile { pieces[it].street == street }.last() }

    /** The middle of a piece, in metres east and north of where the map starts. */
    fun middle(piece: Int): Pair<Double, Double> = pieces[piece].let { (it.ax + it.bx) / 2 to (it.ay + it.by) / 2 }

    /** The place [x] metres east and [y] north of where the map starts. */
    fun place(x: Double, y: Double): Pair<Double, Double> = origin.first + y / METERS_PER_DEGREE to origin.second + x / perLng

    fun length(piece: Int): Double = pieces[piece].meters

    fun meters(which: (Int) -> Boolean = { true }): Int = pieces.indices.filter(which).sumOf { pieces[it].meters }.roundToInt()

    /** The pieces within [meters] of a place. */
    fun around(lat: Double, lng: Double, meters: Double): Set<Int> {
        val px = x(lat to lng)
        val py = y(lat to lng)
        val found = HashSet<Int>()
        for (cx in cell(px - meters)..cell(px + meters)) for (cy in cell(py - meters)..cell(py + meters)) {
            cells[key(cx, cy)]?.filterTo(found) { i -> pieces[i].let { minOf(hypot(it.ax - px, it.ay - py), hypot(it.bx - px, it.by - py)) <= meters } }
        }
        return found
    }

    /** The pieces a run went along. Points that aren't numbers, and jumps, break it. */
    fun along(lat: DoubleArray, lng: DoubleArray): Set<Int> {
        val found = HashSet<Int>()
        var from = -1
        for (i in lat.indices) {
            if (!lat[i].isFinite() || !lng[i].isFinite()) {
                from = -1
                continue
            }
            if (from >= 0) {
                val a = lat[from] to lng[from]
                val b = lat[i] to lng[i]
                val dx = x(b) - x(a)
                val dy = y(b) - y(a)
                val far = hypot(dx, dy)
                // Standing still has no direction: wait until it has moved.
                if (far < STEP_M) continue
                if (far <= JUMP_M) {
                    val steps = ceil(far / STEP_M).toInt()
                    for (s in 1..steps) look(x(a) + dx * s / steps, y(a) + dy * s / steps, dx / far, dy / far, found)
                }
            }
            from = i
        }
        return tidy(found)
    }

    /** The pieces a drawn line goes along, as if someone ran it: its corners may be far apart. */
    fun along(line: List<Pair<Double, Double>>): Set<Int> {
        val close = line.take(1) + line.zipWithNext().flatMap { (a, b) ->
            val steps = ceil(hypot(x(b) - x(a), y(b) - y(a)) / DRAWN_M).toInt()
            (1..steps).map { a.first + (b.first - a.first) * it / steps to a.second + (b.second - a.second) * it / steps }
        }
        return along(DoubleArray(close.size) { close[it].first }, DoubleArray(close.size) { close[it].second })
    }

    /** The streets' lines through the pieces that are [which], as long as they go on. */
    fun lines(which: (Int) -> Boolean): List<List<Pair<Double, Double>>> {
        val out = mutableListOf<MutableList<Pair<Double, Double>>>()
        var last = -2
        for (i in pieces.indices) {
            if (!which(i)) continue
            val p = pieces[i]
            if (last == i - 1 && pieces[last].street == p.street) out.last() += p.points.drop(1) else out += p.points.toMutableList()
            last = i
        }
        return out
    }

    private fun look(px: Double, py: Double, dx: Double, dy: Double, found: MutableSet<Int>) {
        var nearest = Double.MAX_VALUE
        val near = cells[key(cell(px), cell(py))]?.mapNotNull { i ->
            val p = pieces[i]
            val lx = p.bx - p.ax
            val ly = p.by - p.ay
            val length = hypot(lx, ly)
            if (length < 0.1 || abs(lx * dx + ly * dy) / length < ALONG) return@mapNotNull null
            val t = (((px - p.ax) * lx + (py - p.ay) * ly) / (length * length)).coerceIn(0.0, 1.0)
            val away = hypot(px - p.ax - lx * t, py - p.ay - ly * t)
            if (away > NEAR_M) null else (i to away).also { nearest = minOf(nearest, away) }
        } ?: return
        // The street beside it is another street, but both sides of a wide one are the same.
        near.forEach { (i, away) -> if (away <= nearest + SAME_M) found += i }
    }

    /** A piece missed between two that were run was run too; one alone on a longer street was only a corner cut. */
    private fun tidy(found: Set<Int>): Set<Int> {
        fun same(a: Int, b: Int) = a in pieces.indices && b in pieces.indices && pieces[a].street == pieces[b].street
        val filled = found + pieces.indices.filter { it !in found && same(it - 1, it + 1) && it - 1 in found && it + 1 in found }
        return filled.filterTo(HashSet()) { i ->
            val beside = listOf(i - 1, i + 1).filter { same(i, it) }
            beside.isEmpty() || beside.any { it in filled }
        }
    }

    private fun cut(street: Int, line: List<Pair<Double, Double>>): List<Piece> {
        val at = DoubleArray(line.size)
        for (i in 1..line.lastIndex) at[i] = at[i - 1] + hypot(x(line[i]) - x(line[i - 1]), y(line[i]) - y(line[i - 1]))
        val whole = at.last()
        if (whole < 1) return emptyList()
        val n = maxOf(1, (whole / PIECE_M).roundToInt())
        fun place(m: Double): Pair<Double, Double> {
            val i = (1..line.lastIndex).first { at[it] >= m || it == line.lastIndex }
            val t = if (at[i] > at[i - 1]) ((m - at[i - 1]) / (at[i] - at[i - 1])).coerceIn(0.0, 1.0) else 0.0
            return line[i - 1].first + (line[i].first - line[i - 1].first) * t to line[i - 1].second + (line[i].second - line[i - 1].second) * t
        }
        return (0 until n).map { k ->
            val from = whole * k / n
            val to = whole * (k + 1) / n
            val a = place(from)
            val b = place(to)
            Piece(street, listOf(a) + line.indices.filter { at[it] > from + 0.01 && at[it] < to - 0.01 }.map { line[it] } + b, x(a), y(a), x(b), y(b), to - from)
        }
    }

    private fun cell(v: Double): Int = floor(v / CELL_M).toInt()
    private fun key(cx: Int, cy: Int): Long = (cx.toLong() shl 32) xor (cy.toLong() and 0xffffffffL)

    companion object {
        /** One more whenever a run would be found on other pieces than before: what is kept of runs is then worked out again. */
        const val RULES = 1
        const val PIECE_M = 25.0
        private const val METERS_PER_DEGREE = 111_320.0
        private const val CELL_M = 50.0
        private const val STEP_M = 5.0
        private const val DRAWN_M = 10.0

        /** As far as GPS strays between houses. */
        private const val NEAR_M = 18.0

        private const val SAME_M = 6.0

        /** Within about 37 degrees of the street's direction. */
        private const val ALONG = 0.8

        /** Further apart than this, two points are a pause or a lost signal. */
        private const val JUMP_M = 80.0
    }
}
