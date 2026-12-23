package io.fitplatform.shared.reminders

import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.domain.ActivitySummary
import io.fitplatform.domain.NoteStyle
import io.fitplatform.shared.UiText
import io.fitplatform.shared.activities.ActivityFormat
import io.fitplatform.shared.resources.*
import kotlinx.datetime.TimeZone
import org.jetbrains.compose.resources.StringArrayResource

/** The line a notification adds to its facts, in the style picked; the same day or run always gets the same one. */
internal object Jokes {
    fun morning(style: NoteStyle, seed: Int) = pick(style, seed, null, Res.array.joke_morning_funny, Res.array.joke_morning_roast)

    fun evening(style: NoteStyle, seed: Int) = pick(style, seed, Res.array.joke_evening_plain, Res.array.joke_evening_funny, Res.array.joke_evening_roast)!!

    fun quiet(style: NoteStyle, seed: Int) = pick(style, seed, Res.array.joke_quiet_plain, Res.array.joke_quiet_funny, Res.array.joke_quiet_roast)!!

    fun week(style: NoteStyle, seed: Int) = pick(style, seed, null, Res.array.joke_week_funny, Res.array.joke_week_roast)

    fun rival(style: NoteStyle, seed: Int) = pick(style, seed, null, Res.array.joke_rival_funny, Res.array.joke_rival_roast)

    /** By what stands out about [run]; every third or so gets one that fits any run. */
    fun after(style: NoteStyle, run: ActivitySummary, zone: TimeZone): UiText? {
        val seed = run.id.hashCode()
        val hour = ActivityFormat.localStart(run.startAt, run.utcOffsetS, zone).hour
        val meters = run.distanceM ?: 0.0
        val (funny, roast) = when {
            run.sport != Sport.RUNNING || seed.mod(3) == 0 -> ANY
            run.subSport == "TREADMILL" -> Res.array.joke_treadmill_funny to Res.array.joke_treadmill_roast
            meters >= LONG -> Res.array.joke_long_funny to Res.array.joke_long_roast
            hour in 3..5 -> Res.array.joke_early_funny to Res.array.joke_early_roast
            hour >= 21 -> Res.array.joke_late_funny to Res.array.joke_late_roast
            meters in 1.0..SHORT -> Res.array.joke_short_funny to Res.array.joke_short_roast
            else -> ANY
        }
        return pick(style, seed / 3, null, funny, roast)
    }

    private fun pick(style: NoteStyle, seed: Int, plain: StringArrayResource?, funny: StringArrayResource, roast: StringArrayResource): UiText? = when (style) {
        NoteStyle.PLAIN -> plain
        NoteStyle.FUNNY -> funny
        NoteStyle.ROAST -> roast
    }?.let { UiText.OneOf(it, seed) }

    private val ANY = Res.array.joke_after_funny to Res.array.joke_after_roast
    private const val LONG = 15_000.0
    private const val SHORT = 4_000.0
}
