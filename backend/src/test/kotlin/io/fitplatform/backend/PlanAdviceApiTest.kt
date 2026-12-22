package io.fitplatform.backend

import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.error.ErrorCodes
import io.fitplatform.contracts.api.plan.AdviceAnswerRequest
import io.fitplatform.contracts.api.plan.AdviceKind
import io.fitplatform.contracts.api.plan.BreakReason
import io.fitplatform.contracts.api.plan.CreatePlanBreakRequest
import io.fitplatform.contracts.api.plan.CreatePlanDraftRequest
import io.fitplatform.contracts.api.plan.PlanAdviceDto
import io.fitplatform.contracts.api.plan.PlanBreakDto
import io.fitplatform.contracts.api.plan.PlanDto
import io.fitplatform.contracts.api.plan.PlanPacesDto
import io.fitplatform.contracts.api.plan.ScheduledWorkoutDto
import io.fitplatform.contracts.api.plan.ScheduledWorkoutKind
import io.fitplatform.contracts.api.plan.ScheduledWorkoutStatus
import io.fitplatform.contracts.api.plan.TrainingGoal
import io.fitplatform.contracts.api.plan.WorkoutRole
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.minus
import kotlinx.datetime.toJavaLocalDate
import kotlinx.datetime.todayIn
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.simple.JdbcClient
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock

class PlanAdviceApiTest : IntegrationTest() {
    @Autowired
    private lateinit var jdbc: JdbcClient

    /** The test users' time zone (see [register]). */
    private val today = Clock.System.todayIn(TimeZone.of("Europe/Belgrade"))

    private fun plan(token: String): PlanDto {
        val draft = perform(
            post(
                ApiPaths.PLAN_DRAFTS,
                CreatePlanDraftRequest(
                    goal = TrainingGoal.HALF_MARATHON, raceDate = today.plus(84, DateTimeUnit.DAY), runDaysPerWeek = 4, restDays = listOf(1, 5),
                    currentWeeklySeconds = 3 * 3600, longestRecentRunSeconds = 75 * 60, paces = PlanPacesDto(330, 275, 255),
                ),
                token,
            ),
        ).decode<PlanDto>()
        return perform(postAction(ApiPaths.planApprove(draft.summary.id), token)).decode()
    }

    private fun workouts(token: String, planId: String): List<ScheduledWorkoutDto> =
        perform(get(ApiPaths.plan(planId), token)).decode<PlanDto>().weeks.flatMap { it.workouts }

    private fun advice(token: String) = perform(get(ApiPaths.PLAN_ADVICE, token)).decode<PlanAdviceDto>()

    /** Today's only workout is hard, last night's HRV was low, and nothing else is near. */
    private fun roughDay(token: String, planId: String): String {
        val plan = UUID.fromString(planId)
        val hard = workouts(token, planId).first { it.role == WorkoutRole.THRESHOLD || it.role == WorkoutRole.INTERVALS }
        jdbc.sql("delete from scheduled_workout where plan_id = :p and scheduled_on < :until and id <> :id")
            .param("p", plan).param("until", today.plus(8, DateTimeUnit.DAY).toJavaLocalDate()).param("id", UUID.fromString(hard.id)).update()
        jdbc.sql("update scheduled_workout set scheduled_on = :d where id = :id").param("d", today.toJavaLocalDate()).param("id", UUID.fromString(hard.id)).update()
        jdbc.sql(
            """
            insert into garmin_health_day (user_id, day, sleep_seconds, hrv_night, hrv_balanced_low, hrv_balanced_high, updated_at)
            select user_id, :d, 20000, 38, 45, 60, now() from training_plan where id = :p
            """,
        ).param("d", today.toJavaLocalDate()).param("p", plan).update()
        return hard.id
    }

    @Test
    fun `nothing is suggested without a plan or a reason, and a stale or foreign answer is refused`() {
        val token = register().accessToken
        assertEquals(PlanAdviceDto(), advice(token))
        plan(token)
        assertNull(advice(token).advice)
        assertEquals(ErrorCodes.INVALID_STATE, perform(post(ApiPaths.PLAN_ADVICE_ACCEPT, AdviceAnswerRequest("x"), token)).problem(409).code)
        assertEquals(401, perform(get(ApiPaths.PLAN_ADVICE)).response.status)
    }

    @Test
    fun `a rough night makes today easy once accepted, and not before`() {
        val token = register().accessToken
        val id = plan(token).summary.id
        val hard = roughDay(token, id)
        val a = assertNotNull(advice(token).advice)
        assertEquals(AdviceKind.EASE_TODAY, a.kind)
        assertEquals(38, a.night?.hrv)
        assertTrue(a.night!!.lowHrv)
        val change = a.changes.single()
        assertEquals(hard, change.workout.id)
        assertNotNull(change.estimate?.distanceMeters)
        assertTrue(workouts(token, id).single { it.id == hard }.role != WorkoutRole.EASY, "asking changes nothing")

        val after = perform(post(ApiPaths.PLAN_ADVICE_ACCEPT, AdviceAnswerRequest(a.id), token)).decode<PlanAdviceDto>()
        assertNull(after.advice)
        val eased = workouts(token, id).single { it.id == hard }
        assertEquals(WorkoutRole.EASY, eased.role)
        assertEquals(change.definition, eased.definition)
        assertEquals(409, perform(post(ApiPaths.PLAN_ADVICE_ACCEPT, AdviceAnswerRequest(a.id), token)).response.status, "once")
    }

