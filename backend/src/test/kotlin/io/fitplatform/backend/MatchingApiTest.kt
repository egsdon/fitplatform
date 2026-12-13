package io.fitplatform.backend

import io.fitplatform.backend.activity.FitFixtures
import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.error.ErrorCodes
import io.fitplatform.contracts.api.plan.CalendarDto
import io.fitplatform.contracts.api.plan.CreateScheduledWorkoutRequest
import io.fitplatform.contracts.api.plan.MatchActivityRequest
import io.fitplatform.contracts.api.plan.MatchMethod
import io.fitplatform.contracts.api.plan.RepeatResultDto
import io.fitplatform.contracts.api.plan.ScheduledWorkoutDto
import io.fitplatform.contracts.api.plan.ScheduledWorkoutStatus
import io.fitplatform.contracts.api.plan.StepAlignment
import io.fitplatform.contracts.api.plan.TargetCheckGap
import io.fitplatform.contracts.api.plan.WorkoutComparisonDto
import io.fitplatform.contracts.workout.StepDuration
import io.fitplatform.contracts.workout.StepIntent
import io.fitplatform.contracts.workout.StepTarget
import io.fitplatform.contracts.workout.WorkoutDefinition
import io.fitplatform.contracts.workout.WorkoutStep
import kotlinx.datetime.TimeZone
import kotlinx.datetime.todayIn
import org.junit.jupiter.api.Test
import org.springframework.test.web.servlet.MvcResult
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.time.Clock

class MatchingApiTest : IntegrationTest() {

    /** The test users' time zone (see [register]). */
    private val today = Clock.System.todayIn(TimeZone.of("Europe/Belgrade"))

    /** Today at [hour]:00 UTC; the fixtures record +1 h, so the activity is on [today]. */
    private fun todayAt(hour: Int) = java.time.LocalDate.parse(today.toString()).atTime(hour, 0).toInstant(ZoneOffset.UTC)

    /** The session [FitFixtures.intervalRun] records, one lap per step. */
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

    private val longEasy = WorkoutDefinition(
        sport = Sport.RUNNING,
        name = "Long easy",
        steps = listOf(WorkoutStep.Single(StepIntent.ACTIVE, StepDuration.Time(5400), StepTarget.HeartRateZone(2))),
    )

    @Test
    fun `an imported run completes the workout it clearly was, step by step`() {
        val token = register().accessToken
        val workout = create(token, intervals)
        val run = importFit(token, FitFixtures.intervalRun(todayAt(6)))

        val done = workout(token, workout.id)
        assertEquals(ScheduledWorkoutStatus.COMPLETED, done.status)
        assertEquals(run, done.completedActivityId)
        assertEquals(MatchMethod.AUTOMATIC, done.matchedBy)
        val summary = assertNotNull(done.compliance)
        assertEquals(StepAlignment.LAPS, summary.alignment)
        assertEquals(10, summary.stepsPlanned)
        assertEquals(10, summary.stepsCompleted)
        assertEquals(7300.0, summary.distanceMeters)
        assertEquals(2340.0, summary.durationSeconds)
        // The 800s at 4.0 m/s against 4:10 ± 10 s/km; the warm-up's heart-rate zone needs max heart rate.
        assertEquals(97, summary.inTargetPercent)

        val comparison = ok<WorkoutComparisonDto>(perform(get(ApiPaths.scheduledWorkoutComparison(workout.id), token)))
        assertEquals(run, comparison.activityId)
        assertEquals(MatchMethod.AUTOMATIC, comparison.matchedBy)
        assertEquals(summary, comparison.summary)
        assertEquals(listOf(RepeatResultDto(stepIndex = 1, planned = 4, completed = 4)), comparison.repeats)
        assertEquals(TargetCheckGap.NO_MAX_HR, comparison.steps[0].inTargetGap)
        val first = comparison.steps[1].actual!!
        assertEquals(800.0, first.distanceMeters)
        assertEquals(200.0, first.durationSeconds)
        assertEquals(500.0, first.startOffsetSeconds)
        assertEquals(97, comparison.steps[1].inTargetPercent)

        // The calendar shows it done.
        val day = calendar(token).weeks.flatMap { it.days }.single { it.date == today }
        assertEquals(summary, day.workouts.single().compliance)

        // A second run that day does not take it over; deleting the first puts the workout back to planned, and the
        // second is suggested.
        val second = importFit(token, FitFixtures.activity(FitFixtures.Spec(start = todayAt(12))))
        assertEquals(run, workout(token, workout.id).completedActivityId)
        assertEquals(204, perform(delete(ApiPaths.activity(run), token)).response.status)
        val again = workout(token, workout.id)
        assertEquals(ScheduledWorkoutStatus.PLANNED, again.status)
        assertNull(again.completedActivityId)
        assertNull(again.matchedBy)
        assertNull(again.compliance)
        assertEquals(second, again.suggestedActivityId)
    }

