package io.fitplatform.contracts.workout

import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.workout.WorkoutSamples.running
import kotlin.test.Test
import kotlin.test.assertEquals

class WorkoutEstimatorTest {
    /** Easy 6:00 (zone 1) to 4:15 (zone 5) per km. */
    private val athlete = EstimateContext(mapOf(1 to 360, 2 to 330, 3 to 300, 4 to 275, 5 to 255), maxHr = 190)

    @Test
    fun theDocumentedIntervalsWorkedOutByHand() {
        // Warm-up 600 s in zone 2 at 5:30/km: 1818.2 m, load 10 min x 2 = 20.
        // 6 x 1 km at 4:20/km: 260 s each, nearest zone pace 4:15 (zone 5): 6 x 260 s, 6000 m, load 6 x 4.33 x 5 = 130.
        // 6 x 2 min recovery in zone 1 at 6:00/km: 720 s, 2000 m, load 12.
        // Cool-down 600 s, open, assumed zone 2: 1818.2 m, load 20.
        val estimate = WorkoutEstimator.estimate(WorkoutSamples.intervals, athlete)
        assertEquals(WorkoutEstimate(durationSeconds = 3480, distanceMeters = 11636, load = 182, gaps = emptySet()), estimate)
    }

    @Test
    fun withoutTheAthletesPacesOnlyTheDurationIsKnown() {
        val estimate = WorkoutEstimator.estimate(WorkoutSamples.intervals)
        assertEquals(WorkoutEstimate(3480, null, null, setOf(EstimateGap.NO_ZONE_PACES)), estimate)
    }

    @Test
    fun heartRateRangesNeedMaxHeartRate() {
        val tempo = running(WorkoutStep.Single(StepIntent.ACTIVE, StepDuration.Time(1200), StepTarget.HeartRate(140, 150)))
        // 145 bpm is 76 % of 190: zone 3, 5:00/km.
        assertEquals(WorkoutEstimate(1200, 4000, 60, emptySet()), WorkoutEstimator.estimate(tempo, athlete))
        assertEquals(
            WorkoutEstimate(1200, null, null, setOf(EstimateGap.NO_MAX_HR)),
            WorkoutEstimator.estimate(tempo, athlete.copy(maxHr = null)),
        )
    }

    @Test
    fun openEndedStepsLeaveTheTotalsUnknown() {
        val fartlek = running(
            WorkoutStep.Single(StepIntent.WARMUP, StepDuration.Time(600)),
            WorkoutStep.Single(StepIntent.ACTIVE, StepDuration.LapButton, StepTarget.HeartRateZone(4)),
        )
        assertEquals(WorkoutEstimate(null, null, null, setOf(EstimateGap.OPEN_ENDED_STEP)), WorkoutEstimator.estimate(fartlek, athlete))
    }

    @Test
    fun aWorkStepWithoutATargetHasUnknownIntensity() {
        val run = running(WorkoutStep.Single(StepIntent.ACTIVE, StepDuration.Distance(5000)))
        assertEquals(WorkoutEstimate(null, 5000, null, setOf(EstimateGap.UNKNOWN_INTENSITY)), WorkoutEstimator.estimate(run, athlete))
    }

    @Test
    fun speedTargetsAndRestStepsAreCountedToo() {
        val ride = WorkoutDefinition(
            sport = Sport.CYCLING,
            name = "Ride",
            steps = listOf(
                // 30 km/h for 1 h: 30 km. 2 min standing rest: no distance, no load.
                WorkoutStep.Single(StepIntent.ACTIVE, StepDuration.Time(3600), StepTarget.Speed(25 / 3.6, 35 / 3.6)),
                WorkoutStep.Single(StepIntent.REST, StepDuration.Time(120)),
            ),
        )
        // 30 km/h is 120 s/km, nearest to zone 5's 255 s/km in this running context: load 60 x 5 = 300.
        assertEquals(WorkoutEstimate(3720, 30000, 300, emptySet()), WorkoutEstimator.estimate(ride, athlete))
    }

    @Test
    fun strengthCoversNoDistance() {
        val strength = WorkoutDefinition(
            sport = Sport.STRENGTH,
            name = "Legs",
            steps = listOf(
                WorkoutStep.Repeat(
                    3,
                    listOf(
                        WorkoutStep.Single(StepIntent.ACTIVE, StepDuration.Reps(12)),
                        WorkoutStep.Single(StepIntent.REST, StepDuration.Time(90)),
                    ),
                ),
            ),
        )
        assertEquals(
            WorkoutEstimate(null, 0, null, setOf(EstimateGap.OPEN_ENDED_STEP, EstimateGap.UNKNOWN_INTENSITY)),
            WorkoutEstimator.estimate(strength, athlete),
        )
    }

    @Test
    fun zonesFollowTheEdwardsBands() {
        assertEquals(listOf(0, 1, 2, 3, 4, 5, 5), listOf(0.49, 0.5, 0.65, 0.7, 0.89, 0.9, 1.1).map(WorkoutEstimator::zoneOfMaxHr))
        // Halfway between zone 2 (330) and zone 3 (300): the easier zone.
        assertEquals(2, WorkoutEstimator.zoneOfPace(315.0, athlete))
        assertEquals(null, WorkoutEstimator.zoneOfPace(315.0, EstimateContext()))
    }
}
