package io.fitplatform.backend.training.matching

import io.fitplatform.backend.training.HrZones
import io.fitplatform.contracts.api.activity.LapDto
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.plan.ComparisonNote
import io.fitplatform.contracts.api.plan.RepeatResultDto
import io.fitplatform.contracts.api.plan.StepAlignment
import io.fitplatform.contracts.api.plan.TargetCheckGap
import io.fitplatform.contracts.api.plan.TargetMetric
import io.fitplatform.contracts.api.plan.TargetRangeDto
import io.fitplatform.contracts.workout.StepDuration
import io.fitplatform.contracts.workout.StepIntent
import io.fitplatform.contracts.workout.StepTarget
import io.fitplatform.contracts.workout.WorkoutDefinition
import io.fitplatform.contracts.workout.WorkoutStep
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

class WorkoutComparatorTest {

    private val start = Instant.parse("2026-12-14T06:00:00Z")

    /** [seconds] at a steady [speed] (m/s) and heart rate. */
    private class Block(val seconds: Int, val speed: Double, val hr: Double = 140.0)

    private enum class Laps { PER_BLOCK, AUTO, NONE }

    /**
     * A 1 Hz recording of [blocks]: a lap per block (pressed), or as many laps the watch made every km, or none.
     * [pause] = (block, seconds): the timer stops that long after that block, so no samples are recorded.
     */
    private fun recording(
        blocks: List<Block>,
        laps: Laps = Laps.PER_BLOCK,
        pause: Pair<Int, Int>? = null,
        withDistance: Boolean = true,
        withSamples: Boolean = true,
    ): Recording {
        val time = mutableListOf(0.0)
        val dist = mutableListOf(0.0)
        val speed = mutableListOf(blocks.first().speed)
        val hr = mutableListOf(blocks.first().hr)
        val lapList = mutableListOf<LapDto>()
        var t = 0.0
        var d = 0.0
        var timer = 0.0
        blocks.forEachIndexed { b, block ->
            val lapT = t
            val lapD = d
            val lapTimer = timer
            repeat(block.seconds) {
                t += 1
                d += block.speed
                timer += 1
                time += t
                dist += d
                speed += block.speed
                hr += block.hr
            }
            lapList += LapDto(
                index = b,
                startAt = start + lapT.seconds,
                elapsedS = t - lapT,
                timerS = timer - lapTimer,
                distanceM = d - lapD,
                avgSpeedMps = block.speed,
                avgHr = block.hr.toInt(),
                trigger = if (b == blocks.lastIndex) "SESSION_END" else "MANUAL",
            )
            if (pause?.first == b) {
                // Like a watch: a record when the timer starts again, where it stopped.
                t += pause.second
                time += t
                dist += d
                speed += block.speed
                hr += block.hr
            }
        }
        return Recording(
            startAt = start,
            timerS = timer,
            elapsedS = t,
            distanceM = d,
            laps = when (laps) {
                Laps.PER_BLOCK -> lapList
                // Every km, as many as there are blocks: still not steps.
                Laps.AUTO -> lapList.map { it.copy(trigger = "DISTANCE") }
                Laps.NONE -> emptyList()
            },
            time = if (withSamples) time.toDoubleArray() else DoubleArray(0),
            distance = if (withSamples && withDistance) dist.toDoubleArray() else null,
            speed = if (withSamples && withDistance) speed.toDoubleArray() else null,
            hr = if (withSamples) hr.toDoubleArray() else null,
        )
    }

    private val intervals = WorkoutDefinition(
        sport = Sport.RUNNING,
        name = "4 × 800 m",
        steps = listOf(
            WorkoutStep.Single(StepIntent.WARMUP, StepDuration.Distance(1500), StepTarget.HeartRateZone(2)),
            WorkoutStep.Repeat(
                4,
                listOf(
                    WorkoutStep.Single(StepIntent.ACTIVE, StepDuration.Distance(800), StepTarget.Pace(250, 10)),
                    WorkoutStep.Single(StepIntent.RECOVERY, StepDuration.Distance(400)),
                ),
            ),
            WorkoutStep.Single(StepIntent.COOLDOWN, StepDuration.Distance(1000)),
        ),
    )

    /** The session as run: 1.5 km at 3.0 m/s, 4 × (800 m at 4.0 + 400 m at 2.5), 1 km at 2.5. */
    private val intervalBlocks = buildList {
        add(Block(500, 3.0, 125.0))
        repeat(4) {
            add(Block(200, 4.0, 170.0))
            add(Block(160, 2.5, 150.0))
        }
        add(Block(400, 2.5, 135.0))
    }

    private val fartlek = WorkoutDefinition(
        sport = Sport.RUNNING,
        name = "Fartlek",
        steps = listOf(
            WorkoutStep.Single(StepIntent.WARMUP, StepDuration.Time(600)),
            WorkoutStep.Repeat(
                3,
                listOf(
                    WorkoutStep.Single(StepIntent.ACTIVE, StepDuration.Time(120), StepTarget.Pace(300, 5)),
                    WorkoutStep.Single(StepIntent.RECOVERY, StepDuration.Time(60)),
                ),
            ),
            WorkoutStep.Single(StepIntent.COOLDOWN, StepDuration.Time(300)),
        ),
    )

