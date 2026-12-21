package io.fitplatform.backend.training.matching

import io.fitplatform.backend.training.HrZones
import io.fitplatform.backend.activity.ActivityMetrics
import io.fitplatform.contracts.api.activity.LapDto
import io.fitplatform.contracts.api.plan.ComparisonNote
import io.fitplatform.contracts.api.plan.ComplianceSummaryDto
import io.fitplatform.contracts.api.plan.RepeatResultDto
import io.fitplatform.contracts.api.plan.StepActualDto
import io.fitplatform.contracts.api.plan.StepAlignment
import io.fitplatform.contracts.api.plan.StepComparisonDto
import io.fitplatform.contracts.api.plan.TargetCheckGap
import io.fitplatform.contracts.api.plan.TargetMetric
import io.fitplatform.contracts.api.plan.TargetRangeDto
import io.fitplatform.contracts.workout.StepDuration
import io.fitplatform.contracts.workout.StepTarget
import io.fitplatform.contracts.workout.WorkoutDefinition
import io.fitplatform.contracts.workout.WorkoutStep
import kotlinx.serialization.Serializable
import kotlin.math.max
import kotlin.math.round
import kotlin.math.roundToInt
import kotlin.time.Instant

/**
 * A recorded activity as the comparison needs it. Sample columns line up with [time] (seconds from [startAt]) and
 * are NaN where nothing was recorded.
 */
class Recording(
    val startAt: Instant,
    val timerS: Double?,
    val elapsedS: Double?,
    val distanceM: Double?,
    val laps: List<LapDto>,
    val time: DoubleArray = DoubleArray(0),
    val distance: DoubleArray? = null,
    val speed: DoubleArray? = null,
    val hr: DoubleArray? = null,
    val cadence: DoubleArray? = null,
    val power: DoubleArray? = null,
)

/** A workout compared with the activity that completed it, as stored with the workout. */
@Serializable
class Compliance(
    val summary: ComplianceSummaryDto,
    val steps: List<StepComparisonDto>,
    val repeats: List<RepeatResultDto>,
    val notes: List<ComparisonNote>,
)

/**
 * Compares a planned workout with a recording, step by step (docs/04 §4.5, step 4).
 *
 * Steps are lined up with the recording in the first way that works:
 * 1. A one-step workout is the whole recording.
 * 2. One lap per step (or one more, after the last step): the watch ran the workout, or a lap was pressed at each
 *    step. Laps the watch makes on its own every km or mile are not steps.
 * 3. Every step is a time or a distance: each is cut from the recording in order, by timer time or distance.
 * Otherwise the steps are not lined up, and only the whole activity is compared.
 *
 * Everything actual is measured (lap values, or samples); time on target is calculated from the samples. Nothing
 * missing is filled in.
 */
object WorkoutComparator {

    /** A time or distance step is done at 90 % of what was planned: stopping a few metres short still counts. */
    const val DONE_SHARE = 0.9

    /** Time on target needs the target's metric recorded for at least half of the step. */
    const val MIN_READINGS_SHARE = 0.5

    /** Pace is checked over ± 5 s, so single GPS readings do not decide it. */
    const val PACE_SMOOTHING_S = 5.0

    /** A pace target without tolerance is checked at ± 5 s/km, about what GPS pace holds. */
    const val MIN_PACE_TOLERANCE_S = 5

    /** Laps the watch makes on its own (every km, mile or position), not when a step ends. */
    private val AUTO_LAP_TRIGGERS = setOf("DISTANCE", "TIME", "POSITION_START", "POSITION_LAP", "POSITION_WAYPOINT", "POSITION_MARKED")

    private class Planned(val step: WorkoutStep.Single, val stepIndex: Int, val iteration: Int?)

    /** A stretch of samples, by index, both ends included; each sample stands for the time since the previous one. */
    private class Window(val from: Int, val to: Int)

    /** True when the laps are one per step: the strongest sign that this recording is this workout. */
    fun stepsInLaps(definition: WorkoutDefinition, laps: List<LapDto>): Boolean = lapsFit(expand(definition).size, laps)

