package io.fitplatform.contracts.workout

import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.error.FieldError

/**
 * The rules for a [WorkoutDefinition], shared by the app (feedback while editing) and the server (authoritative).
 * Returns an empty list when the workout is valid. Fields are paths such as `steps[1].steps[0].target`.
 *
 * It rejects what cannot work: a pace target on a strength set, a repeat nested deeper than [MAX_REPEAT_DEPTH],
 * a heart-rate range whose low end is above its high end. These are the platform's own limits; what a given
 * watch supports is the converter's job (Phase 5), which reports unsupported steps instead of dropping them.
 */
object WorkoutValidation {
    const val NAME_MAX = 80
    const val DESCRIPTION_MAX = 2000
    const val NOTES_MAX = 500

    /** A repeat may contain a repeat (e.g. sets of intervals), but no deeper. */
    const val MAX_REPEAT_DEPTH = 2

    /** Steps and repeats as written. */
    const val MAX_STEPS = 50

    /** Steps once repeats are expanded: what the athlete does. */
    const val MAX_EXPANDED_STEPS = 400

    const val REPEAT_MIN = 2
    const val REPEAT_MAX = 99
    const val TIME_MAX_S = 12 * 3600
    const val DISTANCE_MAX_M = 300_000
    const val REPS_MAX = 1000
    const val BPM_MIN = 30
    const val BPM_MAX = 250
    const val PACE_MIN_S_PER_KM = 60
    const val PACE_MAX_S_PER_KM = 3600
    const val PACE_TOLERANCE_MAX_S = 300
    const val SPEED_MAX_MPS = 30.0
    const val CADENCE_MAX = 300
    const val POWER_MAX_W = 3000
    const val ZONES = 5

    /** Sports a structured workout can be written for. A multisport workout is one workout per leg. */
    val WORKOUT_SPORTS: Set<Sport> = Sport.entries.toSet() - Sport.MULTISPORT

    private val PACED_SPORTS = setOf(Sport.RUNNING, Sport.WALKING, Sport.HIKING, Sport.CYCLING, Sport.SWIMMING, Sport.OTHER)
    private val POWER_SPORTS = setOf(Sport.RUNNING, Sport.CYCLING, Sport.OTHER)

    fun validate(definition: WorkoutDefinition): List<FieldError> = buildList {
        val sport = definition.sport
        if (definition.schemaVersion != WorkoutDefinition.CURRENT_SCHEMA_VERSION) {
            add(FieldError("schemaVersion", "UNSUPPORTED_VERSION", "This app reads workout format ${WorkoutDefinition.CURRENT_SCHEMA_VERSION}, not ${definition.schemaVersion}. Update the app."))
            return@buildList
        }
        if (sport !in WORKOUT_SPORTS) {
            add(FieldError("sport", "NOT_SUPPORTED", "Plan a multisport session as one workout per sport"))
        }
        val name = definition.name.trim()
        when {
            name.isEmpty() -> add(FieldError("name", "REQUIRED", "Give the workout a name"))
            name.length > NAME_MAX -> add(FieldError("name", "TOO_LONG", "Use at most $NAME_MAX characters"))
        }
        if ((definition.description?.length ?: 0) > DESCRIPTION_MAX) {
            add(FieldError("description", "TOO_LONG", "Use at most $DESCRIPTION_MAX characters"))
        }
        if (definition.steps.isEmpty()) {
            add(FieldError("steps", "REQUIRED", "Add at least one step"))
            return@buildList
        }
        val written = countWritten(definition.steps)
        if (written > MAX_STEPS) {
            add(FieldError("steps", "TOO_MANY_STEPS", "Use at most $MAX_STEPS steps and repeats (this has $written)"))
        }
        if (countExpanded(definition.steps) > MAX_EXPANDED_STEPS) {
            add(FieldError("steps", "TOO_MANY_STEPS", "Repeats expand to more than $MAX_EXPANDED_STEPS steps"))
        }
        steps(definition.steps, "steps", depth = 0, sport)
    }

    private fun MutableList<FieldError>.steps(steps: List<WorkoutStep>, path: String, depth: Int, sport: Sport) {
        steps.forEachIndexed { i, step ->
            val at = "$path[$i]"
            when (step) {
                is WorkoutStep.Single -> single(step, at, sport)
                is WorkoutStep.Repeat -> {
                    if (depth + 1 > MAX_REPEAT_DEPTH) {
                        add(FieldError(at, "TOO_DEEP", "Repeats can be nested only $MAX_REPEAT_DEPTH deep"))
                        return@forEachIndexed
                    }
                    if (step.count !in REPEAT_MIN..REPEAT_MAX) {
                        add(FieldError("$at.count", "OUT_OF_RANGE", "Repeat $REPEAT_MIN to $REPEAT_MAX times"))
                    }
                    if (step.steps.isEmpty()) {
                        add(FieldError("$at.steps", "REQUIRED", "Add at least one step to repeat"))
                    }
                    steps(step.steps, "$at.steps", depth + 1, sport)
                }
            }
        }
    }