    @Test
    fun `steps line up with laps, one per step`() {
        val c = WorkoutComparator.compare(intervals, recording(intervalBlocks), maxHr = 190)

        assertEquals(StepAlignment.LAPS, c.summary.alignment)
        assertEquals(10, c.summary.stepsPlanned)
        assertEquals(10, c.summary.stepsCompleted)
        assertEquals(emptyList(), c.notes)
        assertEquals(listOf(RepeatResultDto(stepIndex = 1, planned = 4, completed = 4)), c.repeats)
        assertEquals(7300.0, c.summary.distanceMeters)

        val warmUp = c.steps[0]
        assertEquals(TargetRangeDto(TargetMetric.HEART_RATE, 114.0, 133.0), warmUp.targetRange)
        assertEquals(100, warmUp.inTargetPercent)

        val first = c.steps[1]
        assertEquals(1, first.stepIndex)
        assertEquals(1, first.iteration)
        val actual = first.actual!!
        assertEquals(500.0, actual.startOffsetSeconds)
        assertEquals(200.0, actual.durationSeconds)
        assertEquals(800.0, actual.distanceMeters)
        assertEquals(4.0, actual.avgSpeedMps)
        assertEquals(170, actual.avgHr)
        assertEquals(TargetRangeDto(TargetMetric.SPEED, 3.846, 4.167), first.targetRange)
        // Pace is taken over ± 5 s, so the first 3 and last 4 seconds still carry the slower running around them.
        assertEquals(97, first.inTargetPercent)
        assertEquals(listOf(1, 2, 3, 4), c.steps.filter { it.stepIndex == 1 && it.intent == StepIntent.ACTIVE }.map { it.iteration })
        // Recovery steps have no target.
        assertNull(c.steps[2].targetRange)
        assertNull(c.steps[2].inTargetPercent)
        assertNull(c.steps[2].inTargetGap)
        // Weighted by recorded time: 500 s at 100 % and 4 × 200 s at 97 %.
        assertEquals(98, c.summary.inTargetPercent)
    }

    @Test
    fun `a lap after the last step is left out`() {
        val c = WorkoutComparator.compare(intervals, recording(intervalBlocks + Block(120, 2.0)), maxHr = 190)
        assertEquals(StepAlignment.LAPS, c.summary.alignment)
        assertEquals(listOf(ComparisonNote.EXTRA_LAP), c.notes)
        assertEquals(10, c.steps.size)
        assertEquals(10, c.summary.stepsCompleted)
    }

    @Test
    fun `without a lap per step, time steps are cut by timer time, pauses left out`() {
        val blocks = listOf(Block(300, 2.8), Block(300, 2.8)) +
            List(3) { listOf(Block(120, 3.33), Block(60, 2.5)) }.flatten() + Block(300, 2.6)
        // As many laps as steps, but made by the watch every km: not steps.
        val c = WorkoutComparator.compare(fartlek, recording(blocks, laps = Laps.AUTO, pause = 0 to 60), maxHr = null)

        assertEquals(StepAlignment.DURATIONS, c.summary.alignment)
        assertEquals(8, c.summary.stepsCompleted)
        assertEquals(600.0, c.steps[0].actual!!.durationSeconds)
        // 600 s of timer time plus the 60 s pause.
        assertEquals(660.0, c.steps[1].actual!!.startOffsetSeconds)
        assertEquals(120.0, c.steps[1].actual!!.durationSeconds)
        assertEquals(399.6, c.steps[1].actual!!.distanceMeters)
        assertEquals(listOf(RepeatResultDto(1, 3, 3)), c.repeats)
        assertEquals(emptyList(), c.notes)
    }

    @Test
    fun `a recording that stops early leaves the rest undone`() {
        val blocks = listOf(Block(600, 2.8), Block(120, 3.33), Block(60, 2.5), Block(50, 3.33))
        val c = WorkoutComparator.compare(fartlek, recording(blocks, laps = Laps.NONE), maxHr = null)

        assertEquals(StepAlignment.DURATIONS, c.summary.alignment)
        assertEquals(listOf(ComparisonNote.ENDED_EARLY), c.notes)
        assertEquals(listOf(true, true, true, false, false, false, false, false), c.steps.map { it.completed })
        assertEquals(50.0, c.steps[3].actual!!.durationSeconds)
        assertTrue(c.steps.drop(4).all { it.actual == null })
        assertEquals(3, c.summary.stepsCompleted)
        assertEquals(listOf(RepeatResultDto(1, 3, 1)), c.repeats)
    }

