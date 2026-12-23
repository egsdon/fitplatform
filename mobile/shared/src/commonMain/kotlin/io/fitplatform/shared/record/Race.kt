package io.fitplatform.shared.record

import io.fitplatform.contracts.api.friends.GhostDto
import io.fitplatform.shared.UiText
import io.fitplatform.shared.activities.RaceWords
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.ghost_ahead
import io.fitplatform.shared.resources.ghost_behind
import io.fitplatform.shared.resources.ghost_best
import io.fitplatform.shared.resources.ghost_best_first
import io.fitplatform.shared.resources.ghost_draw
import io.fitplatform.shared.resources.ghost_even
import io.fitplatform.shared.resources.ghost_lost
import io.fitplatform.shared.resources.ghost_say_ahead
import io.fitplatform.shared.resources.ghost_say_behind
import io.fitplatform.shared.resources.ghost_say_even
import io.fitplatform.shared.resources.ghost_say_go
import io.fitplatform.shared.resources.ghost_say_passed
import io.fitplatform.shared.resources.ghost_say_passed_by
import io.fitplatform.shared.resources.ghost_title
import io.fitplatform.shared.resources.ghost_waits
import io.fitplatform.shared.resources.ghost_won
import io.fitplatform.shared.uiText
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign

/** A race against a friend's run, as it stands. */
data class RaceState(
    val name: String,
    /** The run's clock when you came to the way, and how far in the friend was there; null until then. */
    val fromMs: Long? = null,
    val fromS: Double = 0.0,
    /** Seconds ahead of them, below zero behind. */
    val aheadS: Double? = null,
    /** Where they are now. */
    val at: Pair<Double, Double>? = null,
    val done: Boolean = false,
)

/** What to say of it. Seconds are never below zero. */
sealed interface RaceCue {
    data object Go : RaceCue
    data class Ahead(val seconds: Int) : RaceCue
    data class Behind(val seconds: Int) : RaceCue
    data object Passed : RaceCue
    data object PassedBy : RaceCue
    data class Won(val seconds: Int) : RaceCue
    data class Lost(val seconds: Int) : RaceCue
}

/**
 * Races the friend whose run [ghost] was, along the same way: it begins where you come to it, wherever the recording did.
 * Pauses count for neither.
 */
class Racer(val ghost: GhostDto, private val way: WayFollower) {
    var state = RaceState(ghost.name)
        private set

    /** Who was in front when it was last said: 1 you, -1 they. */
    private var front = 0
    private var said = 0

    /** A race that was broken off. */
    fun goOn(fromMs: Long, fromS: Double) {
        state = state.copy(fromMs = fromMs, fromS = fromS)
        said = ((way.state.alongM ?: 0.0) / EVERY_M).toInt()
    }

    /** How it stands at this moment, and what to say. */
    fun move(timerMs: Long): List<RaceCue> {
        val s = state
        if (s.done) return emptyList()
        val along = way.state.alongM ?: return emptyList()
        if (s.fromMs == null) {
            // Near its beginning is not over the line yet.
            if (along <= 0.0) return emptyList()
            state = s.copy(fromMs = timerMs, fromS = way.valueAt(along, ghost.seconds), aheadS = 0.0, at = way.placeAt(along))
            said = (along / EVERY_M).toInt()
            return listOf(RaceCue.Go)
        }
        val run = (timerMs - s.fromMs) / 1000.0
        val done = way.state.done
        // The way counts as done a little before its end: so does theirs.
        val ahead = way.valueAt(if (done) along - WayFollower.END_M else along, ghost.seconds) - s.fromS - run
        state = s.copy(aheadS = ahead, at = way.placeOf(s.fromS + run, ghost.seconds), done = done)
        val gap = abs(ahead).roundToInt()
        if (done) return listOf(if (ahead < 0 && gap > 0) RaceCue.Lost(gap) else RaceCue.Won(gap))
        val now = if (gap >= CLEAR_S) ahead.sign.toInt() else front
        val passed = front != 0 && now != front
        front = now
        val part = (along / EVERY_M).toInt()
        val due = part > said
        said = maxOf(said, part)
        return listOfNotNull(
            if (passed) (if (now > 0) RaceCue.Passed else RaceCue.PassedBy) else null,
            if (!due) null else if (ahead < 0 && gap > 0) RaceCue.Behind(gap) else RaceCue.Ahead(gap),
        )
    }

    private companion object {
        const val EVERY_M = 500.0

        /** Less is GPS, not a lead. */
        const val CLEAR_S = 3
    }
}

internal object RaceTalk {
    /** The friend, or your own best run, which has no name. */
    private fun who(name: String, first: Boolean = false): UiText =
        if (name.isNotEmpty()) UiText.Plain(name) else uiText(if (first) Res.string.ghost_best_first else Res.string.ghost_best)

    fun title(name: String): UiText = uiText(Res.string.ghost_title, who(name))

    fun say(cue: RaceCue, name: String): UiText = when (cue) {
        RaceCue.Go -> uiText(Res.string.ghost_say_go, who(name))
        is RaceCue.Ahead -> if (cue.seconds == 0) uiText(Res.string.ghost_say_even, who(name)) else uiText(Res.string.ghost_say_ahead, CueWords.time(cue.seconds), who(name))
        is RaceCue.Behind -> uiText(Res.string.ghost_say_behind, CueWords.time(cue.seconds), who(name))
        RaceCue.Passed -> uiText(Res.string.ghost_say_passed, who(name))
        RaceCue.PassedBy -> uiText(Res.string.ghost_say_passed_by, who(name, first = true))
        is RaceCue.Won -> if (cue.seconds == 0) uiText(Res.string.ghost_draw, who(name)) else uiText(Res.string.ghost_won, who(name), CueWords.time(cue.seconds))
        is RaceCue.Lost -> uiText(Res.string.ghost_lost, who(name, first = true), CueWords.time(cue.seconds))
    }

    /** "12 s ahead"; at the end, who won. */
    fun line(s: RaceState): UiText {
        // Gone on with after a break, it is under way before the first position.
        val ahead = s.aheadS ?: return if (s.fromMs == null) uiText(Res.string.ghost_waits) else title(s.name)
        val gap = RaceWords.gap(abs(ahead))
        val even = abs(ahead) < 0.5
        return when {
            s.done && even -> uiText(Res.string.ghost_draw, who(s.name))
            s.done -> if (ahead > 0) uiText(Res.string.ghost_won, who(s.name), gap) else uiText(Res.string.ghost_lost, who(s.name, first = true), gap)
            even -> uiText(Res.string.ghost_even)
            else -> uiText(if (ahead > 0) Res.string.ghost_ahead else Res.string.ghost_behind, gap)
        }
    }
}
