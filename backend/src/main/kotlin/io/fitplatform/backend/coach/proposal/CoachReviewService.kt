package io.fitplatform.backend.coach.proposal

import io.fitplatform.backend.coach.CoachProperties
import io.fitplatform.backend.coach.CoachSnapshotService
import io.fitplatform.backend.coach.SnapshotFacts
import io.fitplatform.backend.coach.model.CoachModel
import io.fitplatform.backend.coach.model.CoachModelException
import io.fitplatform.backend.coach.model.CoachPrompts
import io.fitplatform.backend.coach.model.ModelMessage
import io.fitplatform.backend.coach.model.ModelRequest
import io.fitplatform.backend.common.ApiException
import io.fitplatform.backend.common.Uuid7
import io.fitplatform.backend.training.PlanRepository
import io.fitplatform.backend.training.ScheduledWorkoutService
import io.fitplatform.backend.training.TrainingSupport
import io.fitplatform.backend.training.effectiveStatus
import io.fitplatform.backend.training.engine.PlanGenerator
import io.fitplatform.backend.training.invalidState
import io.fitplatform.backend.training.notFound
import io.fitplatform.contracts.api.ContractsJson
import io.fitplatform.contracts.api.coach.CitedFactDto
import io.fitplatform.contracts.api.coach.CoachAnswer
import io.fitplatform.contracts.api.coach.CoachProposalDto
import io.fitplatform.contracts.api.coach.MissingFactDto
import io.fitplatform.contracts.api.coach.ProposalChangeDto
import io.fitplatform.contracts.api.coach.ProposalStatus
import io.fitplatform.contracts.api.coach.ProposedChange
import io.fitplatform.contracts.api.error.ErrorCodes
import io.fitplatform.contracts.api.plan.CreateScheduledWorkoutRequest
import io.fitplatform.contracts.api.plan.PlanStatus
import io.fitplatform.contracts.api.plan.UpdateScheduledWorkoutRequest
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import org.springframework.beans.factory.ObjectProvider
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.support.TransactionTemplate
import java.util.UUID
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

/** The proposal can't be applied any more; it is marked so, and that is kept although the request fails. */
class ProposalStaleException(detail: String) :
    ApiException(HttpStatus.CONFLICT, ErrorCodes.INVALID_STATE, "The proposal is out of date", detail)

/**
 * The weekly review: the coach's model reads the snapshot and the calendar and may propose changes, which become a
 * proposal only when they pass [ProposalGuard]. An answer that doesn't is sent back once with what was wrong; when
 * no answer passes, nothing is proposed. Every call is logged. Applying a proposal changes the calendar through
 * [ScheduledWorkoutService], after checking it still fits.
 */
