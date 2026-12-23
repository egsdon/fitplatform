package io.fitplatform.shared.calendar

import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.coach.HeartRateZoneDto
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.contracts.units.Units
import io.fitplatform.contracts.workout.StepDuration
import io.fitplatform.contracts.workout.StepIntent
import io.fitplatform.contracts.workout.StepTarget
import io.fitplatform.contracts.workout.WorkoutDefinition
import io.fitplatform.contracts.workout.WorkoutStep
import io.fitplatform.contracts.workout.WorkoutText
import io.fitplatform.domain.PlannedWorkout
import io.fitplatform.shared.UiText
import io.fitplatform.shared.activities.ActivityFormat
import io.fitplatform.shared.joinedBy
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.calendar_about
import io.fitplatform.shared.resources.per_100m
import io.fitplatform.shared.resources.per_100yd
import io.fitplatform.shared.resources.per_km
import io.fitplatform.shared.resources.per_mile
import io.fitplatform.shared.resources.range_to
import io.fitplatform.shared.resources.repeat_of
import io.fitplatform.shared.resources.step_cooldown
import io.fitplatform.shared.resources.step_go
import io.fitplatform.shared.resources.step_jog
import io.fitplatform.shared.resources.step_other
import io.fitplatform.shared.resources.step_recovery
import io.fitplatform.shared.resources.step_rest
import io.fitplatform.shared.resources.step_run
import io.fitplatform.shared.resources.step_until_hr_above
import io.fitplatform.shared.resources.step_until_hr_below
import io.fitplatform.shared.resources.step_until_lap
import io.fitplatform.shared.resources.step_walk
import io.fitplatform.shared.resources.step_warmup
import io.fitplatform.shared.resources.target_easy
import io.fitplatform.shared.resources.target_none
import io.fitplatform.shared.resources.target_zone
import io.fitplatform.shared.resources.value_bpm
import io.fitplatform.shared.resources.value_reps
import io.fitplatform.shared.resources.value_seconds
import io.fitplatform.shared.uiText
import org.jetbrains.compose.resources.StringResource

/** A workout's steps in the app's own short words, piece by piece: how long, what for, how fast. */
internal object WorkoutWords {

    /** "800 m", "10 min", "45 s", "12 reps", "until you press Lap". */
    fun length(d: StepDuration): UiText = when (d) {
        is StepDuration.Time -> if (d.seconds < 60) uiText(Res.string.value_seconds, d.seconds) else UiText.Plain(WorkoutText.time(d.seconds))
        is StepDuration.Distance -> UiText.Plain(WorkoutText.distance(d.meters))
        is StepDuration.Reps -> uiText(Res.string.value_reps, d.count)
        StepDuration.LapButton -> uiText(Res.string.step_until_lap)
        is StepDuration.HeartRateBelow -> uiText(Res.string.step_until_hr_below, d.bpm)
        is StepDuration.HeartRateAbove -> uiText(Res.string.step_until_hr_above, d.bpm)
    }

    /** "Warm up", "Run", "Jog". */
    /** What a step says to do: one with the note [WorkoutStep.WALK] is walked. */
    fun purpose(step: WorkoutStep.Single, sport: Sport): StringResource = if (step.notes == WorkoutStep.WALK) Res.string.step_walk else purpose(step.intent, sport)

    fun purpose(intent: StepIntent, sport: Sport): StringResource = when (intent) {
        StepIntent.WARMUP -> Res.string.step_warmup
        StepIntent.ACTIVE -> if (sport == Sport.RUNNING) Res.string.step_run else Res.string.step_go
        StepIntent.RECOVERY -> if (sport == Sport.RUNNING) Res.string.step_jog else Res.string.step_recovery
        StepIntent.REST -> Res.string.step_rest
        StepIntent.COOLDOWN -> Res.string.step_cooldown
        StepIntent.OTHER -> Res.string.step_other
    }

    /** "4:05 to 4:15", "zone 2", "140 to 155 bpm"; null without a target. The unit of a pace is [paceUnit]. */
    fun target(target: StepTarget, sport: Sport, units: UnitSystem): UiText? = when (target) {
        StepTarget.Open -> null
        is StepTarget.Pace -> {
            val factor = when {
                sport == Sport.SWIMMING && units == UnitSystem.METRIC -> 0.1
                sport == Sport.SWIMMING -> 0.09144
                units == UnitSystem.METRIC -> 1.0
                else -> Units.METERS_PER_MILE / 1000
            }
            range(Units.formatDuration(target.fastestSecondsPerKm * factor), Units.formatDuration(target.slowestSecondsPerKm * factor))
        }
        is StepTarget.HeartRateZone -> uiText(Res.string.target_zone, target.zone)
        is StepTarget.HeartRate -> uiText(Res.string.value_bpm, range(target.minBpm.toString(), target.maxBpm.toString()))
        else -> WorkoutText.target(target, sport, units)?.let { UiText.Plain(it) }
    }

    /** "150 to 165". */
    fun beatRange(zone: HeartRateZoneDto): UiText = range(zone.minBpm.toString(), zone.maxBpm.toString())

    /** A zone's beats: "150 to 165 bpm". */
    fun beats(zone: HeartRateZoneDto): UiText = uiText(Res.string.value_bpm, beatRange(zone))

    /** The beats a target's zone stands for; null for any other target, or when the zones aren't known. */
    fun beats(target: StepTarget, zones: List<HeartRateZoneDto>): UiText? =
        (target as? StepTarget.HeartRateZone)?.let { t -> zones.firstOrNull { it.zone == t.zone } }?.let(::beats)

