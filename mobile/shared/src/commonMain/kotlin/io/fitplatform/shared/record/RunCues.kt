package io.fitplatform.shared.record

import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.contracts.units.Units
import io.fitplatform.contracts.workout.StepDuration
import io.fitplatform.contracts.workout.StepTarget
import io.fitplatform.contracts.workout.WorkoutStep
import io.fitplatform.domain.RunCue
import io.fitplatform.shared.UiText
import io.fitplatform.shared.calendar.WorkoutWords
import io.fitplatform.shared.joinedBy
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.cue_done
import io.fitplatform.shared.resources.cue_hype
import io.fitplatform.shared.resources.cue_down
import io.fitplatform.shared.resources.cue_kilometres
import io.fitplatform.shared.resources.cue_last
import io.fitplatform.shared.resources.cue_metres
import io.fitplatform.shared.resources.cue_miles
import io.fitplatform.shared.resources.cue_minutes
import io.fitplatform.shared.resources.cue_pace_km
import io.fitplatform.shared.resources.cue_pace_mile
import io.fitplatform.shared.resources.cue_plain
import io.fitplatform.shared.resources.cue_seconds
import io.fitplatform.shared.resources.cue_stay_hard
import io.fitplatform.shared.resources.range_to
import io.fitplatform.shared.uiText
import kotlin.math.roundToInt

/** The phone's own speech and buzz. Music goes quiet while it speaks. */
interface RunVoice {
    /** [hype]: deep, fast and as loud as the music. [language]: the one [text] is in, "de-DE". */
    fun say(text: String, hype: Boolean, language: String)
    fun buzz(times: Int)
    fun quiet()
}

/** What the phone says during a run, written the way it is spoken. */
internal object CueWords {
    /** "3 kilometres down. Last one, 4 minutes 52. Your legs are lying to you. Stay hard!" */
    fun mark(n: Int, splitS: Int?, units: UnitSystem, cue: RunCue): UiText {
        val hype = cue == RunCue.HYPE
        val far = UiText.Counted(if (units == UnitSystem.IMPERIAL) Res.plurals.cue_miles else Res.plurals.cue_kilometres, n)
        return listOfNotNull(
            if (hype) uiText(Res.string.cue_down, far) else uiText(Res.string.cue_plain, far),
            splitS?.let { uiText(Res.string.cue_last, time(it)) },
            // The first is only the shout itself.
            if (hype && n > 1) UiText.OneOf(Res.array.cue_hype, n - 2) else null,
            if (hype) uiText(Res.string.cue_stay_hard) else null,
        ).joinedBy(" ")
    }

    /** "Run, 800 metres, 4 minutes 15 to 4 minutes 25 per kilometre." */
    fun step(step: WorkoutStep.Single, sport: Sport, units: UnitSystem): UiText {
        val target = when (val t = step.target) {
            is StepTarget.Pace -> {
                val k = if (units == UnitSystem.IMPERIAL) Units.METERS_PER_MILE / 1000 else 1.0
                val from = time((t.fastestSecondsPerKm * k).roundToInt())
                val to = time((t.slowestSecondsPerKm * k).roundToInt())
                uiText(if (units == UnitSystem.IMPERIAL) Res.string.cue_pace_mile else Res.string.cue_pace_km, if (from == to) from else uiText(Res.string.range_to, from, to))
            }
            else -> WorkoutWords.target(t, sport, units)
        }
        val length = when (val d = step.duration) {
            is StepDuration.Time -> time(d.seconds)
            is StepDuration.Distance -> UiText.Counted(Res.plurals.cue_metres, d.meters)
            is StepDuration.LapButton -> null
            else -> WorkoutWords.length(d)
        }
        return uiText(Res.string.cue_plain, listOfNotNull(uiText(WorkoutWords.purpose(step, sport)), length, target).joinedBy(", "))
    }

    fun done(cue: RunCue): UiText = listOfNotNull(uiText(Res.string.cue_done), if (cue == RunCue.HYPE) uiText(Res.string.cue_stay_hard) else null).joinedBy(" ")

    /** "4 minutes 52". */
    fun time(seconds: Int): UiText {
        val m = seconds / 60
        val s = seconds % 60
        val minutes = UiText.Counted(Res.plurals.cue_minutes, m)
        return when {
            m == 0 -> UiText.Counted(Res.plurals.cue_seconds, s)
            s == 0 -> minutes
            else -> listOf(minutes, UiText.Plain(s.toString())).joinedBy(" ")
        }
    }
}
