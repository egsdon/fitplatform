package io.fitplatform.backend

import io.fitplatform.backend.coach.CoachProperties
import io.fitplatform.backend.coach.CoachSnapshotService
import io.fitplatform.backend.coach.ScriptedCoachModel
import io.fitplatform.backend.coach.model.CoachModel
import io.fitplatform.backend.coach.model.ModelMessage
import io.fitplatform.backend.coach.proposal.CallOutcome
import io.fitplatform.backend.coach.proposal.CoachRepository
import io.fitplatform.backend.coach.proposal.CoachReviewService
import io.fitplatform.backend.common.ApiException
import io.fitplatform.backend.training.PlanRepository
import io.fitplatform.backend.training.ScheduledWorkoutService
import io.fitplatform.backend.training.TrainingSupport
import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.coach.CoachAnswer
import io.fitplatform.contracts.api.coach.CoachProposalDto
import io.fitplatform.contracts.api.coach.CoachProposalListDto
import io.fitplatform.contracts.api.coach.Provenance
import io.fitplatform.contracts.api.coach.ProposalStatus
import io.fitplatform.contracts.api.coach.ProposedChange
import io.fitplatform.contracts.api.error.ErrorCodes
import io.fitplatform.contracts.api.plan.CreateScheduledWorkoutRequest
import io.fitplatform.contracts.api.plan.ScheduledWorkoutDto
import io.fitplatform.contracts.api.plan.ScheduledWorkoutStatus
import io.fitplatform.contracts.api.plan.UpdateScheduledWorkoutRequest
import io.fitplatform.contracts.workout.StepDuration
import io.fitplatform.contracts.workout.StepIntent
import io.fitplatform.contracts.workout.StepTarget
import io.fitplatform.contracts.workout.WorkoutDefinition
import io.fitplatform.contracts.workout.WorkoutStep
import kotlinx.datetime.TimeZone
import kotlinx.datetime.todayIn
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.support.StaticListableBeanFactory
import org.springframework.http.HttpStatus
import org.springframework.transaction.support.TransactionTemplate
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Clock

class CoachReviewApiTest : IntegrationTest() {
    @Autowired private lateinit var model: ScriptedCoachModel

    @Autowired private lateinit var calls: CoachRepository

    private val today = Clock.System.todayIn(TimeZone.of("Europe/Belgrade"))

    @BeforeEach
    fun clearScript() = model.reset()

    private fun easy(minutes: Int) = WorkoutDefinition(
        sport = Sport.RUNNING, name = "Easy $minutes",
        steps = listOf(WorkoutStep.Single(StepIntent.ACTIVE, StepDuration.Time(minutes * 60), StepTarget.HeartRateZone(2))),
    )

    private fun workout(token: String, minutes: Int) =
        perform(post(ApiPaths.SCHEDULED_WORKOUTS, CreateScheduledWorkoutRequest(today, easy(minutes)), token)).decode<ScheduledWorkoutDto>()

    private fun answer(vararg changes: ProposedChange) = CoachAnswer(
        summary = "You ran this week. Today's run is a little shorter, as your max heart rate isn't known yet.",
        citations = listOf("running.weeksWithRunning"),
        unknowns = listOf("heart.maxHr"),
        changes = changes.toList(),
    )

    private fun review(token: String?) = perform(postAction(ApiPaths.COACH_ADAPTATIONS_RUN, token))

    @Test
    fun `a review proposes, you apply, and every call is logged`() {
        val auth = register()
        val token = auth.accessToken
        val run = workout(token, 30)
        model.answer(answer(ProposedChange.Replace(run.id, easy(20), "Shorter, to start the week fresh.")))

        val proposal = review(token).decode<CoachProposalDto>()
        assertEquals(ProposalStatus.PENDING, proposal.status)
        assertEquals(today, proposal.basedOn)
        assertEquals("test/scripted", proposal.model)
        assertEquals("weekly-review-1", proposal.promptVersion)
        val change = proposal.changes.single()
        assertEquals(run.id, change.before?.id)
        assertEquals(1200, change.estimate?.durationSeconds)
        assertEquals(Provenance.MEASURED, proposal.citations.single().fact.provenance)
        assertEquals("heart.maxHr", proposal.unknowns.single().path)
        assertTrue(proposal.unknowns.single().reason.isNotBlank())

        // What the model was given: the instructions, then the data with the workout it may change.
        val request = model.requests.single()
        assertTrue("running coach" in request.system)
        assertTrue(run.id in request.messages.single().text && "\"lastDay\"" in request.messages.single().text)
        assertTrue(request.schema.toString().contains("\"REPLACE\""))

        val list = perform(get(ApiPaths.COACH_PROPOSALS, token)).decode<CoachProposalListDto>()
        assertEquals(listOf(proposal.id), list.items.map { it.id })
        assertTrue(list.modelConnected)

        // Nothing changed until you apply it.
        assertEquals(1800, perform(get(ApiPaths.scheduledWorkout(run.id), token)).decode<ScheduledWorkoutDto>().estimate.durationSeconds)
        val applied = perform(postAction(ApiPaths.coachProposalApply(proposal.id), token)).decode<CoachProposalDto>()
        assertEquals(ProposalStatus.APPLIED, applied.status)
        assertNotNull(applied.decidedAt)
        assertEquals(1200, perform(get(ApiPaths.scheduledWorkout(run.id), token)).decode<ScheduledWorkoutDto>().estimate.durationSeconds)
        assertEquals(ErrorCodes.INVALID_STATE, perform(postAction(ApiPaths.coachProposalApply(proposal.id), token)).problem(409).code)

        val logged = calls.callsOf(UUID.fromString(auth.userId)).single()
        assertEquals(CallOutcome.ACCEPTED, logged.outcome)
        assertEquals("WEEKLY_REVIEW", logged.purpose)
        assertEquals(UUID.fromString(proposal.id), logged.proposalId)
        assertTrue(token !in logged.request && "running coach" in logged.request)
    }