    /** [zones] are Garmin's, which heart rate zone targets go by when given; otherwise [maxHr] decides them. */
    /** What heart rate zone targets go by. */
    private class Hr(val maxHr: Int?, val zones: HrZones?)

    fun compare(definition: WorkoutDefinition, rec: Recording, maxHr: Int?, zones: HrZones? = null): Compliance {
        val hr = Hr(maxHr, zones)
        val planned = expand(definition)
        val notes = mutableListOf<ComparisonNote>()
        val samples = Samples(rec)
        if (rec.time.isEmpty()) notes += ComparisonNote.NO_SAMPLES

        val alignment = when {
            planned.size == 1 -> StepAlignment.WHOLE
            lapsFit(planned.size, rec.laps) -> StepAlignment.LAPS
            rec.time.isEmpty() -> StepAlignment.NONE
            planned.all { it.step.duration is StepDuration.Time || it.step.duration is StepDuration.Distance } ->
                if (planned.any { it.step.duration is StepDuration.Distance } && samples.distance == null) {
                    notes += ComparisonNote.NO_DISTANCE
                    StepAlignment.NONE
                } else {
                    StepAlignment.DURATIONS
                }
            else -> StepAlignment.NONE
        }
        if (alignment == StepAlignment.LAPS && rec.laps.size > planned.size) notes += ComparisonNote.EXTRA_LAP

        val steps = when (alignment) {
            StepAlignment.WHOLE -> listOf(whole(planned.single(), rec, samples, hr))
            StepAlignment.LAPS -> planned.mapIndexed { i, p -> byLap(i, p, rec.laps[i], rec, samples, hr) }
            StepAlignment.DURATIONS -> byDurations(planned, samples, hr, notes)
            StepAlignment.NONE -> emptyList()
        }
        val measured = steps.filter { it.second != null }
        val covered = measured.sumOf { it.second!! }
        val summary = ComplianceSummaryDto(
            alignment = alignment,
            stepsPlanned = planned.size,
            stepsCompleted = if (alignment == StepAlignment.NONE) null else steps.count { it.first.completed },
            inTargetPercent = if (covered > 0) (measured.sumOf { it.first.inTargetPercent!! * it.second!! } / covered).roundToInt() else null,
            durationSeconds = rec.timerS ?: rec.elapsedS,
            distanceMeters = rec.distanceM,
        )
        return Compliance(summary, steps.map { it.first }, repeats(definition, steps.map { it.first }), notes)
    }

    // ── Lining up ─────────────────────────────────────────────────

    private fun expand(definition: WorkoutDefinition): List<Planned> = buildList {
        definition.steps.forEachIndexed { i, step ->
            when (step) {
                is WorkoutStep.Single -> add(Planned(step, i, null))
                is WorkoutStep.Repeat -> {
                    val inner = flatten(step.steps)
                    for (k in 1..step.count.coerceAtLeast(0)) inner.forEach { add(Planned(it, i, k)) }
                }
            }
        }
    }

    private fun flatten(steps: List<WorkoutStep>): List<WorkoutStep.Single> = steps.flatMap { step ->
        when (step) {
            is WorkoutStep.Single -> listOf(step)
            is WorkoutStep.Repeat -> List(step.count.coerceAtLeast(0)) { flatten(step.steps) }.flatten()
        }
    }

    private fun lapsFit(steps: Int, laps: List<LapDto>): Boolean {
        if (steps < 2 || (laps.size != steps && laps.size != steps + 1)) return false
        if (laps.any { it.workoutStepIndex != null }) return true
        return !laps.dropLast(1).all { it.trigger in AUTO_LAP_TRIGGERS }
    }

    /** A step and the seconds its time on target covers (null without one). */
    private fun whole(p: Planned, rec: Recording, s: Samples, hr: Hr): Pair<StepComparisonDto, Double?> {
        val window = if (s.size > 0) Window(0, s.size - 1) else null
        val duration = rec.timerS ?: rec.elapsedS ?: window?.let { s.timerBetween(it) } ?: 0.0
        val distance = rec.distanceM ?: window?.let { s.distanceBetween(it) }
        val actual = StepActualDto(
            startOffsetSeconds = 0.0,
            durationSeconds = round1(duration),
            distanceMeters = distance?.let(::round1),
            avgSpeedMps = speedOf(distance, duration),
            avgHr = window?.let { s.average(s.hr, it) }?.roundToInt(),
            avgCadence = window?.let { s.average(s.cadence, it) }?.let(::round1),
            avgPower = window?.let { s.average(s.power, it) }?.roundToInt(),
        )
        return step(0, p, actual, window, s, hr, done(p.step.duration, actual, lapEnded = true))
    }

