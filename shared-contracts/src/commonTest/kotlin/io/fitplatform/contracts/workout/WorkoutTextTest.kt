package io.fitplatform.contracts.workout

import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.contracts.workout.WorkoutSamples.running
import kotlin.test.Test
import kotlin.test.assertEquals

class WorkoutTextTest {
    @Test
    fun theDocumentedIntervalsInBothUnitSystems() {
        assertEquals(
            "10 min warm-up, HR zone 2 · 6 × (1 km @ 4:15–4:25/km, 2 min recovery) · 10 min cool-down",
            WorkoutText.summary(WorkoutSamples.intervals, UnitSystem.METRIC),
        )
        // 4:15 and 4:25 per km are 6:50 and 7:06 per mile; the 1 km repeat stays 1 km.
        assertEquals(
            "10 min warm-up, HR zone 2 · 6 × (1 km @ 6:50–7:06/mi, 2 min recovery) · 10 min cool-down",
            WorkoutText.summary(WorkoutSamples.intervals, UnitSystem.IMPERIAL),
        )
    }

    @Test
    fun linesIndentTheRepeatedSteps() {
        assertEquals(
            listOf(
                StepLine(0, "10 min warm-up, HR zone 2", StepIntent.WARMUP),
                StepLine(0, "6 ×", null),
                StepLine(1, "1 km @ 4:15–4:25/km", StepIntent.ACTIVE),
                StepLine(1, "2 min recovery", StepIntent.RECOVERY),
                StepLine(0, "10 min cool-down", StepIntent.COOLDOWN),
            ),
            WorkoutText.lines(WorkoutSamples.intervals, UnitSystem.METRIC),
        )
    }

    @Test
    fun timesAndDistances() {
        assertEquals(
            listOf("45 s", "1:30", "10 min", "1 h", "1 h 30 min", "1:01:30"),
            listOf(45, 90, 600, 3600, 5400, 3690).map(WorkoutText::time),
        )
        assertEquals(
            listOf("400 m", "1 km", "1.5 km", "5 km", "21.1 km", "1 mi", "26 mi"),
            listOf(400, 1000, 1500, 5000, 21097, 1609, 41843).map(WorkoutText::distance),
        )
    }

    @Test
    fun openEndedStepsAndOtherTargets() {
        val steps = listOf(
            WorkoutStep.Single(StepIntent.WARMUP, StepDuration.LapButton),
            WorkoutStep.Single(StepIntent.RECOVERY, StepDuration.HeartRateBelow(130)),
            WorkoutStep.Single(StepIntent.ACTIVE, StepDuration.Time(1200), StepTarget.HeartRate(140, 150)),
            WorkoutStep.Single(StepIntent.ACTIVE, StepDuration.Time(300), StepTarget.Cadence(170, 180)),
        )
        assertEquals(
            listOf("warm-up until you press Lap", "recovery until HR is below 130", "20 min, HR 140–150", "5 min, 170–180 spm"),
            steps.map { WorkoutText.single(it, Sport.RUNNING, UnitSystem.METRIC) },
        )
    }

    @Test
    fun swimPacesAreForEach100AndRideSpeedsPerHour() {
        val swim = WorkoutStep.Single(StepIntent.ACTIVE, StepDuration.Distance(400), StepTarget.Pace(1050))
        assertEquals("400 m @ 1:45/100 m", WorkoutText.single(swim, Sport.SWIMMING, UnitSystem.METRIC))
        assertEquals("400 m @ 1:36/100 yd", WorkoutText.single(swim, Sport.SWIMMING, UnitSystem.IMPERIAL))

        val ride = WorkoutStep.Single(StepIntent.ACTIVE, StepDuration.Time(1200), StepTarget.Speed(30 / 3.6, 32 / 3.6))
        assertEquals("20 min @ 30.0–32.0 km/h", WorkoutText.single(ride, Sport.CYCLING, UnitSystem.METRIC))
        assertEquals("20 min @ 18.6–19.9 mph", WorkoutText.single(ride, Sport.CYCLING, UnitSystem.IMPERIAL))
        val power = WorkoutStep.Single(StepIntent.ACTIVE, StepDuration.Time(1200), StepTarget.Power(250, 270))
        assertEquals("20 min, 250–270 W", WorkoutText.single(power, Sport.CYCLING, UnitSystem.METRIC))
    }

    @Test
    fun strengthSets() {
        val strength = WorkoutDefinition(
            sport = Sport.STRENGTH,
            name = "Legs",
            steps = listOf(
                WorkoutStep.Repeat(
                    3,
                    listOf(WorkoutStep.Single(StepIntent.ACTIVE, StepDuration.Reps(12)), WorkoutStep.Single(StepIntent.REST, StepDuration.Time(90))),
                ),
            ),
        )
        assertEquals("3 × (12 reps, 1:30 rest)", WorkoutText.summary(strength, UnitSystem.METRIC))
        assertEquals(running(WorkoutSamples.easy()).steps.size, 1)
    }
}