    /** The same, or what a step without one is: easy where it is for recovering, else free. */
    fun targetOrNone(step: WorkoutStep.Single, sport: Sport, units: UnitSystem): UiText = target(step.target, sport, units)
        ?: uiText(if (step.intent == StepIntent.ACTIVE || step.intent == StepIntent.OTHER) Res.string.target_none else Res.string.target_easy)

    fun paceUnit(sport: Sport, units: UnitSystem): UiText = uiText(
        when {
            sport == Sport.SWIMMING -> if (units == UnitSystem.IMPERIAL) Res.string.per_100yd else Res.string.per_100m
            units == UnitSystem.IMPERIAL -> Res.string.per_mile
            else -> Res.string.per_km
        },
    )

    private fun range(low: String, high: String): UiText = if (low == high) UiText.Plain(low) else uiText(Res.string.range_to, low, high)

    /** The step the workout is about: its longest active one, repeats counted together. */
    fun main(steps: List<WorkoutStep>, times: Int = 1): WorkoutStep.Single? {
        fun longest(list: List<WorkoutStep>, times: Int): Pair<WorkoutStep.Single, Int>? = list.mapNotNull { s ->
            when (s) {
                is WorkoutStep.Single -> if (s.intent == StepIntent.ACTIVE) s to seconds(s.duration) * times else null
                is WorkoutStep.Repeat -> longest(s.steps, times * s.count)
            }
        }.maxByOrNull { it.second }
        return longest(steps, times)?.first
    }

    /** Roughly how long a step takes, only to draw it: [WorkoutBars] and [main] compare steps with it. */
    fun seconds(d: StepDuration): Int = when (d) {
        is StepDuration.Time -> d.seconds
        is StepDuration.Distance -> d.meters * 330 / 1000
        is StepDuration.Reps -> d.count * 4
        else -> 120
    }

    /** "5 × 800 m", "2 km": a top-level entry as a label. */
    fun label(step: WorkoutStep): UiText = when (step) {
        is WorkoutStep.Single -> length(step.duration)
        is WorkoutStep.Repeat -> (main(step.steps) ?: step.steps.filterIsInstance<WorkoutStep.Single>().firstOrNull())
            ?.let { uiText(Res.string.repeat_of, step.count, length(it.duration)) } ?: UiText.Plain("${step.count} ×")
    }

    /** "Squats, Calf raises, Plank": what a strength session is made of. */
    private fun exercises(d: WorkoutDefinition): UiText? = d.blocks().flatten().filter { it.intent == StepIntent.ACTIVE }.mapNotNull { it.notes?.substringBefore(',') }.distinct()
        .takeIf { it.isNotEmpty() }?.let { all -> UiText.Plain(all.joinToString(", ")) }

    /** "Long run, 14 km"; a name alone when its size isn't known. */
    fun nameAndSize(w: PlannedWorkout, units: UnitSystem): UiText = listOfNotNull(UiText.Plain(w.definition.name), size(w, units)).joinedBy(", ")

    /** "14 km", or "45 min" for one that goes by time. */
    fun size(w: PlannedWorkout, units: UnitSystem): UiText? = distance(w, units) ?: w.estimate.durationSeconds?.let { TrainingFormat.hoursMinutes(it) }

    private fun distance(w: PlannedWorkout, units: UnitSystem): UiText? = w.estimate.distanceMeters?.takeIf { it > 0 }?.let { ActivityFormat.distanceRound(it.toDouble(), units) }

    /** "4:05 to 4:15 per km, about 41 min": what to do, and how long it takes; without what [size] says already. */
    fun besideSize(w: PlannedWorkout, units: UnitSystem): UiText? {
        if (w.definition.sport == Sport.STRENGTH) return exercises(w.definition)
        val time = w.estimate.durationSeconds?.takeIf { distance(w, units) != null }?.let { uiText(Res.string.calendar_about, TrainingFormat.hoursMinutes(it)) }
        return listOfNotNull(target(w, units), time).takeIf { it.isNotEmpty() }?.joinedBy(", ")
    }

    private fun target(w: PlannedWorkout, units: UnitSystem): UiText? {
        val sport = w.definition.sport
        val main = main(w.definition.steps) ?: return null
        return target(main.target, sport, units)?.let { if (main.target is StepTarget.Pace) listOf(it, paceUnit(sport, units)).joinedBy(" ") else it }
    }

    /** The same, with the distance when there is nothing else to aim for. */
    fun line(w: PlannedWorkout, units: UnitSystem): UiText {
        if (w.definition.sport == Sport.STRENGTH) exercises(w.definition)?.let { return it }
        val target = target(w, units)
        val e = w.estimate
        return listOfNotNull(
            target,
            e.distanceMeters?.takeIf { target == null }?.let { ActivityFormat.distanceRound(it.toDouble(), units) },
            e.durationSeconds?.let { uiText(Res.string.calendar_about, TrainingFormat.hoursMinutes(it)) },
        ).joinedBy(", ")
    }
}

/** Beside the running: it has no distance and doesn't count as a run. */
internal val PlannedWorkout.isStrength: Boolean get() = definition.sport == Sport.STRENGTH

/** The definition's steps as they are done, with their place in the workout's top level. */
internal fun WorkoutDefinition.blocks(): List<List<WorkoutStep.Single>> {
    fun flat(step: WorkoutStep): List<WorkoutStep.Single> = when (step) {
        is WorkoutStep.Single -> listOf(step)
        is WorkoutStep.Repeat -> step.steps.flatMap { flat(it) }.let { once -> List(step.count.coerceIn(0, 100)) { once }.flatten() }
    }
    return steps.map { flat(it) }
}