    @Test
    fun `keeping it isn't asked again`() {
        val token = register().accessToken
        val id = plan(token).summary.id
        val hard = roughDay(token, id)
        val a = assertNotNull(advice(token).advice)
        assertNull(perform(post(ApiPaths.PLAN_ADVICE_DECLINE, AdviceAnswerRequest(a.id), token)).decode<PlanAdviceDto>().advice)
        assertNull(advice(token).advice)
        assertTrue(workouts(token, id).single { it.id == hard }.role != WorkoutRole.EASY)
    }

    @Test
    fun `a break clears its days and eases the way back, and ending it puts everything back`() {
        val token = register().accessToken
        val id = plan(token).summary.id
        val before = workouts(token, id).associateBy { it.id }
        val to = today.plus(13, DateTimeUnit.DAY)
        val req = CreatePlanBreakRequest(BreakReason.SICK, today, to)
        val res = perform(post(ApiPaths.PLAN_BREAKS, req, token))
        assertEquals(201, res.response.status, res.response.contentAsString)
        val b = res.decode<PlanBreakDto>()
        assertEquals(today.plus(23, DateTimeUnit.DAY), b.easyUntil)
        assertEquals(b, advice(token).currentBreak)
        assertEquals(409, perform(post(ApiPaths.PLAN_BREAKS, req, token)).response.status, "one at a time")

        val during = workouts(token, id)
        assertTrue(during.filter { it.scheduledOn <= to }.all { it.status == ScheduledWorkoutStatus.SKIPPED })
        val back = during.filter { it.scheduledOn > to && it.scheduledOn <= b.easyUntil!! }
        assertTrue(back.isNotEmpty() && back.all { it.role == WorkoutRole.EASY && it.estimate.durationSeconds!! < maxOf(before.getValue(it.id).estimate.durationSeconds!!, 1201) }, "$back")
        assertTrue(during.filter { it.scheduledOn > b.easyUntil!! }.all { it.definition == before.getValue(it.id).definition })

        assertEquals(404, perform(delete(ApiPaths.planBreak(b.id), register().accessToken)).response.status)
        assertEquals(204, perform(delete(ApiPaths.planBreak(b.id), token)).response.status)
        assertNull(advice(token).currentBreak)
        workouts(token, id).forEach {
            val was = before.getValue(it.id)
            assertEquals(listOf(was.status, was.role, was.definition, was.scheduledOn, was.estimate), listOf(it.status, it.role, it.definition, it.scheduledOn, it.estimate))
        }
        assertEquals(404, perform(delete(ApiPaths.planBreak(b.id), token)).response.status, "over")
    }

    @Test
    fun `back early, the days already off still count, and a later change of your own stays`() {
        val token = register().accessToken
        val id = plan(token).summary.id
        val b = perform(post(ApiPaths.PLAN_BREAKS, CreatePlanBreakRequest(BreakReason.SICK, today, today.plus(9, DateTimeUnit.DAY)), token)).decode<PlanBreakDto>()
        // As if it had started three days ago.
        jdbc.sql("update plan_break set from_day = :d where id = :id").param("d", today.minus(3, DateTimeUnit.DAY).toJavaLocalDate()).param("id", UUID.fromString(b.id)).update()
        val skipped = workouts(token, id).last { it.status == ScheduledWorkoutStatus.SKIPPED }
        jdbc.sql("update scheduled_workout set version = version + 1 where id = :id").param("id", UUID.fromString(skipped.id)).update()
        assertEquals(204, perform(delete(ApiPaths.planBreak(b.id), token)).response.status)
        val after = workouts(token, id)
        assertEquals(ScheduledWorkoutStatus.SKIPPED, after.single { it.id == skipped.id }.status)
        assertTrue(after.filter { it.scheduledOn <= today.plus(1, DateTimeUnit.DAY) }.all { it.role == WorkoutRole.EASY && it.status == ScheduledWorkoutStatus.PLANNED })
        assertNull(advice(token).currentBreak)
    }

    @Test
    fun `a break stays inside the plan and off the race`() {
        val token = register().accessToken
        val req = CreatePlanBreakRequest(BreakReason.AWAY, today, today.plus(3, DateTimeUnit.DAY))
        assertEquals(409, perform(post(ApiPaths.PLAN_BREAKS, req, token)).response.status, "no plan")
        val race = plan(token).weeks.flatMap { it.workouts }.single { it.kind == ScheduledWorkoutKind.RACE }.scheduledOn
        for (bad in listOf(
            req.copy(from = today.minus(1, DateTimeUnit.DAY)), req.copy(to = today.minus(1, DateTimeUnit.DAY)),
            req.copy(to = today.plus(28, DateTimeUnit.DAY)), req.copy(from = race.minus(2, DateTimeUnit.DAY), to = race),
        )) assertEquals(400, perform(post(ApiPaths.PLAN_BREAKS, bad, token)).response.status, "$bad")
    }
}