    private fun byLap(i: Int, p: Planned, lap: LapDto, rec: Recording, s: Samples, hr: Hr): Pair<StepComparisonDto, Double?> {
        val start = (lap.startAt - rec.startAt).inWholeMilliseconds / 1000.0
        val end = start + (lap.elapsedS ?: rec.laps.getOrNull(i + 1)?.let { (it.startAt - lap.startAt).inWholeMilliseconds / 1000.0 } ?: 0.0)
        val window = s.window(start, end)
        val duration = lap.timerS ?: lap.elapsedS ?: window?.let { s.timerBetween(it) } ?: 0.0
        val distance = lap.distanceM ?: window?.let { s.distanceBetween(it) }
        val actual = StepActualDto(
            startOffsetSeconds = round1(start),
            durationSeconds = round1(duration),
            distanceMeters = distance?.let(::round1),
            avgSpeedMps = lap.avgSpeedMps?.let(::round3) ?: speedOf(distance, duration),
            avgHr = lap.avgHr ?: window?.let { s.average(s.hr, it) }?.roundToInt(),
            avgCadence = (lap.avgCadence ?: window?.let { s.average(s.cadence, it) })?.let(::round1),
            avgPower = window?.let { s.average(s.power, it) }?.roundToInt(),
        )
        return step(i, p, actual, window, s, hr, done(p.step.duration, actual, lapEnded = true))
    }

    private fun byDurations(planned: List<Planned>, s: Samples, hr: Hr, notes: MutableList<ComparisonNote>): List<Pair<StepComparisonDto, Double?>> {
        val last = s.size - 1
        var cursor = 0
        var endedEarly = false
        return planned.mapIndexed { i, p ->
            if (cursor >= last) {
                endedEarly = true
                return@mapIndexed StepComparisonDto(i, p.stepIndex, p.iteration, p.step.intent, p.step.duration, p.step.target, completed = false) to null
            }
            val from = cursor
            val end = when (val d = p.step.duration) {
                is StepDuration.Time -> s.firstFrom(from) { s.timer[it] - s.timer[from] >= d.seconds }
                is StepDuration.Distance -> s.firstFrom(from) { s.distance!![it] - s.distance[from] >= d.meters }
                else -> error("only time and distance steps are cut by duration")
            }
            if (end == null) endedEarly = true
            cursor = end ?: last
            val window = Window(from, cursor)
            val duration = s.timerBetween(window)
            val distance = s.distanceBetween(window)
            val actual = StepActualDto(
                startOffsetSeconds = round1(s.time[from]),
                durationSeconds = round1(duration),
                distanceMeters = distance?.let(::round1),
                avgSpeedMps = speedOf(distance, duration),
                avgHr = s.average(s.hr, window)?.roundToInt(),
                avgCadence = s.average(s.cadence, window)?.let(::round1),
                avgPower = s.average(s.power, window)?.roundToInt(),
            )
            step(i, p, actual, window, s, hr, done(p.step.duration, actual, lapEnded = false))
        }.also { if (endedEarly) notes += ComparisonNote.ENDED_EARLY }
    }

    private fun done(duration: StepDuration, actual: StepActualDto, lapEnded: Boolean): Boolean = when (duration) {
        is StepDuration.Time -> actual.durationSeconds >= DONE_SHARE * duration.seconds
        is StepDuration.Distance -> actual.distanceMeters?.let { it >= DONE_SHARE * duration.meters } ?: lapEnded
        // Ends on the lap button, a heart rate or reps: its lap ending is all there is to go by.
        else -> lapEnded
    }

