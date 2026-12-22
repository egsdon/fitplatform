package io.fitplatform.backend.training.fit

import com.garmin.fit.ExerciseCategory
import io.fitplatform.backend.training.HrZones
import com.garmin.fit.BufferEncoder
import com.garmin.fit.DateTime
import com.garmin.fit.File
import com.garmin.fit.FileIdMesg
import com.garmin.fit.Fit
import com.garmin.fit.Intensity
import com.garmin.fit.Manufacturer
import com.garmin.fit.SubSport
import com.garmin.fit.WktStepDuration
import com.garmin.fit.WktStepTarget
import com.garmin.fit.WorkoutMesg
import com.garmin.fit.WorkoutStepMesg
import io.fitplatform.backend.training.matching.WorkoutComparator
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.error.FieldError
import io.fitplatform.contracts.workout.StepDuration
import io.fitplatform.contracts.workout.StepIntent
import io.fitplatform.contracts.workout.StepTarget
import io.fitplatform.contracts.workout.WorkoutDefinition
import io.fitplatform.contracts.workout.WorkoutStep
import java.time.Instant
import java.util.Date
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/**
 * A workout as a FIT workout file, which Garmin watches and bike computers play step by step. Written as Garmin's FIT
 * documentation says ("Workout File" and "Encoding FIT Workout Files" on developer.garmin.com).
 *
 * Nothing is left out quietly: [problems] lists what the format can't say, and such a workout gets no file.
 */
object WorkoutFitFile {
    const val MEDIA_TYPE = "application/vnd.ant.fit"

    /** A FIT text field holds 255 bytes, the last one empty. */
    private const val TEXT_MAX_BYTES = 254

    // Below these, FIT reads a value as a percentage (of max heart rate, of threshold power).
    private const val BPM_OFFSET = 100
    private const val WATTS_OFFSET = 1000

    fun problems(definition: WorkoutDefinition): List<FieldError> = buildList {
        if (definition.sport == Sport.MULTISPORT) add(FieldError("sport", "NOT_SUPPORTED", "A watch file holds one sport"))
        if (definition.sport == Sport.SWIMMING) swimTargets(definition.steps, "steps")
    }

    // In a swim's steps, FIT's target is the stroke, so a pace or heart rate has nowhere to go.
    private fun MutableList<FieldError>.swimTargets(steps: List<WorkoutStep>, path: String) {
        steps.forEachIndexed { i, step ->
            when (step) {
                is WorkoutStep.Single -> if (step.target != StepTarget.Open) {
                    add(FieldError("$path[$i].target", "NOT_SUPPORTED", "A Garmin watch can't take a target for a swim step"))
                }
                is WorkoutStep.Repeat -> swimTargets(step.steps, "$path[$i].steps")
            }
        }
    }

    /**
     * [name] is what the watch lists. [serial] tells the file apart from others, so it must differ per workout.
     * Heart-rate zones are Garmin's [zones] when given, as the watch has them. Otherwise [maxHr] is the athlete's, and
     * without it they are written as percentages of the watch's own maximum.
     */
    fun encode(definition: WorkoutDefinition, name: String, serial: Long, createdAt: Instant, maxHr: Int?, zones: HrZones? = null): ByteArray {
        require(problems(definition).isEmpty()) { "Not every step fits in a FIT workout" }
        val steps = mutableListOf<WorkoutStepMesg>()
        add(definition.steps, steps, maxHr, zones)

        val encoder = BufferEncoder(Fit.ProtocolVersion.V1_0)
        encoder.write(
            FileIdMesg().apply {
                type = File.WORKOUT
                manufacturer = Manufacturer.DEVELOPMENT
                product = 0
                serialNumber = serial
                timeCreated = DateTime(Date.from(createdAt))
            },
        )
        encoder.write(
            WorkoutMesg().apply {
                wktName = text(name)
                val (fitSport, fitSubSport) = sport(definition.sport)
                sport = fitSport
                fitSubSport?.let { subSport = it }
                numValidSteps = steps.size
            },
        )
        steps.forEach(encoder::write)
        return encoder.close()
    }

    /** The combinations Garmin lists as supported on its devices; anything else might not show up on the watch. */
    private fun sport(sport: Sport): Pair<com.garmin.fit.Sport, SubSport?> = when (sport) {
        Sport.RUNNING -> com.garmin.fit.Sport.RUNNING to null
        Sport.CYCLING -> com.garmin.fit.Sport.CYCLING to null
        Sport.SWIMMING -> com.garmin.fit.Sport.SWIMMING to SubSport.LAP_SWIMMING
        Sport.STRENGTH -> com.garmin.fit.Sport.TRAINING to SubSport.STRENGTH_TRAINING
        Sport.WALKING, Sport.HIKING, Sport.OTHER, Sport.MULTISPORT -> com.garmin.fit.Sport.GENERIC to null // "Custom"
    }

    private fun add(steps: List<WorkoutStep>, out: MutableList<WorkoutStepMesg>, maxHr: Int?, zones: HrZones?) {
        for (step in steps) {
            when (step) {
                is WorkoutStep.Single -> out += single(step, out.size, maxHr, zones)
                is WorkoutStep.Repeat ->
                    if (step.steps.any { it is WorkoutStep.Repeat }) {
                        // Garmin's documentation shows no repeat inside a repeat, so the outer one is written out.
                        repeat(step.count) { add(step.steps, out, maxHr, zones) }
                    } else {
                        val from = out.size
                        add(step.steps, out, maxHr, zones)
                        out += WorkoutStepMesg().apply {
                            messageIndex = out.size
                            durationType = WktStepDuration.REPEAT_UNTIL_STEPS_CMPLT
                            durationValue = from.toLong()
                            targetType = WktStepTarget.OPEN
                            targetValue = step.count.toLong()
                        }
                    }
            }
        }
    }

