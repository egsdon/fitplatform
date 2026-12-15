package io.fitplatform.backend

import io.fitplatform.backend.coach.ScriptedCoachModel
import io.fitplatform.backend.coach.proposal.CoachRepository
import io.fitplatform.backend.coach.proposal.CoachWeeklyReview
import io.fitplatform.backend.coach.proposal.CoachWeeklyReview.Companion.dueMonday
import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.ContractsJson
import io.fitplatform.contracts.api.coach.CoachAnswer
import io.fitplatform.contracts.api.coach.CoachProposalListDto
import io.fitplatform.contracts.api.coach.ProposalStatus
import io.fitplatform.contracts.api.plan.CreatePlanDraftRequest
import io.fitplatform.contracts.api.plan.PlanDto
import io.fitplatform.contracts.api.plan.TrainingGoal
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atTime
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.minus
import kotlinx.datetime.toInstant
import kotlinx.datetime.todayIn
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock

class CoachWeeklyReviewTest : IntegrationTest() {
    @Autowired private lateinit var weekly: CoachWeeklyReview
    @Autowired private lateinit var model: ScriptedCoachModel
    @Autowired private lateinit var coach: CoachRepository

    private val zone = TimeZone.of("Europe/Belgrade")

    // This week's Monday: a review asked for today counts as asked for on that Monday, or after it.
    private val monday = Clock.System.todayIn(zone).let { it.minus(it.dayOfWeek.isoDayNumber - 1, DateTimeUnit.DAY) }

    @AfterEach
    fun clearScript() = model.reset()

    @Test
    fun `it is due on Mondays from the hour set, in local time`() {
        val mon = LocalDate(2026, 12, 14)
        assertNull(dueMonday(LocalDateTime(2026, 12, 13, 23, 0), 6), "Sunday night")
        assertNull(dueMonday(mon.atTime(5, 59), 6), "before six")
        assertEquals(mon, dueMonday(mon.atTime(6, 0), 6))
        assertEquals(mon, dueMonday(mon.atTime(23, 59), 6))
        assertNull(dueMonday(LocalDateTime(2026, 12, 15, 7, 0), 6), "Tuesday")
    }

    @Test
    fun `on Monday morning everyone with an active plan is reviewed once, unless they already asked`() {
        model.fallback = ContractsJson.encodeToString(
            CoachAnswer.serializer(),
            CoachAnswer("Your week looks on track.", listOf("running.weeks[0].seconds"), emptyList(), emptyList()),
        )
        val planned = activePlan()
        val noPlan = register()
        val asked = activePlan()
        assertEquals(200, perform(postAction(ApiPaths.COACH_ADAPTATIONS_RUN, asked.accessToken)).response.status)

        val early = weekly.runDue(monday.atTime(5, 0).toInstant(zone))
        assertFalse(planned.id in early, "not before six")

        val reviewed = weekly.runDue(monday.atTime(7, 0).toInstant(zone))
        assertTrue(planned.id in reviewed)
        assertFalse(UUID.fromString(noPlan.userId) in reviewed, "no plan, no review")
        assertFalse(asked.id in reviewed, "already asked that day")
        assertEquals(CoachWeeklyReview.ASKED, coach.weekOutcome(asked.id, monday))
        assertEquals(CoachWeeklyReview.REVIEWED, coach.weekOutcome(planned.id, monday))
        val list = perform(get(ApiPaths.COACH_PROPOSALS, planned.accessToken)).decode<CoachProposalListDto>()
        assertEquals(listOf(ProposalStatus.NOTE), list.items.map { it.status })

        assertFalse(planned.id in weekly.runDue(monday.atTime(8, 0).toInstant(zone)), "once a week")
        assertEquals(1, perform(get(ApiPaths.COACH_PROPOSALS, planned.accessToken)).decode<CoachProposalListDto>().items.size)
    }

    @Test
    fun `a review the model couldn't give is tried again the next hour`() {
        val planned = activePlan()
        // Answers that break the rules: nothing is proposed, and the week isn't taken.
        model.fallback = ContractsJson.encodeToString(CoachAnswer.serializer(), CoachAnswer("Look at this.", listOf("no.such.fact"), emptyList(), emptyList()))
        val tries = model.requests.size
        assertFalse(planned.id in weekly.runDue(monday.atTime(9, 0).toInstant(zone)))
        assertNull(coach.weekOutcome(planned.id, monday))
        assertTrue(model.requests.size >= tries + 2)
    }

    private class Planned(val id: UUID, val accessToken: String)

    private fun activePlan(): Planned {
        val tokens = register()
        val draft = perform(
            post(
                ApiPaths.PLAN_DRAFTS,
                CreatePlanDraftRequest(
                    goal = TrainingGoal.GENERAL_FITNESS,
                    weeks = 6,
                    runDaysPerWeek = 4,
                    restDays = listOf(1, 5),
                    currentWeeklySeconds = 3 * 3600,
                    longestRecentRunSeconds = 75 * 60,
                ),
                tokens.accessToken,
            ),
        ).decode<PlanDto>()
        assertEquals(200, perform(postAction(ApiPaths.planApprove(draft.summary.id), tokens.accessToken)).response.status)
        return Planned(UUID.fromString(tokens.userId), tokens.accessToken)
    }
}