    private fun MutableList<FieldError>.single(step: WorkoutStep.Single, at: String, sport: Sport) {
        if ((step.notes?.length ?: 0) > NOTES_MAX) add(FieldError("$at.notes", "TOO_LONG", "Use at most $NOTES_MAX characters"))
        val strength = sport == Sport.STRENGTH
        val d = "$at.duration"
        when (val duration = step.duration) {
            is StepDuration.Time -> range("$d.seconds", duration.seconds, 1, TIME_MAX_S, "seconds")
            is StepDuration.Distance ->
                if (strength) notForSport(d, "A strength workout can't have a distance step") else range("$d.meters", duration.meters, 1, DISTANCE_MAX_M, "m")
            StepDuration.LapButton -> Unit
            is StepDuration.HeartRateBelow -> range("$d.bpm", duration.bpm, BPM_MIN, BPM_MAX, "bpm")
            is StepDuration.HeartRateAbove -> range("$d.bpm", duration.bpm, BPM_MIN, BPM_MAX, "bpm")
            is StepDuration.Reps ->
                if (!strength) notForSport(d, "Only strength workouts count reps") else range("$d.count", duration.count, 1, REPS_MAX, "reps")
        }
        val t = "$at.target"
        when (val target = step.target) {
            StepTarget.Open -> Unit
            is StepTarget.Pace -> when {
                sport !in PACED_SPORTS -> notForSport(t, "A ${sport.label()} workout can't have a pace target")
                else -> {
                    range("$t.secondsPerKm", target.secondsPerKm, PACE_MIN_S_PER_KM, PACE_MAX_S_PER_KM, "seconds per km")
                    if (target.toleranceSeconds < 0 || target.toleranceSeconds > PACE_TOLERANCE_MAX_S || target.toleranceSeconds >= target.secondsPerKm) {
                        add(FieldError("$t.toleranceSeconds", "OUT_OF_RANGE", "Use a tolerance of 0 to $PACE_TOLERANCE_MAX_S seconds, less than the pace"))
                    }
                }
            }
            is StepTarget.Speed -> when {
                sport !in PACED_SPORTS -> notForSport(t, "A ${sport.label()} workout can't have a speed target")
                !(target.minMps > 0 && target.maxMps <= SPEED_MAX_MPS) ->
                    add(FieldError(t, "OUT_OF_RANGE", "Use speeds above 0 and up to ${SPEED_MAX_MPS.toInt()} m/s"))
                target.minMps > target.maxMps -> lowAboveHigh(t)
            }
            is StepTarget.HeartRate -> pair(t, target.minBpm, target.maxBpm, BPM_MIN, BPM_MAX, "bpm")
            is StepTarget.HeartRateZone -> range("$t.zone", target.zone, 1, ZONES, "")
            is StepTarget.Cadence ->
                if (strength) notForSport(t, "A strength workout can't have a cadence target") else pair(t, target.min, target.max, 1, CADENCE_MAX, "per minute")
            is StepTarget.Power ->
                if (sport !in POWER_SPORTS) notForSport(t, "A ${sport.label()} workout can't have a power target") else pair(t, target.minWatts, target.maxWatts, 1, POWER_MAX_W, "W")
        }
    }

    private fun MutableList<FieldError>.range(field: String, v: Int, min: Int, max: Int, unit: String) {
        if (v !in min..max) add(FieldError(field, "OUT_OF_RANGE", "Enter a value from $min to $max${if (unit.isEmpty()) "" else " $unit"}"))
    }

    private fun MutableList<FieldError>.pair(field: String, low: Int, high: Int, min: Int, max: Int, unit: String) {
        when {
            low !in min..max || high !in min..max -> add(FieldError(field, "OUT_OF_RANGE", "Use values from $min to $max $unit"))
            low > high -> lowAboveHigh(field)
        }
    }

    private fun MutableList<FieldError>.lowAboveHigh(field: String) =
        add(FieldError(field, "INVALID_RANGE", "The low end must not be above the high end"))

    private fun MutableList<FieldError>.notForSport(field: String, message: String) =
        add(FieldError(field, "NOT_FOR_SPORT", message))

    private fun Sport.label() = name.lowercase()

    private fun countWritten(steps: List<WorkoutStep>): Int = steps.sumOf {
        when (it) {
            is WorkoutStep.Single -> 1
            is WorkoutStep.Repeat -> 1 + countWritten(it.steps)
        }
    }

    /** Overflow-safe: stops counting once past the limit, however large the repeat counts. */
    private fun countExpanded(steps: List<WorkoutStep>): Long {
        var total = 0L
        for (step in steps) {
            total += when (step) {
                is WorkoutStep.Single -> 1L
                is WorkoutStep.Repeat ->
                    step.count.coerceIn(0, REPEAT_MAX + 1).toLong() * countExpanded(step.steps).coerceAtMost(MAX_EXPANDED_STEPS + 1L)
            }
            if (total > MAX_EXPANDED_STEPS) return total
        }
        return total
    }
}
