package io.fitplatform.backend.streets

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** A town cut into hexagons, the same ones for everyone who runs there. */
class TownAreas(private val streets: List<Street>, private val map: StreetMap) {
    /** [names]: its streets with a name and how much of each is in it, the longest first. */
    class Area(val id: String, val pieces: List<Int>, val names: List<Pair<String, Double>>, val meters: Double, val center: Pair<Double, Double>, val edge: List<Pair<Double, Double>>)

    val all: List<Area> = map.all.groupBy { map.middle(it).let { (x, y) -> cell(x, y) } }.mapNotNull { (cell, pieces) ->
        val meters = pieces.sumOf(map::length)
        if (meters < LEAST_M) return@mapNotNull null
        val x = SIDE_M * sqrt(3.0) * (cell.first + cell.second / 2.0)
        val y = SIDE_M * 1.5 * cell.second
        val edge = (0..5).map { (PI / 3 * it + PI / 6).let { a -> map.place(x + SIDE_M * cos(a), y + SIDE_M * sin(a)) } }
        Area(
            "${cell.first}_${cell.second}", pieces,
            pieces.filter { streets[map.street(it)].name != null }.groupBy { streets[map.street(it)].name!! }.map { (name, p) -> name to p.sumOf(map::length) }.sortedWith(compareByDescending<Pair<String, Double>> { it.second }.thenBy { it.first }),
            meters, map.place(x, y), edge + edge.first(),
        )
    }.sortedBy { it.id }

    private val byPiece: Map<Int, Area> by lazy { all.flatMap { a -> a.pieces.map { it to a } }.toMap() }

    /** The areas some pieces are in. */
    fun of(pieces: Collection<Int>): Set<Area> = pieces.mapNotNullTo(LinkedHashSet()) { byPiece[it] }

    fun find(id: String): Area? = all.firstOrNull { it.id == id }

    /** The hexagon a place is in, by its column and row. */
    private fun cell(x: Double, y: Double): Pair<Int, Int> {
        val q = (sqrt(3.0) / 3 * x - y / 3) / SIDE_M
        val r = 2.0 / 3 * y / SIDE_M
        var a = q.roundToInt()
        var b = r.roundToInt()
        val c = (-q - r).roundToInt()
        val da = abs(a - q)
        val db = abs(b - r)
        val dc = abs(c + q + r)
        if (da > db && da > dc) a = -b - c else if (db > dc) b = -a - c
        return a to b
    }

    private companion object {
        const val SIDE_M = 350.0

        /** Less street than this is the edge of the town. */
        const val LEAST_M = 400.0
    }
}