    /** Garmin's kind of exercise for the ones a plan's strength sessions use, so the watch can name and count it. */
    private fun exercise(notes: String): Int? = when (notes.substringBefore(',')) {
        "Squats" -> ExerciseCategory.SQUAT
        "Romanian deadlifts" -> ExerciseCategory.DEADLIFT
        "Calf raises" -> ExerciseCategory.CALF_RAISE
        "Plank", "Side plank" -> ExerciseCategory.PLANK
        "Split squats" -> ExerciseCategory.LUNGE
        "Hip thrusts" -> ExerciseCategory.HIP_RAISE
        "Pogo jumps" -> ExerciseCategory.PLYO
        else -> null
    }

    private fun single(step: WorkoutStep.Single, index: Int, maxHr: Int?, zones: HrZones?) = WorkoutStepMesg().apply {
        messageIndex = index
        step.notes?.takeIf { it.isNotBlank() }?.let {
            notes = text(it)
            if (step.intent == StepIntent.ACTIVE) exercise(it)?.let { category -> exerciseCategory = category }
        }
        intensity = when (step.intent) {
            StepIntent.WARMUP -> Intensity.WARMUP
            StepIntent.ACTIVE -> Intensity.ACTIVE
            StepIntent.RECOVERY -> Intensity.RECOVERY
            StepIntent.REST -> Intensity.REST
            StepIntent.COOLDOWN -> Intensity.COOLDOWN
            StepIntent.OTHER -> Intensity.OTHER
        }
        fun ends(type: WktStepDuration, value: Long?) {
            durationType = type
            value?.let { durationValue = it }
        }
        when (val d = step.duration) {
            is StepDuration.Time -> ends(WktStepDuration.TIME, d.seconds * 1000L) // ms
            is StepDuration.Distance -> ends(WktStepDuration.DISTANCE, d.meters * 100L) // cm
            StepDuration.LapButton -> ends(WktStepDuration.OPEN, null)
            is StepDuration.HeartRateBelow -> ends(WktStepDuration.HR_LESS_THAN, d.bpm + BPM_OFFSET.toLong())
            is StepDuration.HeartRateAbove -> ends(WktStepDuration.HR_GREATER_THAN, d.bpm + BPM_OFFSET.toLong())
            is StepDuration.Reps -> ends(WktStepDuration.REPS, d.count.toLong())
        }
        // A target value of 0 means a range of its own instead of one of the watch's zones.
        fun aim(type: WktStepTarget, low: Long, high: Long) {
            targetType = type
            targetValue = 0
            customTargetValueLow = low
            customTargetValueHigh = high
        }
        when (val t = step.target) {
            StepTarget.Open -> {
                targetType = WktStepTarget.OPEN
                targetValue = 0
            }
            is StepTarget.Pace -> {
                // Without a tolerance the watch still needs a range: the one the comparison uses afterwards.
                val tolerance = max(t.toleranceSeconds, WorkoutComparator.MIN_PACE_TOLERANCE_S)
                aim(WktStepTarget.SPEED, mmPerS(1000.0 / (t.secondsPerKm + tolerance)), mmPerS(1000.0 / (t.secondsPerKm - tolerance)))
            }
            is StepTarget.Speed -> aim(WktStepTarget.SPEED, mmPerS(t.minMps), mmPerS(t.maxMps))
            is StepTarget.HeartRate -> aim(WktStepTarget.HEART_RATE, t.minBpm + BPM_OFFSET.toLong(), t.maxBpm + BPM_OFFSET.toLong())
            is StepTarget.HeartRateZone -> if (zones != null) {
                // Garmin's zones, in beats per minute. Zone 5 without a maximum: 20 above its floor.
                val low = zones.low(t.zone)
                aim(WktStepTarget.HEART_RATE, low + BPM_OFFSET.toLong(), (zones.high(t.zone) ?: (low + 20)) + BPM_OFFSET.toLong())
            } else {
                // The app's zones (StepTarget.HeartRateZone), not the watch's, which can be set differently.
                val low = 40 + 10 * t.zone
                val high = low + 10
                if (maxHr == null) {
                    aim(WktStepTarget.HEART_RATE, low.toLong(), high.toLong())
                } else {
                    fun bpm(percent: Int) = (maxHr * percent / 100.0).roundToInt() + BPM_OFFSET.toLong()
                    aim(WktStepTarget.HEART_RATE, bpm(low), bpm(high))
                }
            }
            is StepTarget.Cadence -> aim(WktStepTarget.CADENCE, t.min.toLong(), t.max.toLong())
            is StepTarget.Power -> aim(WktStepTarget.POWER, t.minWatts + WATTS_OFFSET.toLong(), t.maxWatts + WATTS_OFFSET.toLong())
        }
    }

    private fun mmPerS(mps: Double) = (mps * 1000).roundToLong()

    /** [value] cut to what fits, never in the middle of a character. */
    private fun text(value: String): String {
        val clean = value.trim().replace(Regex("\\s+"), " ")
        if (clean.encodeToByteArray().size <= TEXT_MAX_BYTES) return clean
        var end = clean.length
        while (clean.substring(0, end).encodeToByteArray().size > TEXT_MAX_BYTES - 3) end--
        if (clean[end - 1].isHighSurrogate()) end--
        return clean.substring(0, end).trimEnd() + "…"
    }
}
