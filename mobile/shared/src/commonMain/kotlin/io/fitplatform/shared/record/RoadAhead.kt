package io.fitplatform.shared.record

import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.contracts.units.Units

/** What stands on the road of a recording at this moment. */
internal data class RoadAhead(
    /** How fast it moves, in metres a second; 0 where one stands. */
    val speed: Float,
    /** The next kilometre or mile, and how much of one is left to it. None on a treadmill. */
    val stone: Int?,
    val stoneIn: Float,
    /** How many metres the one you race is ahead of you, below zero behind; null without one. */
    val rivalIn: Float? = null,
    /** How far the road bends: 1 is all the way right, -1 left. */
    val bend: Float = 0f,
) {
    companion object {
        fun of(s: RecordState, units: UnitSystem): RoadAhead {
            val along = s.distanceM / if (units == UnitSystem.IMPERIAL) Units.METERS_PER_MILE else Units.METERS_PER_KM
            // How fast a treadmill goes, nobody knows: the road only says that the time runs.
            val speed = if (s.phase != RecordPhase.RUNNING) 0.0 else if (s.indoor) USUAL_MPS else s.speedMps ?: 0.0
            val usual = if (s.timerMs > 0 && s.distanceM > 0) s.distanceM * 1000 / s.timerMs else USUAL_MPS
            return RoadAhead(
                speed = speed.toFloat(),
                stone = (along.toInt() + 1).takeUnless { s.indoor },
                stoneIn = (along.toInt() + 1 - along).toFloat(),
                rivalIn = s.race?.takeIf { !it.done }?.aheadS?.let { (-it * (s.speedMps?.takeIf { v -> v > 1 } ?: usual)).toFloat() },
                bend = s.way?.takeIf { !it.off && !it.done }?.let(::bend) ?: 0f,
            )
        }

        private fun bend(way: WayState): Float {
            val turn = way.next?.turn ?: return 0f
            val near = (1 - (way.toNextM ?: return 0f) / BENDS_M).coerceIn(0.0, 1.0).toFloat()
            return when (turn) {
                Turn.LEFT -> -near
                Turn.RIGHT -> near
                Turn.BACK -> 0f
            }
        }

        /** From here on a turn can be seen. */
        private const val BENDS_M = 120.0
        private const val USUAL_MPS = 2.8
    }
}