    @Test
    fun `an answer that breaks the rules goes back once with what was wrong, and two bad ones propose nothing`() {
        val auth = register()
        val token = auth.accessToken
        model.answer(answer(ProposedChange.Skip("not-a-workout", "Rest.")))
        model.reply("Sorry, I can't help with that.")

        assertEquals(ErrorCodes.COACH_UNAVAILABLE, review(token).problem(502).code)
        val second = model.requests.last().messages
        assertEquals(listOf(ModelMessage.Role.USER, ModelMessage.Role.ASSISTANT, ModelMessage.Role.USER), second.map { it.role })
        assertTrue("There's no workout not-a-workout" in second.last().text, second.last().text)

        val logged = calls.callsOf(UUID.fromString(auth.userId))
        assertEquals(listOf(1 to CallOutcome.REJECTED, 2 to CallOutcome.INVALID), logged.map { it.attempt to it.outcome })
        assertTrue(logged[0].problems.single().startsWith("changes[0]: There's no workout"))
        assertTrue(perform(get(ApiPaths.COACH_PROPOSALS, token)).decode<CoachProposalListDto>().items.isEmpty())

        // An unknown field is not the schema either; the corrected answer, with nothing to change, is a note.
        model.reply("""{"summary": "Fine.", "citations": [], "unknowns": [], "changes": [], "mood": "happy"}""")
        model.answer(answer())
        val note = review(token).decode<CoachProposalDto>()
        assertEquals(ProposalStatus.NOTE, note.status)
        assertEquals(ErrorCodes.INVALID_STATE, perform(postAction(ApiPaths.coachProposalDismiss(note.id), token)).problem(409).code)
    }

    @Test
    fun `a proposal goes stale when its workout changes or a newer review replaces it`() {
        val token = register().accessToken
        val run = workout(token, 30)
        val shorter = answer(ProposedChange.Replace(run.id, easy(20), "Shorter."))
        model.answer(shorter, shorter)

        val first = review(token).decode<CoachProposalDto>()
        val second = review(token).decode<CoachProposalDto>()
        val items = perform(get(ApiPaths.COACH_PROPOSALS, token)).decode<CoachProposalListDto>().items
        assertEquals(listOf(second.id to ProposalStatus.PENDING, first.id to ProposalStatus.STALE), items.map { it.id to it.status })
        assertEquals("A newer review replaced it.", items[1].staleReason)

        // You change the workout yourself: the proposal no longer applies, and stays marked so.
        val edit = patch(ApiPaths.scheduledWorkout(run.id), UpdateScheduledWorkoutRequest(definition = easy(25)), token)
            .header(ApiPaths.HEADER_IF_MATCH, "\"${run.version}\"")
        assertEquals(200, perform(edit).response.status)
        val stale = perform(postAction(ApiPaths.coachProposalApply(second.id), token)).problem(409)
        assertTrue("was changed since" in stale.detail.orEmpty(), stale.detail)
        val after = perform(get(ApiPaths.COACH_PROPOSALS, token)).decode<CoachProposalListDto>().items.first()
        assertEquals(ProposalStatus.STALE, after.status)
        assertEquals(1500, perform(get(ApiPaths.scheduledWorkout(run.id), token)).decode<ScheduledWorkoutDto>().estimate.durationSeconds)

        // Dismissing one that is waiting.
        model.answer(answer(ProposedChange.Skip(run.id, "Rest today.")))
        val third = review(token).decode<CoachProposalDto>()
        assertEquals(ProposalStatus.DISMISSED, perform(postAction(ApiPaths.coachProposalDismiss(third.id), token)).decode<CoachProposalDto>().status)
        assertEquals(ScheduledWorkoutStatus.PLANNED, perform(get(ApiPaths.scheduledWorkout(run.id), token)).decode<ScheduledWorkoutDto>().status)
    }

    @Test
    fun `reviews are limited per day, before the model is asked`() {
        val token = register().accessToken
        repeat(5) { model.answer(answer()) }
        repeat(5) { assertEquals(200, review(token).response.status) }
        val res = review(token)
        assertEquals(ErrorCodes.RATE_LIMITED, res.problem(429).code)
        assertTrue(res.response.getHeader("Retry-After")!!.toLong() in 1..86_400)
        assertEquals(5, model.requests.size)
    }

    @Test
    fun `without a model the coach says it isn't connected, and the rest needs you signed in`(
        @Autowired properties: CoachProperties,
        @Autowired snapshots: CoachSnapshotService,
        @Autowired support: TrainingSupport,
        @Autowired plans: PlanRepository,
        @Autowired workouts: ScheduledWorkoutService,
        @Autowired tx: TransactionTemplate,
    ) {
        val auth = register()
        val none = StaticListableBeanFactory().getBeanProvider(CoachModel::class.java)
        val service = CoachReviewService(none, properties, snapshots, support, plans, workouts, calls, tx)
        val e = assertFailsWith<ApiException> { service.review(UUID.fromString(auth.userId)) }
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE to ErrorCodes.COACH_NOT_CONNECTED, e.status to e.code)

        review(null).problem(401)
        perform(postAction(ApiPaths.coachProposalApply(UUID.randomUUID().toString()), auth.accessToken)).problem(404)
    }
}
