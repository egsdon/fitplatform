package io.fitplatform.shared.calendar

import io.fitplatform.domain.PlannedWorkout
import io.fitplatform.shared.UiText
import io.fitplatform.shared.joinedBy
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.gym_calf_raises
import io.fitplatform.shared.resources.gym_change_sides
import io.fitplatform.shared.resources.gym_deadlifts
import io.fitplatform.shared.resources.gym_each_leg
import io.fitplatform.shared.resources.gym_hip_thrusts
import io.fitplatform.shared.resources.gym_how_heavy
import io.fitplatform.shared.resources.gym_plank
import io.fitplatform.shared.resources.gym_pogo
import io.fitplatform.shared.resources.gym_side_plank
import io.fitplatform.shared.resources.gym_split_squats
import io.fitplatform.shared.resources.gym_squats
import io.fitplatform.shared.resources.gym_warm_up
import io.fitplatform.shared.resources.plan_easy_strides
import io.fitplatform.shared.resources.plan_effort_10k
import io.fitplatform.shared.resources.plan_effort_5k
import io.fitplatform.shared.resources.plan_effort_half
import io.fitplatform.shared.resources.plan_effort_marathon
import io.fitplatform.shared.resources.plan_effort_race
import io.fitplatform.shared.resources.plan_fast
import io.fitplatform.shared.resources.plan_first_5k
import io.fitplatform.shared.resources.plan_hills
import io.fitplatform.shared.resources.plan_intervals
import io.fitplatform.shared.resources.plan_long_finish
import io.fitplatform.shared.resources.plan_note_fast
import io.fitplatform.shared.resources.plan_note_jog_down
import io.fitplatform.shared.resources.plan_note_uphill
import io.fitplatform.shared.resources.plan_note_walk_jog
import io.fitplatform.shared.resources.plan_race_10k
import io.fitplatform.shared.resources.plan_race_5k
import io.fitplatform.shared.resources.plan_race_repeats
import io.fitplatform.shared.resources.plan_run
import io.fitplatform.shared.resources.plan_sharpen
import io.fitplatform.shared.resources.plan_strength_lunges
import io.fitplatform.shared.resources.plan_strength_squats
import io.fitplatform.shared.resources.plan_tempo
import io.fitplatform.shared.resources.plan_threshold
import io.fitplatform.shared.resources.plan_walk_run
import io.fitplatform.shared.resources.race_half_marathon
import io.fitplatform.shared.resources.race_marathon
import io.fitplatform.shared.resources.start_easy
import io.fitplatform.shared.resources.start_long
import io.fitplatform.shared.uiText

/** What the workout is called, in the phone's language where the server named it. */
internal val PlannedWorkout.title: UiText get() = PlanWords.name(definition.name)

/**
 * The names and notes the server's planner writes (WorkoutLibrary, FirstFiveK, StrengthPlanner), in the phone's
 * language. They come in English; one the user wrote, or one not known here, stays as it is.
 */
internal object PlanWords {
    private val names = mapOf(
        "Easy run" to Res.string.start_easy,
        "Easy run + strides" to Res.string.plan_easy_strides,
        "Long run" to Res.string.start_long,
        "5K race" to Res.string.plan_race_5k,
        "10K race" to Res.string.plan_race_10k,
        "Half marathon" to Res.string.race_half_marathon,
        "Marathon" to Res.string.race_marathon,
        "Your first 5K" to Res.string.plan_first_5k,
        "Strength: squats" to Res.string.plan_strength_squats,
        "Strength: lunges" to Res.string.plan_strength_lunges,
    )

    /** With numbers in them: "Intervals 5 × 3 min". Each group is an argument, a race's effort in words. */
    private val patterns = listOf(
        Regex("Long run, last (.+) at (.+)") to Res.string.plan_long_finish,
        Regex("Tempo (\\d.*)") to Res.string.plan_tempo,
        Regex("Threshold (\\d+) × (.+)") to Res.string.plan_threshold,
        Regex("Intervals (\\d+) × (.+)") to Res.string.plan_intervals,
        Regex("Hills (\\d+) × (.+)") to Res.string.plan_hills,
        Regex("Fast repeats (\\d+) × (.+)") to Res.string.plan_fast,
        Regex("Sharpen (\\d+) × (.+)") to Res.string.plan_sharpen,
        Regex("(\\d+) × (.+) at (.+)") to Res.string.plan_race_repeats,
        Regex("Run (\\d.*)") to Res.string.plan_run,
        Regex("Walk and run (\\d+) × (.+)") to Res.string.plan_walk_run,
    )

    private val efforts = mapOf(
        "race pace" to Res.string.plan_effort_race,
        "5K effort" to Res.string.plan_effort_5k,
        "10K effort" to Res.string.plan_effort_10k,
        "half marathon effort" to Res.string.plan_effort_half,
        "marathon effort" to Res.string.plan_effort_marathon,
    )

    private val notes = mapOf(
        "Quick and relaxed, not a sprint" to Res.string.plan_note_fast,
        "Walk or jog" to Res.string.plan_note_walk_jog,
        "Uphill, strong and upright. No hill: run it quick on the flat" to Res.string.plan_note_uphill,
        "Jog back down" to Res.string.plan_note_jog_down,
        "Move, no weights" to Res.string.gym_warm_up,
        "Squats" to Res.string.gym_squats,
        "Romanian deadlifts" to Res.string.gym_deadlifts,
        "Calf raises" to Res.string.gym_calf_raises,
        "Plank" to Res.string.gym_plank,
        "Pogo jumps" to Res.string.gym_pogo,
        "Split squats" to Res.string.gym_split_squats,
        "Hip thrusts" to Res.string.gym_hip_thrusts,
        "Side plank" to Res.string.gym_side_plank,
        "each leg" to Res.string.gym_each_leg,
        "change sides halfway" to Res.string.gym_change_sides,
        "Pick a weight you could lift two more times. Run first if there is a run that day." to Res.string.gym_how_heavy,
    )

    fun name(text: String): UiText {
        names[text]?.let { return uiText(it) }
        for ((pattern, res) in patterns) {
            val m = pattern.matchEntire(text) ?: continue
            return uiText(res, *m.groupValues.drop(1).map { v -> efforts[v]?.let { uiText(it) } ?: v }.toTypedArray())
        }
        return UiText.Plain(text)
    }

    /** "Split squats, each leg", part by part. */
    fun note(text: String): UiText = notes[text]?.let { uiText(it) }
        ?: text.split(", ").let { parts -> if (parts.all { it in notes }) parts.map { uiText(notes.getValue(it)) }.joinedBy(", ") else UiText.Plain(text) }
}
