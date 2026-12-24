package io.fitplatform.backend

import io.fitplatform.backend.activity.FitFixtures
import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.error.ErrorCodes
import io.fitplatform.contracts.api.plan.AdviceAnswerRequest
import io.fitplatform.contracts.api.plan.AdviceKind
import io.fitplatform.contracts.api.plan.CreatePlanDraftRequest
import io.fitplatform.contracts.api.plan.MatchActivityRequest
import io.fitplatform.contracts.api.plan.PlanAdviceDto
import io.fitplatform.contracts.api.plan.PlanDto
import io.fitplatform.contracts.api.plan.PlanEffort
import io.fitplatform.contracts.api.plan.PlanFocus
import io.fitplatform.contracts.api.plan.PlanListDto
import io.fitplatform.contracts.api.plan.PlanWishesDto
import io.fitplatform.contracts.api.plan.ReshapePlanRequest
import io.fitplatform.contracts.api.plan.RunFeeling
import io.fitplatform.contracts.api.plan.RunningZonesDto
import io.fitplatform.contracts.api.plan.ScheduledWorkoutDto
import io.fitplatform.contracts.api.plan.ScheduledWorkoutKind
import io.fitplatform.contracts.api.plan.ScheduledWorkoutStatus
import io.fitplatform.contracts.api.plan.SetFeelingRequest
import io.fitplatform.contracts.api.plan.TimeAway
import io.fitplatform.contracts.api.plan.TrainingGoal
import io.fitplatform.contracts.api.plan.WorkoutRole
import io.fitplatform.contracts.api.activity.Sport
import java.time.ZoneOffset
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.TimeZone
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toJavaLocalDate
import kotlinx.datetime.todayIn
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.simple.JdbcClient

/** Plans for a purpose, and plans that change with how it goes. */
class PlanThatFitsApiTest : IntegrationTest() {
    @Autowired
    private lateinit var jdbc: JdbcClient

    /** The test users' time zone (see [register]). */
    private val today = Clock.System.todayIn(TimeZone.of("Europe/Belgrade"))
    private val monday = today.minus(today.dayOfWeek.isoDayNumber - 1, DateTimeUnit.DAY)

    private val vo2max = CreatePlanDraftRequest(
        goal = TrainingGoal.GENERAL_FITNESS, focus = PlanFocus.VO2MAX, weeks = 12, runDaysPerWeek = 4, restDays = listOf(1, 5),
        currentWeeklySeconds = 4 * 3600, longestRecentRunSeconds = 75 * 60, strengthPerWeek = 1,
    )
    private val half = vo2max.copy(goal = TrainingGoal.HALF_MARATHON, focus = null, weeks = null, raceDate = monday.plus(12 * 7 - 1, DateTimeUnit.DAY))

    private fun draft(token: String, req: CreatePlanDraftRequest) = perform(post(ApiPaths.PLAN_DRAFTS, req, token))
    private fun active(token: String, req: CreatePlanDraftRequest): PlanDto =
        perform(postAction(ApiPaths.planApprove(draft(token, req).decode<PlanDto>().summary.id), token)).decode()

    private fun plan(token: String, id: String) = perform(get(ApiPaths.plan(id), token)).decode<PlanDto>()
    private fun reshape(token: String, id: String, req: ReshapePlanRequest) = perform(post(ApiPaths.planReshape(id), req, token))
    private fun advice(token: String, reshape: Boolean = true) =
        perform(get(ApiPaths.PLAN_ADVICE + if (reshape) "?reshape=true" else "", token)).decode<PlanAdviceDto>().advice

    private fun PlanDto.runs() = weeks.flatMap { it.workouts }.filter { it.definition.sport != Sport.STRENGTH }

    /** A run of about 26 minutes in the morning. */
    private fun run(token: String, daysAgo: Int) = importFit(
        token, FitFixtures.activity(FitFixtures.Spec(start = today.minus(daysAgo, DateTimeUnit.DAY).toJavaLocalDate().atTime(6, 0).toInstant(ZoneOffset.UTC))),
    )

    /** As if the plan had started [days] earlier. */
    private fun startedEarlier(planId: String, days: Int) {
        for (sql in listOf(
            "update training_plan set start_date = start_date - :d, end_date = end_date - :d where id = :p",
            "update training_week set starts_on = starts_on - :d where plan_id = :p",
            "update scheduled_workout set scheduled_on = scheduled_on - :d where plan_id = :p",
        )) jdbc.sql(sql).param("d", days).param("p", UUID.fromString(planId)).update()
    }