@Service
class CoachReviewService(
    private val models: ObjectProvider<CoachModel>,
    private val properties: CoachProperties,
    private val snapshots: CoachSnapshotService,
    private val support: TrainingSupport,
    private val plans: PlanRepository,
    private val workouts: ScheduledWorkoutService,
    private val coach: CoachRepository,
    private val tx: TransactionTemplate,
) {
    val connected: Boolean get() = models.ifAvailable != null

    fun review(userId: UUID): CoachProposalDto {
        val model = models.ifAvailable ?: throw ApiException(
            HttpStatus.SERVICE_UNAVAILABLE,
            ErrorCodes.COACH_NOT_CONNECTED,
            "The coach isn't connected yet",
            "Its language model isn't set up on this server. Your snapshot is ready: GET ${io.fitplatform.contracts.api.ApiPaths.COACH_SNAPSHOT}.",
        )
        val time = support.userTime(userId)
        val input = tx.execute { guardInput(userId, time.today) }!!
        val system = CoachPrompts.system(CoachPrompts.WEEKLY_REVIEW)
        val messages = mutableListOf(ModelMessage(ModelMessage.Role.USER, CoachPrompts.weeklyReview(input)))

        for (attempt in 1..properties.attempts.coerceAtLeast(1)) {
            val request = ModelRequest(system, messages.toList(), CoachPrompts.ANSWER_SCHEMA, properties.maxOutputTokens)
            val callId = Uuid7.next()
            tx.executeWithoutResult {
                if (attempt == 1) checkRate(userId, support.userTime(userId).now)
                coach.startCall(callId, userId, CoachPrompts.PURPOSE_WEEKLY_REVIEW, CoachPrompts.WEEKLY_REVIEW, model.name, attempt, logged(request), support.userTime(userId).now)
            }
            val started = System.nanoTime()
            val reply = try {
                model.complete(request)
            } catch (e: CoachModelException) {
                coach.finishCall(callId, CallOutcome.FAILED, null, listOf(e.message ?: "The model failed."), null, null, null, elapsedMs(started))
                throw unavailable("The coach's model didn't answer. Try again later.")
            }
            val ms = elapsedMs(started)
            val read = runCatching { CoachPrompts.strict.decodeFromString(CoachAnswer.serializer(), reply.text) }
            read.exceptionOrNull()?.let { if (it !is SerializationException && it !is IllegalArgumentException) throw it }
            val answer = read.getOrNull()
            val violations = answer?.let { ProposalGuard.check(it, input) }.orEmpty()
            if (answer != null && violations.isEmpty()) {
                return tx.execute {
                    val proposal = proposal(answer, input, model.name, support.userTime(userId).now)
                    coach.insertProposal(userId, proposal)
                    coach.supersede(userId, UUID.fromString(proposal.id), proposal.createdAt)
                    coach.finishCall(callId, CallOutcome.ACCEPTED, reply.text, emptyList(), reply.inputTokens, reply.outputTokens, reply.costMicros, ms, UUID.fromString(proposal.id))
                    proposal
                }!!
            }
            val problems = if (answer == null) listOf("Not an answer in the schema: ${read.exceptionOrNull()?.message?.lineSequence()?.firstOrNull()}") else violations.map { v -> v.change?.let { "changes[$it]: ${v.message}" } ?: v.message }
            coach.finishCall(callId, if (answer == null) CallOutcome.INVALID else CallOutcome.REJECTED, reply.text, problems, reply.inputTokens, reply.outputTokens, reply.costMicros, ms)
            messages += ModelMessage(ModelMessage.Role.ASSISTANT, reply.text)
            messages += ModelMessage(ModelMessage.Role.USER, CoachPrompts.retry(problems))
        }
        throw unavailable("The coach's answers didn't keep to the training rules, so nothing was proposed. Try again later.")
    }

    @Transactional(readOnly = true)
    fun list(userId: UUID): List<CoachProposalDto> {
        val today = support.userTime(userId).today
        return coach.listProposals(userId, LIST_LIMIT).map { p -> expired(p, today)?.let { p.copy(status = ProposalStatus.STALE, staleReason = it) } ?: p }
    }

    @Transactional(noRollbackFor = [ProposalStaleException::class])
    fun apply(userId: UUID, id: UUID): CoachProposalDto {
        val time = support.userTime(userId)
        val proposal = pending(userId, id)
        val stale = expired(proposal, time.today) ?: changedSince(userId, proposal) ?: ProposalGuard.checkChanges(
            proposal.changes.map { it.change },
            guardInput(userId, time.today),
        ).firstOrNull()?.let { "It no longer fits the training rules: ${it.message}" }
        if (stale != null) {
            coach.decide(userId, id, ProposalStatus.STALE, time.now, stale)
            throw ProposalStaleException(stale)
        }
        proposal.changes.forEach { c ->
            val before = c.before
            when (val change = c.change) {
                is ProposedChange.Move -> workouts.update(userId, UUID.fromString(change.workoutId), before!!.version, UpdateScheduledWorkoutRequest(scheduledOn = change.to))
                is ProposedChange.Replace -> workouts.update(userId, UUID.fromString(change.workoutId), before!!.version, UpdateScheduledWorkoutRequest(definition = change.definition))
                is ProposedChange.Skip -> workouts.skip(userId, UUID.fromString(change.workoutId))
                is ProposedChange.Add -> workouts.create(userId, CreateScheduledWorkoutRequest(change.on, change.definition))
            }
        }
        coach.decide(userId, id, ProposalStatus.APPLIED, time.now)
        return coach.findProposal(userId, id)!!
    }

    @Transactional
    fun dismiss(userId: UUID, id: UUID): CoachProposalDto {
        pending(userId, id)
        coach.decide(userId, id, ProposalStatus.DISMISSED, support.userTime(userId).now)
        return coach.findProposal(userId, id)!!
    }

    private fun pending(userId: UUID, id: UUID): CoachProposalDto {
        val proposal = coach.findProposal(userId, id, forUpdate = true) ?: throw notFound("Proposal")
        if (proposal.status != ProposalStatus.PENDING) {
            throw invalidState("Not waiting for you", "This proposal is ${proposal.status}: only a pending one can be applied or dismissed.")
        }
        return proposal
    }

    /** The calendar around a review: last week to the end of the next. */
    private fun guardInput(userId: UUID, today: LocalDate): GuardInput {
        val list = plans.workoutsBetween(userId, PlanGenerator.monday(today).minus(7, DateTimeUnit.DAY), ProposalGuard.windowEnd(today))
        val current = plans.currentPlan(userId)
            ?.takeIf { effectiveStatus(it, today).let { s -> s == PlanStatus.ACTIVE || s == PlanStatus.PAUSED } }
        val bounds = list.mapNotNull { it.planId }.distinct().mapNotNull { id ->
            plans.findPlan(userId, UUID.fromString(id))?.let { id to (it.startDate..it.endDate) }
        }.toMap()
        return GuardInput(
            today = today,
            snapshot = snapshots.snapshot(userId),
            workouts = list,
            phases = current?.let { plans.weeksOf(it.id) }.orEmpty().associate { it.startsOn to it.phase },
            plans = bounds,
        )
    }

    private fun proposal(answer: CoachAnswer, input: GuardInput, model: String, now: Instant): CoachProposalDto {
        val facts = SnapshotFacts.of(input.snapshot)
        val missing = input.snapshot.missing.associateBy { it.path }
        val byId = input.workouts.associateBy { it.id }
        return CoachProposalDto(
            id = Uuid7.next().toString(),
            status = if (answer.changes.isEmpty()) ProposalStatus.NOTE else ProposalStatus.PENDING,
            summary = answer.summary.trim(),
            changes = answer.changes.map { c ->
                when (c) {
                    is ProposedChange.Move -> ProposalChangeDto(c, byId[c.workoutId])
                    is ProposedChange.Skip -> ProposalChangeDto(c, byId[c.workoutId])
                    is ProposedChange.Replace -> ProposalChangeDto(c, byId[c.workoutId], ProposalGuard.estimate(c.definition, input))
                    is ProposedChange.Add -> ProposalChangeDto(c, null, ProposalGuard.estimate(c.definition, input))
                }
            },
            citations = answer.citations.distinct().map { CitedFactDto(it, facts.getValue(it)) },
            unknowns = answer.unknowns.distinct().map { MissingFactDto(it, missing.getValue(it).reason) },
            basedOn = input.today,
            model = model,
            promptVersion = CoachPrompts.WEEKLY_REVIEW,
            createdAt = now,
        )
    }

    /** Why a pending proposal can no longer be applied because time passed; null if it still can. */
    private fun expired(p: CoachProposalDto, today: LocalDate): String? {
        if (p.status != ProposalStatus.PENDING) return null
        val days = p.changes.flatMap { c ->
            listOfNotNull(c.before?.scheduledOn) + when (val change = c.change) {
                is ProposedChange.Move -> listOf(change.to)
                is ProposedChange.Add -> listOf(change.on)
                else -> emptyList()
            }
        }
        return if (days.any { it < today }) "Some of its days have passed." else null
    }

    /** Why it can't be applied because a workout it changes was changed since; null if none was. */
    private fun changedSince(userId: UUID, p: CoachProposalDto): String? = p.changes.firstNotNullOfOrNull { c ->
        val before = c.before ?: return@firstNotNullOfOrNull null
        val now = plans.findWorkout(userId, UUID.fromString(before.id))
        when {
            now == null -> "“${before.definition.name}” was deleted since."
            now.version != before.version -> "“${before.definition.name}” was changed since."
            else -> null
        }
    }

    /** At most [CoachProperties.reviewsPerDay] reviews in 24 hours. Takes a lock, so call it in the transaction that logs the call. */
    private fun checkRate(userId: UUID, now: Instant) {
        coach.lockReviews(userId)
        val recent = coach.reviewsSince(userId, now - 24.hours)
        if (recent.size >= properties.reviewsPerDay) {
            val retry = (recent.first() + 24.hours - now).inWholeSeconds.coerceAtLeast(1)
            throw ApiException(
                HttpStatus.TOO_MANY_REQUESTS,
                ErrorCodes.RATE_LIMITED,
                "Enough reviews for today",
                "The coach reviews your training up to ${properties.reviewsPerDay} times a day.",
                retryAfterSeconds = retry,
            )
        }
    }

    /** The request as logged: everything the model was sent. No keys: those live in the adapter. */
    private fun logged(request: ModelRequest): String = ContractsJson.encodeToString(
        JsonObject.serializer(),
        buildJsonObject {
            put("system", request.system)
            putJsonArray("messages") {
                request.messages.forEach { m -> add(buildJsonObject { put("role", m.role.name); put("text", m.text) }) }
            }
            put("maxOutputTokens", request.maxOutputTokens)
        },
    )

    private fun elapsedMs(started: Long) = ((System.nanoTime() - started) / 1_000_000).toInt()

    private fun unavailable(detail: String) = ApiException(HttpStatus.BAD_GATEWAY, ErrorCodes.COACH_UNAVAILABLE, "No proposal this time", detail)

    companion object {
        const val LIST_LIMIT = 20
    }
}
