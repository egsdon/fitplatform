package io.fitplatform.contracts.workout

import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.workout.WorkoutSamples.easy
import io.fitplatform.contracts.workout.WorkoutSamples.running
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class WorkoutValidationTest {
    private fun errors(definition: WorkoutDefinition) = WorkoutValidation.validate(definition).map { "${it.field}:${it.code}" }

    @Test
    fun theDocumentedExampleIsValid() {
        assertEquals(emptyList(), errors(WorkoutSamples.intervals))
    }

    @Test
    fun aPaceTargetOnAStrengthSetIsRejected() {
        val definition = WorkoutDefinition(
            sport = Sport.STRENGTH,
            name = "Squats",
            steps = listOf(WorkoutStep.Single(StepIntent.ACTIVE, StepDuration.Reps(10), StepTarget.Pace(300))),
        )
        assertEquals(listOf("steps[0].target:NOT_FOR_SPORT"), errors(definition))
    }

    @Test
    fun repsAreForStrengthAndDistanceIsNot() {
        assertEquals(
            listOf("steps[0].duration:NOT_FOR_SPORT"),
            errors(running(WorkoutStep.Single(StepIntent.ACTIVE, StepDuration.Reps(10)))),
        )
        val strength = WorkoutDefinition(sport = Sport.STRENGTH, name = "S", steps = listOf(WorkoutStep.Single(StepIntent.ACTIVE, StepDuration.Distance(100))))
        assertEquals(listOf("steps[0].duration:NOT_FOR_SPORT"), errors(strength))
    }

    @Test
    fun repeatsNestOnlyTwoDeep() {
        val twoDeep = running(WorkoutStep.Repeat(3, listOf(WorkoutStep.Repeat(4, listOf(easy(60))))))
        assertEquals(emptyList(), errors(twoDeep))
        val threeDeep = running(WorkoutStep.Repeat(2, listOf(WorkoutStep.Repeat(2, listOf(WorkoutStep.Repeat(2, listOf(easy(60))))))))
        assertEquals(listOf("steps[0].steps[0].steps[0]:TOO_DEEP"), errors(threeDeep))
    }

    @Test
    fun hugeRepeatsAreRejectedWithoutExpandingThem() {
        val huge = running(WorkoutStep.Repeat(99, listOf(WorkoutStep.Repeat(99, listOf(easy(60))))))
        assertEquals(listOf("steps:TOO_MANY_STEPS"), errors(huge))
        val absurd = running(WorkoutStep.Repeat(Int.MAX_VALUE, listOf(easy(60))))
        assertEquals(listOf("steps[0].count:OUT_OF_RANGE"), errors(absurd))
    }

    @Test
    fun rangesMustBeInOrderAndInBounds() {
        val definition = running(
            WorkoutStep.Single(StepIntent.ACTIVE, StepDuration.Time(600), StepTarget.HeartRate(160, 150)),
            WorkoutStep.Single(StepIntent.ACTIVE, StepDuration.Time(600), StepTarget.HeartRateZone(6)),
            WorkoutStep.Single(StepIntent.ACTIVE, StepDuration.Time(0), StepTarget.Pace(260, 300)),
            WorkoutStep.Single(StepIntent.ACTIVE, StepDuration.Distance(1000), StepTarget.Speed(4.0, 3.5)),
            WorkoutStep.Single(StepIntent.ACTIVE, StepDuration.HeartRateBelow(20), StepTarget.Power(300, 5000)),
        )
        assertEquals(
            listOf(
                "steps[0].target:INVALID_RANGE",
                "steps[1].target.zone:OUT_OF_RANGE",
                "steps[2].duration.seconds:OUT_OF_RANGE",
                "steps[2].target.toleranceSeconds:OUT_OF_RANGE",
                "steps[3].target:INVALID_RANGE",
                "steps[4].duration.bpm:OUT_OF_RANGE",
                "steps[4].target:OUT_OF_RANGE",
            ),
            errors(definition),
        )
    }

    @Test
    fun repeatCountNameAndStepsAreRequired() {
        assertEquals(listOf("steps[0].count:OUT_OF_RANGE"), errors(running(WorkoutStep.Repeat(1, listOf(easy())))))
        assertEquals(listOf("steps[0].steps:REQUIRED"), errors(running(WorkoutStep.Repeat(2, emptyList()))))
        assertEquals(listOf("name:REQUIRED"), errors(running(easy()).copy(name = "  ")))
        assertEquals(listOf("steps:REQUIRED"), errors(running()))
        assertEquals(listOf("sport:NOT_SUPPORTED"), errors(running(easy()).copy(sport = Sport.MULTISPORT)))
    }

    @Test
    fun aNewerFormatIsReportedAlone() {
        val errors = WorkoutValidation.validate(running().copy(schemaVersion = 2))
        assertEquals(listOf("schemaVersion:UNSUPPORTED_VERSION"), errors.map { "${it.field}:${it.code}" })
        assertTrue("Update the app" in errors.single().message)
    }

    @Test
    fun powerIsForRunningAndCyclingOnly() {
        val swim = WorkoutDefinition(
            sport = Sport.SWIMMING,
            name = "Swim",
            steps = listOf(WorkoutStep.Single(StepIntent.ACTIVE, StepDuration.Distance(400), StepTarget.Power(100, 200))),
        )
        assertEquals(listOf("steps[0].target:NOT_FOR_SPORT"), errors(swim))
    }
}