    @Test
    fun `a plan is made for a purpose and keeps what was wished for`() {
        val token = register().accessToken
        val wishes = PlanWishesDto(effort = PlanEffort.HARDER, hills = false, maxRunSeconds = 60 * 60)
        val made = draft(token, vo2max.copy(wishes = wishes)).decode<PlanDto>()
        assertEquals(TrainingGoal.GENERAL_FITNESS to PlanFocus.VO2MAX, made.summary.goal to made.summary.focus)
        assertEquals(PlanFocus.VO2MAX to wishes, made.inputs.focus to made.inputs.wishes)
        assertTrue(made.runs().count { it.definition.name.startsWith("Intervals") } >= 6, "${made.runs().map { it.definition.name }}")
        assertTrue(made.runs().filter { it.role != WorkoutRole.LONG }.all { it.estimate.durationSeconds!! <= 60 * 60 })
        assertEquals(PlanFocus.VO2MAX, perform(get(ApiPaths.PLANS, token)).decode<PlanListDto>().items.single().focus)

        val back = draft(token, vo2max.copy(focus = PlanFocus.COMEBACK, currentWeeklySeconds = null, longestRecentRunSeconds = null, away = TimeAway.MONTHS, usualWeeklySeconds = 4 * 3600)).decode<PlanDto>()
        assertEquals(TimeAway.MONTHS to 4 * 3600, back.inputs.away to back.inputs.usualWeeklySeconds)
        assertTrue(back.weeks.maxOf { it.planned.seconds } <= 4 * 3600)

        fun errors(req: CreatePlanDraftRequest) = draft(token, req).problem(400).fieldErrors.map { "${it.field}:${it.code}" }
        assertEquals(listOf("focus:NOT_FOR_GOAL"), errors(half.copy(focus = PlanFocus.SPEED)))
        assertEquals(listOf("away:REQUIRED", "usualWeeklySeconds:REQUIRED"), errors(vo2max.copy(focus = PlanFocus.COMEBACK)))
        assertEquals(listOf("wishes.maxRunSeconds:OUT_OF_RANGE"), errors(vo2max.copy(wishes = PlanWishesDto(maxRunSeconds = 600))))
    }

    @Test
    fun `how someone runs now is measured, not asked`() {
        val token = register().accessToken
        fun habits() = perform(get(ApiPaths.RUNNING_ZONES, token)).decode<RunningZonesDto>().habits
        assertNull(habits())
        // The same day of the week three weeks running, another day once, and one too long ago to count.
        listOf(7, 14, 21, 9, 40).forEach { run(token, it) }
        val h = assertNotNull(habits())
        assertEquals(today.dayOfWeek.isoDayNumber, h.longRunDay)
        assertEquals(listOf(today.dayOfWeek.isoDayNumber), h.runDays)
        assertEquals(1, h.runsPerWeek)
        assertTrue(h.longestRunSeconds in 25 * 60..28 * 60 && h.weeklySeconds in 25 * 60..28 * 60, "$h")
    }

