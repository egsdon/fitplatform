package io.fitplatform.backend

import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.error.ErrorCodes
import io.fitplatform.contracts.api.journey.NewLetterRequest
import io.fitplatform.contracts.api.journey.PlanLetterDto
import io.fitplatform.contracts.api.plan.CreatePlanDraftRequest
import io.fitplatform.contracts.api.plan.PlanDto
import io.fitplatform.contracts.api.plan.TrainingGoal
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.time.Clock
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.todayIn
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.simple.JdbcClient

class PlanLetterApiTest : IntegrationTest() {
    @Autowired private lateinit var jdbc: JdbcClient
    private val today = Clock.System.todayIn(TimeZone.of("Europe/Belgrade"))

    private fun plan(token: String, goal: TrainingGoal) = perform(
        post(
            ApiPaths.PLAN_DRAFTS,
            CreatePlanDraftRequest(
                goal = goal, raceDate = today.plus(70, DateTimeUnit.DAY).takeIf { goal != TrainingGoal.GENERAL_FITNESS }, weeks = 6.takeIf { goal == TrainingGoal.GENERAL_FITNESS },
                runDaysPerWeek = 4, restDays = listOf(1, 5), currentWeeklySeconds = 3 * 3600, longestRecentRunSeconds = 75 * 60,
            ),
            token,
        ),
    ).also { assertEquals(201, it.response.status, it.response.contentAsString) }.decode<PlanDto>().summary.id

    private fun read(token: String, plan: String) = perform(get(ApiPaths.planLetter(plan), token)).decode<PlanLetterDto>().letter
    private fun write(token: String, plan: String, text: String) = perform(post(ApiPaths.planLetter(plan), NewLetterRequest(text), token))

    @Test
    fun `a letter stays closed until race day, and is written once`() {
        val token = register().accessToken
        val plan = plan(token, TrainingGoal.HALF_MARATHON)
        assertNull(read(token, plan))
        write(token, plan, "  ").problem(400)
        write(token, plan, "x".repeat(4001)).problem(400)
        val sent = write(token, plan, " You did it. \n").also { assertEquals(201, it.response.status) }.decode<PlanLetterDto>().letter
        assertEquals(today.plus(70, DateTimeUnit.DAY), assertNotNull(sent).opensOn)
        assertNull(sent.text, "not even the answer has its words")
        assertNull(assertNotNull(read(token, plan)).text)
        assertEquals(ErrorCodes.INVALID_STATE, write(token, plan, "Again").problem(409).code)

        val other = register().accessToken
        perform(get(ApiPaths.planLetter(plan), other)).problem(404)
        write(other, plan, "Not mine").problem(404)

        jdbc.sql("update training_plan set race_date = :d where id = :id").param("d", java.time.LocalDate.parse("$today")).param("id", UUID.fromString(plan)).update()
        assertEquals("You did it.", read(token, plan)?.text)
    }

    @Test
    fun `a plan without a race has no letter`() {
        val token = register().accessToken
        val plan = plan(token, TrainingGoal.GENERAL_FITNESS)
        assertEquals(ErrorCodes.INVALID_STATE, write(token, plan, "Hello").problem(409).code)
        assertNull(read(token, plan))
    }
}