    @Test
    fun `a one-step workout is the whole recording`() {
        val steady = WorkoutDefinition(
            sport = Sport.RUNNING,
            name = "Steady 40",
            steps = listOf(WorkoutStep.Single(StepIntent.ACTIVE, StepDuration.Time(2400), StepTarget.HeartRate(140, 150))),
        )
        val done = WorkoutComparator.compare(steady, recording(listOf(Block(2600, 3.0, 145.0)), laps = Laps.AUTO), maxHr = null)
        assertEquals(StepAlignment.WHOLE, done.summary.alignment)
        assertEquals(2600.0, done.steps.single().actual!!.durationSeconds)
        assertEquals(7800.0, done.steps.single().actual!!.distanceMeters)
        assertEquals(100, done.steps.single().inTargetPercent)
        assertEquals(1, done.summary.stepsCompleted)

        // 2000 s of 2400 is under 90 %.
        val short = WorkoutComparator.compare(steady, recording(listOf(Block(2000, 3.0, 145.0))), maxHr = null)
        assertEquals(0, short.summary.stepsCompleted)
        assertFalse(short.steps.single().completed)
    }

    @Test
    fun `Garmin's zones decide a zone target when it sent them`() {
        val zones = HrZones(listOf(110, 130, 150, 165, 178), 192)
        assertEquals(
            TargetRangeDto(TargetMetric.HEART_RATE, 130.0, 150.0),
            WorkoutComparator.compare(intervals, recording(intervalBlocks), maxHr = null, zones = zones).steps[0].targetRange,
        )
        assertEquals(
            TargetRangeDto(TargetMetric.HEART_RATE, 114.0, 133.0),
            WorkoutComparator.compare(intervals, recording(intervalBlocks), maxHr = 190).steps[0].targetRange,
            "without them, the app's own: 60 to 70 % of the maximum",
        )
    }

    @Test
    fun `targets need what they are measured by`() {
        // A heart-rate zone without max heart rate.
        val noMax = WorkoutComparator.compare(intervals, recording(intervalBlocks), maxHr = null).steps[0]
        assertNull(noMax.targetRange)
        assertNull(noMax.inTargetPercent)
        assertEquals(TargetCheckGap.NO_MAX_HR, noMax.inTargetGap)

        // A pace without distance or speed recorded: the laps still line the steps up.
        val noPace = WorkoutComparator.compare(intervals, recording(intervalBlocks, withDistance = false), maxHr = 190)
        assertEquals(StepAlignment.LAPS, noPace.summary.alignment)
        assertEquals(TargetCheckGap.TOO_FEW_READINGS, noPace.steps[1].inTargetGap)
        assertEquals(800.0, noPace.steps[1].actual!!.distanceMeters)
        assertEquals(100, noPace.summary.inTargetPercent)

        // A pace without tolerance counts ± 5 s/km.
        val exact = intervals.copy(steps = listOf(WorkoutStep.Single(StepIntent.ACTIVE, StepDuration.Time(600), StepTarget.Pace(250, 0))))
        val range = WorkoutComparator.compare(exact, recording(listOf(Block(600, 4.0))), maxHr = null).steps.single().targetRange
        assertEquals(TargetRangeDto(TargetMetric.SPEED, 3.922, 4.082), range)
    }

    @Test
    fun `steps that end on the lap button are lined up only by laps`() {
        val laps = WorkoutDefinition(
            sport = Sport.RUNNING,
            name = "Hill reps",
            steps = listOf(
                WorkoutStep.Single(StepIntent.WARMUP, StepDuration.LapButton),
                WorkoutStep.Single(StepIntent.ACTIVE, StepDuration.HeartRateAbove(170)),
                WorkoutStep.Single(StepIntent.COOLDOWN, StepDuration.LapButton),
            ),
        )
        val blocks = listOf(Block(600, 2.8), Block(300, 3.5), Block(600, 2.6))

        val pressed = WorkoutComparator.compare(laps, recording(blocks), maxHr = null)
        assertEquals(StepAlignment.LAPS, pressed.summary.alignment)
        assertEquals(3, pressed.summary.stepsCompleted)

        val watchLaps = WorkoutComparator.compare(laps, recording(blocks, laps = Laps.AUTO), maxHr = null)
        assertEquals(StepAlignment.NONE, watchLaps.summary.alignment)
        assertEquals(emptyList(), watchLaps.steps)
        assertEquals(emptyList(), watchLaps.repeats)
        assertNull(watchLaps.summary.stepsCompleted)
        assertEquals(1500.0, watchLaps.summary.durationSeconds)
    }

    @Test
    fun `missing data is said, not filled in`() {
        // Distance steps without a recorded distance.
        val noDistance = WorkoutComparator.compare(intervals, recording(intervalBlocks, laps = Laps.NONE, withDistance = false), maxHr = 190)
        assertEquals(StepAlignment.NONE, noDistance.summary.alignment)
        assertEquals(listOf(ComparisonNote.NO_DISTANCE), noDistance.notes)

        // No samples at all: laps still give each step's values, but not time on target.
        val lapsOnly = WorkoutComparator.compare(intervals, recording(intervalBlocks, withSamples = false), maxHr = 190)
        assertEquals(StepAlignment.LAPS, lapsOnly.summary.alignment)
        assertEquals(listOf(ComparisonNote.NO_SAMPLES), lapsOnly.notes)
        assertEquals(170, lapsOnly.steps[1].actual!!.avgHr)
        assertEquals(TargetCheckGap.TOO_FEW_READINGS, lapsOnly.steps[1].inTargetGap)
        assertNull(lapsOnly.summary.inTargetPercent)
    }
}
