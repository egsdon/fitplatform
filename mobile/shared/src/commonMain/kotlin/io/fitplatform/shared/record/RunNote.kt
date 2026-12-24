package io.fitplatform.shared.record

import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.shared.UiText
import io.fitplatform.shared.activities.ActivityFormat
import io.fitplatform.shared.joinedBy
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.record_left
import io.fitplatform.shared.resources.treadmill
import io.fitplatform.shared.resources.way_done
import io.fitplatform.shared.resources.way_find
import io.fitplatform.shared.resources.way_off
import io.fitplatform.shared.resources.way_straight
import io.fitplatform.shared.uiText

/** The run as the lock screen shows it: how far and how fast, the next turn, and what is left of the route. */
data class RunNote(val title: String, val text: String?, val left: String?, val paused: Boolean, /** On a treadmill. */ val indoor: Boolean = false, val lock: RunLock? = null)

/** The same number by number, where the phone lets the app draw: the iPhone's Live Activity, and the clock on Android's notification. */
data class RunLock(
    val distance: String?,
    val pace: String?,
    /** The next turn, or that it is paused. */
    val line: String?,
    /** When the clock would have begun without the pauses, on [Gps]'s clock; null while it is paused. */
    val fromMs: Long?,
    val time: String,
    /** How far along the kilometre or mile it is, 0 to 1, and the number at its end; null on a treadmill. */
    val along: Double?,
    val stone: String?,
)

/** All of it in the app's words. */
data class RunNoteWords(
    val title: UiText,
    val text: UiText?,
    val left: UiText?,
    val paused: Boolean,
    val distance: UiText? = null,
    val pace: UiText? = null,
    val fromMs: Long? = null,
    val time: String = "",
    val along: Double? = null,
    val stone: String? = null,
)

fun runNote(s: RecordState, units: UnitSystem): RunNoteWords {
    val paused = s.phase == RecordPhase.PAUSED
    val from = s.runningSince?.let { it - s.timerMs }
    val time = ActivityFormat.duration((s.timerMs / 1000).toDouble()).orEmpty()
    if (s.indoor) return RunNoteWords(uiText(Res.string.treadmill), null, null, paused, fromMs = from, time = time)
    val distance = ActivityFormat.distanceShort(s.distanceM, units)
    val pace = if (paused) null else ActivityFormat.paceOrSpeed(s.sport, s.speedMps, units)
    val way = s.way
    val text = when {
        paused || way == null -> null
        way.done -> uiText(Res.string.way_done)
        way.off -> uiText(Res.string.way_off)
        way.alongM == null -> uiText(Res.string.way_find)
        else -> WayWords.turn(way, units)?.let { turn -> listOfNotNull(turn, way.next?.street?.let(UiText::Plain)).joinedBy(", ") } ?: uiText(Res.string.way_straight)
    }
    val left = way?.takeIf { it.alongM != null && !it.done }?.let { uiText(Res.string.record_left, WayWords.far(it.leftM, units)) }
    val road = RoadAhead.of(s, units)
    return RunNoteWords(listOfNotNull(distance, pace).joinedBy(", "), text, left, paused, distance, pace, from, time, 1.0 - road.stoneIn, "${road.stone}")
}
