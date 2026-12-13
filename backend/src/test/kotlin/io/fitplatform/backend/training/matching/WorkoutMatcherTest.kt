package io.fitplatform.backend.training.matching

import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.plan.ScheduledWorkoutDto
import io.fitplatform.contracts.api.plan.ScheduledWorkoutKind
import io.fitplatform.contracts.api.plan.ScheduledWorkoutStatus
import io.fitplatform.contracts.workout.StepDuration
import io.fitplatform.contracts.workout.StepIntent
import io.fitplatform.contracts.workout.WorkoutDefinition
import io.fitplatform.contracts.workout.WorkoutEstimate
import io.fitplatform.contracts.workout.WorkoutStep
import kotlinx.datetime.LocalDate
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Instant

class WorkoutMatcherTest {

    private val estimate = WorkoutEstimate(durationSeconds = 2700, distanceMeters = 7500, load = 90, gaps = emptySet())

    private fun workout(id: String) = ScheduledWorkoutDto(
        id = id,
        scheduledOn = LocalDate(2026, 12, 14),
        kind = ScheduledWorkoutKind.WORKOUT,
        definition = WorkoutDefinition(sport = Sport.RUNNING, name = "Easy", steps = listOf(WorkoutStep.Single(StepIntent.ACTIVE, StepDuration.Time(2700)))),
        estimate = estimate,
        status = ScheduledWorkoutStatus.PLANNED,
        version = 1,
        updatedAt = Instant.parse("2026-12-13T08:00:00Z"),
    )

    private fun candidate(id: String, similarity: Double?, laps: Boolean = false) = WorkoutMatcher.Candidate(workout(id), similarity, laps)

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
    fun `suggestions weigh the day and the size equally`() {
        assertEquals(1.0, WorkoutMatcher.suggestionScore(0, 1.0))
        assertEquals(0.75, WorkoutMatcher.suggestionScore(0, null))
        assertEquals(0.5, WorkoutMatcher.suggestionScore(1, 0.5))
        assertEquals(0.4, WorkoutMatcher.suggestionScore(1, 0.3), 1e-9)
    }
}