    @Test
    fun `a run that is not clearly the workout is suggested, and you decide`() {
        val token = register().accessToken
        val workout = create(token, longEasy)
        // 26 minutes against 90 planned: not matched on import.
        val run = importFit(token, FitFixtures.activity(FitFixtures.Spec(start = todayAt(6))))

        val planned = workout(token, workout.id)
        assertEquals(ScheduledWorkoutStatus.PLANNED, planned.status)
        assertEquals(run, planned.suggestedActivityId)
        assertEquals(run, calendar(token).weeks.flatMap { it.days }.single { it.date == today }.workouts.single().suggestedActivityId)

        // "Not this one."
        val declined = ok<ScheduledWorkoutDto>(perform(post(ApiPaths.scheduledWorkoutDecline(workout.id), MatchActivityRequest(run), token)))
        assertNull(declined.suggestedActivityId)
        assertNull(workout(token, workout.id).suggestedActivityId)

        // Matched by hand all the same.
        val res = perform(post(ApiPaths.scheduledWorkoutMatch(workout.id), MatchActivityRequest(run), token))
        val matched = ok<ScheduledWorkoutDto>(res)
        assertEquals("\"${matched.version}\"", res.response.getHeader("ETag"))
        assertEquals(ScheduledWorkoutStatus.COMPLETED, matched.status)
        assertEquals(MatchMethod.MANUAL, matched.matchedBy)
        assertEquals(StepAlignment.WHOLE, matched.compliance?.alignment)
        assertEquals(0, matched.compliance?.stepsCompleted)
        val step = ok<WorkoutComparisonDto>(perform(get(ApiPaths.scheduledWorkoutComparison(workout.id), token))).steps.single()
        assertEquals(TargetCheckGap.NO_MAX_HR, step.inTargetGap)
        assertEquals(5200.0, step.actual?.distanceMeters)

        // Unmatched: planned again, and that run is not suggested for it again.
        val unmatched = ok<ScheduledWorkoutDto>(perform(postAction(ApiPaths.scheduledWorkoutUnmatch(workout.id), token)))
        assertEquals(ScheduledWorkoutStatus.PLANNED, unmatched.status)
        assertNull(unmatched.completedActivityId)
        assertNull(unmatched.matchedBy)
        assertNull(unmatched.compliance)
        assertNull(unmatched.suggestedActivityId)
        assertEquals(ScheduledWorkoutStatus.COMPLETED, ok<ScheduledWorkoutDto>(perform(post(ApiPaths.scheduledWorkoutMatch(workout.id), MatchActivityRequest(run), token))).status)
    }

