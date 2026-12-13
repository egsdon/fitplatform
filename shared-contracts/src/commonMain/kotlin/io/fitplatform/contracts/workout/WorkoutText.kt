package io.fitplatform.contracts.workout

import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.contracts.units.Units
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/** One row of a workout shown as a list: a step, or a repeat's header with its steps one level deeper. */
data class StepLine(val depth: Int, val text: String, val intent: StepIntent?)

/**
 * Workouts as text, in the user's units: `10 min warm-up, HR zone 2 · 6 × (1 km @ 4:15–4:25/km, 2 min recovery)
 * · 10 min cool-down`. Paces and speeds follow the unit system; step distances keep the unit they were written in
 * (a 1 km repeat stays "1 km", a 1609 m one is "1 mi"). Swim paces are per 100 m or 100 yd.
 */
object WorkoutText {

    fun summary(definition: WorkoutDefinition, units: UnitSystem): String =
        definition.steps.joinToString(" · ") { step(it, definition.sport, units) }

    fun step(step: WorkoutStep, sport: Sport, units: UnitSystem): String = when (step) {
        is WorkoutStep.Single -> single(step, sport, units)
        is WorkoutStep.Repeat -> "${step.count} × (${step.steps.joinToString(", ") { step(it, sport, units) }})"
    }

    fun lines(definition: WorkoutDefinition, units: UnitSystem): List<StepLine> = buildList {
        fun add(steps: List<WorkoutStep>, depth: Int) {
            for (step in steps) {
                when (step) {
                    is WorkoutStep.Single -> add(StepLine(depth, single(step, definition.sport, units), step.intent))
                    is WorkoutStep.Repeat -> {
                        add(StepLine(depth, "${step.count} ×", null))
                        add(step.steps, depth + 1)
                    }
                }
            }
        }
        add(definition.steps, 0)
    }

    fun single(step: WorkoutStep.Single, sport: Sport, units: UnitSystem): String {
        val intent = intent(step.intent)
        val head = when (val d = step.duration) {
            is StepDuration.Time -> listOfNotNull(time(d.seconds), intent).joinToString(" ")
            is StepDuration.Distance -> listOfNotNull(distance(d.meters), intent).joinToString(" ")
            is StepDuration.Reps -> listOfNotNull("${d.count} reps", intent).joinToString(" ")
            StepDuration.LapButton -> listOfNotNull(intent, "until you press Lap").joinToString(" ")
            is StepDuration.HeartRateBelow -> listOfNotNull(intent, "until HR is below ${d.bpm}").joinToString(" ")
            is StepDuration.HeartRateAbove -> listOfNotNull(intent, "until HR is above ${d.bpm}").joinToString(" ")
        }
        val target = target(step.target, sport, units) ?: return head
        return if (step.target is StepTarget.Pace || step.target is StepTarget.Speed) "$head @ $target" else "$head, $target"
    }

    /** Null for an open target. */
    fun target(target: StepTarget, sport: Sport, units: UnitSystem): String? = when (target) {
        StepTarget.Open -> null
        is StepTarget.Pace -> {
            val (perKmFactor, unit) = paceUnit(sport, units)
            val fast = Units.formatDuration(target.fastestSecondsPerKm * perKmFactor)
            val slow = Units.formatDuration(target.slowestSecondsPerKm * perKmFactor)
            if (fast == slow) "$fast$unit" else "$fast–$slow$unit"
        }
        is StepTarget.Speed -> {
            val (factor, unit) = if (units == UnitSystem.METRIC) 3.6 to "km/h" else 3600 / Units.METERS_PER_MILE to "mph"
            range(oneDecimal(target.minMps * factor), oneDecimal(target.maxMps * factor)) + " $unit"
        }
        is StepTarget.HeartRate -> "HR " + range("${target.minBpm}", "${target.maxBpm}")
        is StepTarget.HeartRateZone -> "HR zone ${target.zone}"
        is StepTarget.Cadence -> range("${target.min}", "${target.max}") + " " + when (sport) {
            Sport.CYCLING -> "rpm"
            Sport.SWIMMING -> "strokes/min"
            else -> "spm"
        }
        is StepTarget.Power -> range("${target.minWatts}", "${target.maxWatts}") + " W"
    }

    /** 45 → "45 s", 600 → "10 min", 5400 → "1 h 30 min", 90 → "1:30". */
    fun time(seconds: Int): String = when {
        seconds < 60 -> "$seconds s"
        seconds % 60 != 0 -> Units.formatDuration(seconds.toDouble())
        seconds < 3600 -> "${seconds / 60} min"
        seconds % 3600 == 0 -> "${seconds / 3600} h"
        else -> "${seconds / 3600} h ${seconds % 3600 / 60} min"
    }

    /** 400 → "400 m", 1000 → "1 km", 21097 → "21.1 km", 1609 → "1 mi". */
    fun distance(meters: Int): String {
        val miles = (meters / Units.METERS_PER_MILE).roundToInt()
        return when {
            miles >= 1 && abs(meters - miles * Units.METERS_PER_MILE) <= 1.0 -> "$miles mi"
            meters % 1000 == 0 -> "${meters / 1000} km"
            meters > 1000 -> "${trimmed(meters / 1000.0)} km"
            else -> "$meters m"
        }
    }

    private fun intent(intent: StepIntent): String? = when (intent) {
        StepIntent.WARMUP -> "warm-up"
        StepIntent.COOLDOWN -> "cool-down"
        StepIntent.RECOVERY -> "recovery"
        StepIntent.REST -> "rest"
        StepIntent.ACTIVE, StepIntent.OTHER -> null
    }

    /** Seconds-per-km multiplier and label for pace in this sport and unit system. */
    private fun paceUnit(sport: Sport, units: UnitSystem): Pair<Double, String> = when {
        sport == Sport.SWIMMING && units == UnitSystem.METRIC -> 0.1 to "/100 m"
        sport == Sport.SWIMMING -> 0.09144 to "/100 yd"
        units == UnitSystem.METRIC -> 1.0 to "/km"
        else -> Units.METERS_PER_MILE / 1000 to "/mi"
    }

    private fun range(low: String, high: String) = if (low == high) low else "$low–$high"

    private fun oneDecimal(v: Double): String {
        val tenths = (v * 10).roundToLong()
        return "${tenths / 10}.${tenths % 10}"
    }

    /** Up to two decimals, trailing zeros dropped: 21.097 → "21.1", 1.5 → "1.5". */
    private fun trimmed(v: Double): String {
        val hundredths = (v * 100).roundToLong()
        val whole = hundredths / 100
        val frac = (hundredths % 100).toString().padStart(2, '0').trimEnd('0')
        return if (frac.isEmpty()) "$whole" else "$whole.$frac"
    }
}
