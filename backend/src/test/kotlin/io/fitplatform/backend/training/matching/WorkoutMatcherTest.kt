package io.fitplatform.backend.training.matching

import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.plan.ScheduledWorkoutDto
import io.fitplatform.contracts.api.plan.ScheduledWorkoutKind
import io.fitplatform.contracts.api.plan.ScheduledWorkoutStatus
import io.fitplatform.contracts.workout.StepDuration
import io.fitplatform.contracts.workout.StepIntent
import io.fitplatform.contracts.workout.StepTarget
import io.fitplatform.contracts.workout.WorkoutDefinition
import io.fitplatform.contracts.workout.WorkoutEstimate
import io.fitplatform.contracts.workout.WorkoutStep
import kotlinx.datetime.LocalDate
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class WorkoutMatcherTest {

    private val estimate = WorkoutEstimate(durationSeconds = 2700, distanceMeters = 7500, load = 90, gaps = emptySet())

    private val easy = WorkoutDefinition(sport = Sport.RUNNING, name = "Easy", steps = listOf(WorkoutStep.Single(StepIntent.ACTIVE, StepDuration.Time(2700))))

    /** 27 minutes easy, then six strides: about the size of an easy run, which is what it is mostly. */
    private val strides = WorkoutDefinition(
        sport = Sport.RUNNING,
        name = "Easy run + strides",
        steps = listOf(
            WorkoutStep.Single(StepIntent.ACTIVE, StepDuration.Time(1620), StepTarget.HeartRateZone(2)),
            WorkoutStep.Repeat(
                6,
                listOf(
                    WorkoutStep.Single(StepIntent.ACTIVE, StepDuration.Time(20), StepTarget.Pace(250, 10)),
                    WorkoutStep.Single(StepIntent.RECOVERY, StepDuration.Time(60)),
                ),
            ),
        ),
    )

    private fun workout(id: String, definition: WorkoutDefinition = easy) = ScheduledWorkoutDto(
        id = id,
        scheduledOn = LocalDate(2026, 12, 14),
        kind = ScheduledWorkoutKind.WORKOUT,
        definition = definition,
        estimate = estimate,
        status = ScheduledWorkoutStatus.PLANNED,
        version = 1,
        updatedAt = Instant.parse("2026-12-13T08:00:00Z"),
    )

    private fun candidate(id: String, similarity: Double?, laps: Boolean = false, definition: WorkoutDefinition = easy) =
        WorkoutMatcher.Candidate(workout(id, definition), similarity, laps)

    @Test
    fun `similarity is the mean of the size ratios that are known`() {
        assertEquals((0.9 + 0.9375) / 2, WorkoutMatcher.similarity(estimate, timerS = 3000.0, distanceM = 8000.0)!!, 1e-9)
        assertEquals(0.9, WorkoutMatcher.similarity(estimate.copy(distanceMeters = null), timerS = 3000.0, distanceM = 8000.0)!!, 1e-9)
        assertNull(WorkoutMatcher.similarity(estimate.copy(durationSeconds = null), timerS = 3000.0, distanceM = null))
    }

    @Test
    fun `an activity is matched on import only to a workout it clearly was`() {
        assertEquals("a", WorkoutMatcher.pick(listOf(candidate("a", 0.92)))?.id)
        // Too far off in size: asked instead.
        assertNull(WorkoutMatcher.pick(listOf(candidate("a", 0.6))))
        // One lap per step makes up for being further off, but not for anything.
        assertEquals("a", WorkoutMatcher.pick(listOf(candidate("a", 0.6, laps = true)))?.id)
        assertNull(WorkoutMatcher.pick(listOf(candidate("a", 0.4, laps = true))))
        // Size unknown: only the laps can tell.
        assertNull(WorkoutMatcher.pick(listOf(candidate("a", null))))
        assertEquals("a", WorkoutMatcher.pick(listOf(candidate("a", null, laps = true)))?.id)
        // Two that fit about as well: neither.
        assertNull(WorkoutMatcher.pick(listOf(candidate("a", 0.9), candidate("b", 0.85))))
        // One clearly closer: that one.
        assertEquals("a", WorkoutMatcher.pick(listOf(candidate("a", 0.97), candidate("b", 0.82)))?.id)
        assertEquals("b", WorkoutMatcher.pick(listOf(candidate("a", 0.9), candidate("b", 0.85, laps = true)))?.id)
        assertNull(WorkoutMatcher.pick(emptyList()))
    }

    @Test
    fun `a run of the right size is not taken for strides or intervals unless its laps show them`() {
        // An easy run on a strides day, the size of the session: asked, not matched.
        assertNull(WorkoutMatcher.pick(listOf(candidate("a", 0.97, definition = strides))))
        // Laps that follow the steps: that was the session.
        assertEquals("a", WorkoutMatcher.pick(listOf(candidate("a", 0.97, laps = true, definition = strides)))?.id)
        // A steady run still goes by its size.
        assertEquals("a", WorkoutMatcher.pick(listOf(candidate("a", 0.97)))?.id)
    }

    @Test
    fun `a workout is structured when it repeats or changes its target`() {
        assertTrue(WorkoutMatcher.structured(strides))
        assertFalse(WorkoutMatcher.structured(easy))
        // Warm-up and cool-down around one steady part: still steady.
        val steady = easy.copy(
            steps = listOf(
                WorkoutStep.Single(StepIntent.WARMUP, StepDuration.Time(600)),
                WorkoutStep.Single(StepIntent.ACTIVE, StepDuration.Time(1800), StepTarget.HeartRateZone(2)),
                WorkoutStep.Single(StepIntent.COOLDOWN, StepDuration.Time(600)),
            ),
        )
        assertFalse(WorkoutMatcher.structured(steady))
        // Two active parts at different paces: a progression run.
        val progression = easy.copy(
            steps = listOf(
                WorkoutStep.Single(StepIntent.ACTIVE, StepDuration.Time(1800), StepTarget.HeartRateZone(2)),
                WorkoutStep.Single(StepIntent.ACTIVE, StepDuration.Time(600), StepTarget.Pace(270, 10)),
            ),
        )
        assertTrue(WorkoutMatcher.structured(progression))
    }

    @Test
    fun `suggestions weigh the day and the size equally`() {
        assertEquals(1.0, WorkoutMatcher.suggestionScore(0, 1.0))
        assertEquals(0.75, WorkoutMatcher.suggestionScore(0, null))
        assertEquals(0.5, WorkoutMatcher.suggestionScore(1, 0.5))
        assertEquals(0.4, WorkoutMatcher.suggestionScore(1, 0.3), 1e-9)
    }
}