    @Test
    fun `the rest of a plan is built anew, and what is done and the race stay`() {
        val token = register().accessToken
        val before = active(token, half)
        val id = before.summary.id
        val race = before.runs().single { it.kind == ScheduledWorkoutKind.RACE }

        val after = reshape(token, id, ReshapePlanRequest(runDaysPerWeek = 3, restDays = listOf(1, 3, 5), wishes = PlanWishesDto(hurts = true))).decode<PlanDto>()
        val from = assertNotNull(after.inputs.reshapedFrom)
        assertTrue(from == monday || from == monday.plus(7, DateTimeUnit.DAY))
        assertEquals(before.weeks.map { it.startsOn to it.phase }, after.weeks.map { it.startsOn to it.phase }, "the same weeks")
        assertEquals(before.runs().filter { it.scheduledOn < from }.map { it.id }, after.runs().filter { it.scheduledOn < from }.map { it.id }, "this week stays")
        val rest = after.runs().filter { it.scheduledOn >= from }
        assertEquals(race.id, rest.single { it.kind == ScheduledWorkoutKind.RACE }.id)
        assertTrue(rest.none { it.id != race.id && it.scheduledOn.dayOfWeek.isoDayNumber in setOf(1, 3, 5) }, "the new rest days")
        val quiet = assertNotNull(after.inputs.quietUntil)
        assertEquals(from.plus(21, DateTimeUnit.DAY), quiet)
        assertTrue(rest.none { it.scheduledOn < quiet && (it.role == WorkoutRole.INTERVALS || it.role == WorkoutRole.THRESHOLD) }, "nothing hard at first")
        assertTrue(after.weeks.flatMap { it.workouts }.any { it.definition.sport == Sport.STRENGTH && it.scheduledOn >= from }, "strength goes around the new days")
        assertEquals(4 * 3600, after.inputs.currentWeeklySeconds, "a new plan still counts what it was built from")

        // Again, and it hurts no more: the quiet weeks go with it.
        val well = reshape(token, id, ReshapePlanRequest(wishes = PlanWishesDto(effort = PlanEffort.HARDER))).decode<PlanDto>()
        assertNull(well.inputs.quietUntil)
        assertEquals(3, well.inputs.runDaysPerWeek)
        assertEquals(listOf(1, 3, 5), well.inputs.restDays)

        assertEquals(listOf("restDays:TOO_MANY"), reshape(token, id, ReshapePlanRequest(runDaysPerWeek = 6)).problem(400).fieldErrors.map { "${it.field}:${it.code}" })
        assertEquals(404, reshape(register().accessToken, id, ReshapePlanRequest()).response.status, "someone else's")
        perform(postAction(ApiPaths.planPause(id), token))
        assertEquals(ErrorCodes.INVALID_STATE, reshape(token, id, ReshapePlanRequest()).problem(409).code)
    }

    @Test
    fun `how a run felt is kept until the run is taken off it`() {
        val token = register().accessToken
        val made = active(token, vo2max)
        val first = made.runs().first()
        fun feel(id: String, feeling: RunFeeling?, by: String = token) = perform(put(ApiPaths.scheduledWorkoutFeeling(id), SetFeelingRequest(feeling), by))
        assertEquals(ErrorCodes.INVALID_STATE, feel(first.id, RunFeeling.HARD).problem(409).code, "not run yet")
        val activity = run(token, 0)
        jdbc.sql("update scheduled_workout set scheduled_on = :d where id = :id").param("d", today.toJavaLocalDate()).param("id", UUID.fromString(first.id)).update()
        fun workout() = perform(get(ApiPaths.scheduledWorkout(first.id), token)).decode<ScheduledWorkoutDto>()
        if (workout().status != ScheduledWorkoutStatus.COMPLETED) perform(post(ApiPaths.scheduledWorkoutMatch(first.id), MatchActivityRequest(activity), token))
        assertEquals(RunFeeling.HARD, feel(first.id, RunFeeling.HARD).decode<ScheduledWorkoutDto>().feeling)
        assertEquals(RunFeeling.HARD, workout().feeling)
        assertEquals(404, feel(first.id, RunFeeling.EASY, register().accessToken).response.status)
        perform(postAction(ApiPaths.scheduledWorkoutUnmatch(first.id), token))
        assertNull(workout().feeling)
    }

    @Test
    fun `a plan that isn't followed offers to fit what is run, only to apps that know how`() {
        val token = register().accessToken
        val id = active(token, vo2max.copy(startDate = null)).summary.id
        // Three weeks in, with two short runs in the last two weeks.
        startedEarlier(id, 21)
        run(token, today.dayOfWeek.isoDayNumber + 2)
        run(token, today.dayOfWeek.isoDayNumber + 8)
        assertNotEquals(AdviceKind.FIT_TO_RUNS, advice(token, reshape = false)?.kind, "an older app couldn't read it")
        val offer = assertNotNull(advice(token))
        assertEquals(AdviceKind.FIT_TO_RUNS, offer.kind)
        assertTrue(offer.ranSeconds!! < offer.plannedSeconds!! / 2, "$offer")
        val before = plan(token, id)
        val left = perform(post(ApiPaths.PLAN_ADVICE_ACCEPT + "?reshape=true", AdviceAnswerRequest(offer.id), token)).decode<PlanAdviceDto>()
        assertNotEquals(AdviceKind.FIT_TO_RUNS, left.advice?.kind)
        val after = plan(token, id)
        assertEquals(offer.from, after.inputs.reshapedFrom)
        fun PlanDto.ahead() = weeks.filter { it.startsOn >= offer.from!! }.sumOf { it.planned.seconds }
        assertTrue(after.ahead() < before.ahead(), "less from now on: ${before.ahead()} to ${after.ahead()}")
        assertEquals(before.summary.endDate, after.summary.endDate)
    }
}
