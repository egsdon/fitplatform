package io.fitplatform.backend.training.advice

import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.workout.StepDuration
import io.fitplatform.contracts.workout.StepIntent
import io.fitplatform.contracts.workout.StepTarget
import io.fitplatform.contracts.workout.WorkoutDefinition
import io.fitplatform.contracts.workout.WorkoutStep
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.jupiter.api.Test

class WorkoutIntensityTest {
    private fun steps(vararg steps: WorkoutStep) = WorkoutDefinition(sport = Sport.RUNNING, name = "Run", steps = steps.toList())
    private fun easy(minutes: Int) = steps(WorkoutStep.Single(StepIntent.ACTIVE, StepDuration.Time(minutes * 60), StepTarget.HeartRateZone(2)))
    private fun tempo(minutes: Int) = steps(
        WorkoutStep.Single(StepIntent.WARMUP, StepDuration.Time(600), StepTarget.HeartRateZone(2)),
        WorkoutStep.Single(StepIntent.ACTIVE, StepDuration.Time(minutes * 60), StepTarget.HeartRateZone(4)),
        WorkoutStep.Single(StepIntent.COOLDOWN, StepDuration.Time(600)),
    )

    @Test
    fun `hard means at least 5 minutes at threshold or faster, and unknown counts as hard`() {
        val strides = steps(
            WorkoutStep.Single(StepIntent.ACTIVE, StepDuration.Time(1800), StepTarget.HeartRateZone(2)),
            WorkoutStep.Repeat(6, listOf(WorkoutStep.Single(StepIntent.ACTIVE, StepDuration.Time(20), StepTarget.Pace(240)), WorkoutStep.Single(StepIntent.RECOVERY, StepDuration.Time(60)))),
        )
        assertFalse(WorkoutIntensity.isHard(strides, 190, 270))
        assertFalse(WorkoutIntensity.isHard(easy(60), 190, 270))
        assertTrue(WorkoutIntensity.isHard(tempo(20), 190, 270))
        assertFalse(WorkoutIntensity.isHard(tempo(4), 190, 270))
        val paced = steps(WorkoutStep.Single(StepIntent.ACTIVE, StepDuration.Distance(3000), StepTarget.Pace(280)))
        assertTrue(WorkoutIntensity.isHard(paced, 190, 270), "within 15 s of threshold, for 14 minutes")
        assertFalse(WorkoutIntensity.isHard(paced, 190, 250))
        assertTrue(WorkoutIntensity.isHard(paced, 190, null), "without a threshold pace, a pace target can't be told easy")
        val hr = steps(WorkoutStep.Single(StepIntent.ACTIVE, StepDuration.Time(1200), StepTarget.HeartRate(140, 150)))
        assertFalse(WorkoutIntensity.isHard(hr, 190, null))
        assertTrue(WorkoutIntensity.isHard(hr, null, null))
    }
}