    private fun repeats(definition: WorkoutDefinition, steps: List<StepComparisonDto>): List<RepeatResultDto> {
        if (steps.isEmpty()) return emptyList()
        return definition.steps.mapIndexedNotNull { i, step ->
            if (step !is WorkoutStep.Repeat) return@mapIndexedNotNull null
            val done = steps.filter { it.stepIndex == i }.groupBy { it.iteration }.count { (_, inIteration) -> inIteration.all { it.completed } }
            RepeatResultDto(i, step.count, done)
        }
    }

    // ── Targets ───────────────────────────────────────────────────

    private class Range(val dto: TargetRangeDto) {
        private val min = dto.min ?: Double.NEGATIVE_INFINITY
        private val max = dto.max ?: Double.POSITIVE_INFINITY

        fun contains(v: Double) = v in min..max
    }

    private fun range(target: StepTarget, hr: Hr): Range? = when (target) {
        StepTarget.Open -> null
        is StepTarget.Pace -> {
            val tolerance = max(target.toleranceSeconds, MIN_PACE_TOLERANCE_S)
            val fastest = target.secondsPerKm - tolerance
            Range(TargetRangeDto(TargetMetric.SPEED, round3(1000.0 / (target.secondsPerKm + tolerance)), if (fastest > 0) round3(1000.0 / fastest) else null))
        }
        is StepTarget.Speed -> Range(TargetRangeDto(TargetMetric.SPEED, target.minMps, target.maxMps))
        is StepTarget.HeartRate -> Range(TargetRangeDto(TargetMetric.HEART_RATE, target.minBpm.toDouble(), target.maxBpm.toDouble()))
        // Garmin's zones when known, as the watch has them.
        is StepTarget.HeartRateZone -> if (hr.zones != null) {
            Range(TargetRangeDto(TargetMetric.HEART_RATE, hr.zones.low(target.zone).toDouble(), if (target.zone >= 5) null else hr.zones.high(target.zone)?.toDouble()))
        } else hr.maxHr?.takeIf { it > 0 }?.let {
            // The zones of WorkoutEstimator.zoneOfMaxHr: zone z is 40 + 10z to 50 + 10z % of max heart rate.
            Range(TargetRangeDto(TargetMetric.HEART_RATE, round1((0.4 + 0.1 * target.zone) * it), if (target.zone >= 5) null else round1((0.5 + 0.1 * target.zone) * it)))
        }
        is StepTarget.Cadence -> Range(TargetRangeDto(TargetMetric.CADENCE, target.min.toDouble(), target.max.toDouble()))
        is StepTarget.Power -> Range(TargetRangeDto(TargetMetric.POWER, target.minWatts.toDouble(), target.maxWatts.toDouble()))
    }

    private fun step(
        i: Int,
        p: Planned,
        actual: StepActualDto,
        window: Window?,
        s: Samples,
        hr: Hr,
        completed: Boolean,
    ): Pair<StepComparisonDto, Double?> {
        val range = range(p.step.target, hr)
        var percent: Int? = null
        var covered: Double? = null
        var gap: TargetCheckGap? = null
        when {
            p.step.target == StepTarget.Open -> Unit
            range == null -> gap = TargetCheckGap.NO_MAX_HR
            else -> {
                val series = when (range.dto.metric) {
                    TargetMetric.SPEED -> s.smoothSpeed
                    TargetMetric.HEART_RATE -> s.hr
                    TargetMetric.CADENCE -> s.cadence
                    TargetMetric.POWER -> s.power
                }
                val check = window?.let { s.onTarget(series, it, range) }
                if (check == null || check.second < MIN_READINGS_SHARE * actual.durationSeconds || check.second <= 0) {
                    gap = TargetCheckGap.TOO_FEW_READINGS
                } else {
                    percent = (100 * check.first / check.second).roundToInt()
                    covered = check.second
                }
            }
        }
        val dto = StepComparisonDto(
            index = i,
            stepIndex = p.stepIndex,
            iteration = p.iteration,
            intent = p.step.intent,
            duration = p.step.duration,
            target = p.step.target,
            targetRange = range?.dto,
            actual = actual,
            inTargetPercent = percent,
            inTargetGap = gap,
            completed = completed,
        )
        return dto to covered
    }