    @Test
    fun `matching follows the rules`() {
        val token = register().accessToken
        val other = register().accessToken
        val a = create(token, intervals)

        // Another sport is neither matched nor suggested, nor can it be matched by hand.
        val ride = importFit(token, FitFixtures.activity(FitFixtures.Spec(start = todayAt(5), sport = com.garmin.fit.Sport.CYCLING)))
        assertEquals(ScheduledWorkoutStatus.PLANNED, workout(token, a.id).status)
        assertNull(workout(token, a.id).suggestedActivityId)
        fun matchCodes(workoutId: String, activityId: String) =
            perform(post(ApiPaths.scheduledWorkoutMatch(workoutId), MatchActivityRequest(activityId), token)).problem(400).fieldErrors.map { "${it.field}:${it.code}" }
        assertEquals(listOf("activityId:OTHER_SPORT"), matchCodes(a.id, ride))
        assertEquals(listOf("activityId:NOT_FOUND"), matchCodes(a.id, UUID.randomUUID().toString()))
        assertEquals(listOf("activityId:NOT_FOUND"), matchCodes(a.id, "not-an-id"))
        val othersRun = importFit(other, FitFixtures.activity(FitFixtures.Spec(start = todayAt(6))))
        assertEquals(listOf("activityId:NOT_FOUND"), matchCodes(a.id, othersRun))
        val old = importFit(token, FitFixtures.activity(FitFixtures.Spec(start = todayAt(6).minus(10, ChronoUnit.DAYS))))
        assertEquals(listOf("activityId:TOO_FAR_APART"), matchCodes(a.id, old))

        // Nothing matched yet: no comparison, nothing to unmatch. Someone else's workout is not found.
        assertEquals(ErrorCodes.INVALID_STATE, perform(get(ApiPaths.scheduledWorkoutComparison(a.id), token)).problem(409).code)
        assertEquals(ErrorCodes.INVALID_STATE, perform(postAction(ApiPaths.scheduledWorkoutUnmatch(a.id), token)).problem(409).code)
        assertEquals(ErrorCodes.NOT_FOUND, perform(get(ApiPaths.scheduledWorkoutComparison(a.id), other)).problem(404).code)
        assertEquals(ErrorCodes.NOT_FOUND, perform(post(ApiPaths.scheduledWorkoutMatch(a.id), MatchActivityRequest(othersRun), other)).problem(404).code)

        // Two workouts it fits equally well: neither is picked, both suggest it.
        val b = create(token, intervals)
        val run = importFit(token, FitFixtures.intervalRun(todayAt(6)))
        assertEquals(listOf(ScheduledWorkoutStatus.PLANNED, ScheduledWorkoutStatus.PLANNED), listOf(a, b).map { workout(token, it.id).status })
        assertEquals(listOf(run, run), listOf(a, b).map { workout(token, it.id).suggestedActivityId })

        // Matched to one, it is no longer suggested for the other, nor can it complete that one too.
        ok<ScheduledWorkoutDto>(perform(post(ApiPaths.scheduledWorkoutMatch(a.id), MatchActivityRequest(run), token)))
        assertNull(workout(token, b.id).suggestedActivityId)
        assertEquals(ErrorCodes.ALREADY_MATCHED, perform(post(ApiPaths.scheduledWorkoutMatch(b.id), MatchActivityRequest(run), token)).problem(409).code)

        // A completed workout is not matched again, skipped or changed; a skipped one is not matched.
        assertEquals(ErrorCodes.INVALID_STATE, perform(post(ApiPaths.scheduledWorkoutMatch(a.id), MatchActivityRequest(old), token)).problem(409).code)
        assertEquals(ErrorCodes.INVALID_STATE, perform(postAction(ApiPaths.scheduledWorkoutSkip(a.id), token)).problem(409).code)
        ok<ScheduledWorkoutDto>(perform(postAction(ApiPaths.scheduledWorkoutSkip(b.id), token)))
        assertEquals(ErrorCodes.INVALID_STATE, perform(post(ApiPaths.scheduledWorkoutMatch(b.id), MatchActivityRequest(old), token)).problem(409).code)

        // Deleting a completed workout frees its run.
        assertEquals(204, perform(delete(ApiPaths.scheduledWorkout(a.id), token)).response.status)
        ok<ScheduledWorkoutDto>(perform(postAction(ApiPaths.scheduledWorkoutUnskip(b.id), token)))
        assertEquals(MatchMethod.MANUAL, ok<ScheduledWorkoutDto>(perform(post(ApiPaths.scheduledWorkoutMatch(b.id), MatchActivityRequest(run), token))).matchedBy)
    }

    private fun create(token: String, definition: WorkoutDefinition): ScheduledWorkoutDto {
        val res = perform(post(ApiPaths.SCHEDULED_WORKOUTS, CreateScheduledWorkoutRequest(today, definition), token))
        assertEquals(201, res.response.status, res.response.contentAsString)
        return res.decode()
    }

    private fun workout(token: String, id: String): ScheduledWorkoutDto = ok(perform(get(ApiPaths.scheduledWorkout(id), token)))

    private fun calendar(token: String): CalendarDto = ok(perform(get("${ApiPaths.CALENDAR}?from=$today&to=$today", token)))

    private inline fun <reified T> ok(res: MvcResult): T {
        assertEquals(200, res.response.status, res.response.contentAsString)
        return res.decode()
    }
}
