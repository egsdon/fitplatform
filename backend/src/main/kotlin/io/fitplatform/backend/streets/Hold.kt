package io.fitplatform.backend.streets

import io.fitplatform.contracts.api.streets.AreaDto
import io.fitplatform.contracts.api.streets.TerritoryDto
import java.util.UUID

/** A town's streets that have a name: the pieces of each, and how long it is. The same name twice is one street. */
class NamedStreets(private val streets: List<Street>, private val map: StreetMap) {
    val pieces: Map<String, List<Int>> = map.all.filter { streets[map.street(it)].name != null }.groupBy { streets[map.street(it)].name!! }
    val meters: Map<String, Double> = pieces.mapValues { (_, p) -> p.sumOf(map::length) }

    fun length(piece: Int): Double = map.length(piece)
    fun of(pieces: Collection<Int>): Set<String> = pieces.mapNotNullTo(HashSet()) { streets[map.street(it)].name }
}

/** The days, by how long ago they were, on which someone ran each piece of street. */
typealias DaysAgo = Map<Int, Set<Int>>

/**
 * Who has which street. A piece of it belongs to who ran it on the most days, then to who was there last; a street to who
 * has [MOST] of it. Seen by [me], who is told who else could have it.
 */
class Hold private constructor(private val town: NamedStreets, private val me: UUID, private val mine: DaysAgo, private val others: Map<Int, List<Pair<UUID, Set<Int>>>>) {
    constructor(town: NamedStreets, me: UUID, mine: DaysAgo, others: List<Pair<UUID, DaysAgo>>) : this(
        town, me, mine, HashMap<Int, MutableList<Pair<UUID, Set<Int>>>>().also { all -> for ((who, ago) in others) for ((piece, days) in ago) all.getOrPut(piece) { ArrayList(2) } += who to days },
    )

    /** One of [me]'s streets that goes within days, or with the next run of [threat]. */
    class Loose(val name: String, val daysLeft: Int, val threat: UUID?)

    fun owner(piece: Int): UUID? {
        val own = mine[piece]?.let { me to it }
        val best = others[piece]?.minWith(FIRST) ?: return own?.first
        return if (own != null && FIRST.compare(own, best) < 0) me else best.first
    }

    private fun days(who: UUID, piece: Int): Int = (if (who == me) mine[piece] else others[piece]?.firstOrNull { it.first == who }?.second)?.size ?: 0

    /** On how many more days [who] has to run a street to have it; 0 when it is theirs. One is enough where they are level, for being there last. */
    fun needs(who: UUID, street: String): Int {
        val missing = town.pieces.getValue(street).map { piece ->
            piece to when (val o = owner(piece)) {
                who -> 0
                null -> 1
                else -> (days(o, piece) - days(who, piece)).coerceAtLeast(1)
            }
        }
        return reached(street, missing)!!
    }

    /** For how many more days [me] has a street without running it, today not counted; null when it isn't theirs. */
    fun daysLeft(street: String): Int? =
        reached(street, town.pieces.getValue(street).filter { owner(it) == me }.map { it to mine.getValue(it).min() })?.let { TerritoryDto.DAYS - 1 - it }

    /** The others who ran most of a street lately, with how many more days they need: who needs fewest first. */
    fun rivals(street: String): List<Pair<UUID, Int>> {
        val ran = HashMap<UUID, Double>()
        for (piece in town.pieces.getValue(street)) others[piece]?.forEach { ran.merge(it.first, town.length(piece), Double::plus) }
        return ran.filterValues { it > town.meters.getValue(street) / 2 }.keys.map { it to needs(it, street) }.sortedWith(compareBy({ it.second }, { it.first }))
    }

    fun loose(street: String): Loose? {
        val left = daysLeft(street) ?: return null
        val threat = rivals(street).firstOrNull()?.takeIf { it.second == 1 }?.first
        return if (left < AreaDto.SOON || threat != null) Loose(street, left, threat) else null
    }

    /** What goes first, first. */
    fun allLoose(): List<Loose> = town.of(mine.keys).mapNotNull(::loose).sortedWith(compareBy({ it.daysLeft }, { it.threat == null }, { it.name }))

    /** How it would be if [me] ran along [pieces] today. */
    fun after(pieces: Set<Int>): Hold = Hold(town, me, mine + pieces.associateWith { mine[it].orEmpty() + 0 }, others)

    /** The number at which [MOST] of the street is reached, taking its pieces from the lowest. */
    private fun reached(street: String, pieces: List<Pair<Int, Int>>): Int? {
        val enough = town.meters.getValue(street) * MOST
        var got = 0.0
        return pieces.sortedBy { it.second }.firstOrNull { got += town.length(it.first); got >= enough }?.second
    }

    companion object {
        /** How much of a street makes it someone's: its ends are often cut short. */
        const val MOST = 0.75

        /** Most days, then the latest, then always the same one, so that everyone is told the same. */
        val FIRST = compareByDescending<Pair<UUID, Set<Int>>> { it.second.size }.thenBy { it.second.min() }.thenBy { it.first }
    }
}
