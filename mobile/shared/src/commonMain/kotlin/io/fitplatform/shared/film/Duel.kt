package io.fitplatform.shared.film

/** A kilometre or mile, counted from 1, and how many seconds [Duel.mine] won (below zero) or lost on it. */
data class DuelSplit(val number: Int, val seconds: Double)

/** Two runs of one route started together, each as it was recorded with its stops left out. */
class Duel private constructor(val mine: Film, val other: Film, private val meters: Double) {
    /** Until the slower one is there. */
    val seconds: Double = maxOf(mine.seconds, other.seconds)

    /** Seconds [mine] is behind [other] at [share] of the way; below zero ahead. */
    fun gapAt(share: Double): Double = mine.secondsAt(share)!! - other.secondsAt(share)!!

    /** How far both have come [seconds] after the start: the one behind decides. */
    fun behindShare(seconds: Double): Double = minOf(mine.shareAt(seconds)!!, other.shareAt(seconds)!!)

    /** The whole kilometres or miles ([unit] metres each), in order. */
    fun splits(unit: Double): List<DuelSplit> = (1..(meters / unit).toInt()).map { n -> DuelSplit(n, gapAt(n * unit / meters) - gapAt((n - 1) * unit / meters)) }

    /** For others to see: without where the runs start and end, as far as anything is left. */
    fun withoutEnds(): Duel = Duel(mine.withoutEnds() ?: mine, other.withoutEnds() ?: other, meters)

    companion object {
        /** Null when either didn't record how far it was. */
        fun of(mine: Film?, other: Film?): Duel? {
            val meters = mine?.at(1f)?.meters ?: return null
            return if (other?.at(1f)?.meters == null || meters <= 0) null else Duel(mine, other, meters)
        }
    }
}