    // ── Samples ───────────────────────────────────────────────────

    private class Samples(rec: Recording) {
        val time = rec.time
        val size = time.size
        val hr = rec.hr
        val cadence = rec.cadence
        val power = rec.power

        /** Timer time at each sample: gaps longer than [ActivityMetrics.MAX_GAP_S] are pauses and do not count. */
        val timer = DoubleArray(size).also {
            for (i in 1 until size) {
                val dt = time[i] - time[i - 1]
                it[i] = it[i - 1] + if (dt > 0 && dt <= ActivityMetrics.MAX_GAP_S) dt else 0.0
            }
        }

        /** Distance carried over readings it lacks; null when none was recorded. */
        val distance: DoubleArray? = rec.distance?.takeIf { d -> d.any { it.isFinite() } }?.let { d ->
            var last = d.first { it.isFinite() }
            DoubleArray(size) { i -> (if (d[i].isFinite()) d[i] else last).also { last = it } }
        }

        /** Speed over ± [PACE_SMOOTHING_S], within a stretch without pauses: from distance, else the speed column. */
        val smoothSpeed: DoubleArray? = when {
            distance != null -> DoubleArray(size) { k ->
                val (lo, hi) = around(k)
                if (time[hi] > time[lo]) (distance[hi] - distance[lo]) / (time[hi] - time[lo]) else Double.NaN
            }
            rec.speed != null -> DoubleArray(size) { k ->
                val (lo, hi) = around(k)
                (lo..hi).map { rec.speed[it] }.filter { it.isFinite() }.takeIf { it.isNotEmpty() }?.average() ?: Double.NaN
            }
            else -> null
        }

        private fun around(k: Int): Pair<Int, Int> {
            var lo = k
            while (lo > 0 && time[k] - time[lo - 1] <= PACE_SMOOTHING_S && time[lo] - time[lo - 1] <= ActivityMetrics.MAX_GAP_S) lo--
            var hi = k
            while (hi < size - 1 && time[hi + 1] - time[k] <= PACE_SMOOTHING_S && time[hi + 1] - time[hi] <= ActivityMetrics.MAX_GAP_S) hi++
            return lo to hi
        }

        /** The samples from [start] to [end] seconds; null when none fall there. */
        fun window(start: Double, end: Double): Window? {
            val from = time.indexOfFirst { it >= start }.takeIf { it >= 0 } ?: return null
            val to = time.indexOfLast { it <= end }
            return if (to > from) Window(from, to) else null
        }

        fun firstFrom(from: Int, reached: (Int) -> Boolean): Int? = (from + 1 until size).firstOrNull(reached)

        fun timerBetween(w: Window) = timer[w.to] - timer[w.from]

        fun distanceBetween(w: Window): Double? = distance?.let { it[w.to] - it[w.from] }

        /** Average over the window's timer time; null when nothing was recorded there. */
        fun average(values: DoubleArray?, w: Window): Double? {
            if (values == null) return null
            var sum = 0.0
            var seconds = 0.0
            each(values, w) { v, dt -> sum += v * dt; seconds += dt }
            return if (seconds > 0) sum / seconds else null
        }

        /** Seconds with the value in [range], and seconds with any value, over the window. */
        fun onTarget(values: DoubleArray?, w: Window, range: Range): Pair<Double, Double>? {
            if (values == null) return null
            var inRange = 0.0
            var seconds = 0.0
            each(values, w) { v, dt ->
                seconds += dt
                if (range.contains(v)) inRange += dt
            }
            return inRange to seconds
        }

        private inline fun each(values: DoubleArray, w: Window, f: (Double, Double) -> Unit) {
            for (k in w.from + 1..w.to) {
                val dt = time[k] - time[k - 1]
                if (dt > 0 && dt <= ActivityMetrics.MAX_GAP_S && values[k].isFinite()) f(values[k], dt)
            }
        }
    }

    private fun speedOf(distance: Double?, seconds: Double): Double? =
        if (distance != null && seconds > 0) round3(distance / seconds) else null

    private fun round1(v: Double) = round(v * 10) / 10

    private fun round3(v: Double) = round(v * 1000) / 1000
}
