package io.fitplatform.backend.coach.proposal

import io.fitplatform.backend.common.instant
import io.fitplatform.backend.common.instantOrNull
import io.fitplatform.backend.common.toOffsetDateTime
import io.fitplatform.backend.common.uuid
import io.fitplatform.contracts.api.ContractsJson
import io.fitplatform.contracts.api.coach.CitedFactDto
import io.fitplatform.contracts.api.coach.CoachProposalDto
import io.fitplatform.contracts.api.coach.MissingFactDto
import io.fitplatform.contracts.api.coach.ProposalChangeDto
import io.fitplatform.contracts.api.coach.ProposalStatus
import kotlinx.datetime.LocalDate
import kotlinx.datetime.toJavaLocalDate
import kotlinx.datetime.toKotlinLocalDate
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Repository
import java.sql.ResultSet
import java.util.UUID
import kotlin.time.Instant

enum class CallOutcome { STARTED, ACCEPTED, INVALID, REJECTED, FAILED }

/** Proposals, and the log of calls to the coach's model. */
@Repository
class CoachRepository(private val jdbc: JdbcClient) {
    private val changes = ListSerializer(ProposalChangeDto.serializer())
    private val citations = ListSerializer(CitedFactDto.serializer())
    private val unknowns = ListSerializer(MissingFactDto.serializer())
    private val problems = ListSerializer(String.serializer())

    // ── Proposals ──────────────────────────────────────────────────

    fun insertProposal(userId: UUID, p: CoachProposalDto) {
        jdbc.sql(
            """
            insert into coach_proposal (id, user_id, status, summary, changes, citations, unknowns, based_on, model,
              prompt_version, created_at)
            values (:id, :u, :status, :summary, cast(:changes as jsonb), cast(:citations as jsonb), cast(:unknowns as jsonb),
              :basedOn, :model, :prompt, :now)
            """,
        )
            .param("id", UUID.fromString(p.id)).param("u", userId).param("status", p.status.name).param("summary", p.summary)
            .param("changes", ContractsJson.encodeToString(changes, p.changes))
            .param("citations", ContractsJson.encodeToString(citations, p.citations))
            .param("unknowns", ContractsJson.encodeToString(unknowns, p.unknowns))
            .param("basedOn", p.basedOn.toJavaLocalDate()).param("model", p.model).param("prompt", p.promptVersion)
            .param("now", p.createdAt.toOffsetDateTime())
            .update()
    }

    fun findProposal(userId: UUID, id: UUID, forUpdate: Boolean = false): CoachProposalDto? =
        jdbc.sql("select * from coach_proposal where id = :id and user_id = :u ${if (forUpdate) "for update" else ""}")
            .param("id", id).param("u", userId)
            .query { rs, _ -> rs.toProposal() }.optional().orElse(null)

    fun listProposals(userId: UUID, limit: Int): List<CoachProposalDto> =
        jdbc.sql("select * from coach_proposal where user_id = :u order by created_at desc, id desc limit :n")
            .param("u", userId).param("n", limit)
            .query { rs, _ -> rs.toProposal() }.list()

    fun decide(userId: UUID, id: UUID, status: ProposalStatus, now: Instant, staleReason: String? = null) {
        jdbc.sql("update coach_proposal set status = :s, decided_at = :now, stale_reason = :why where id = :id and user_id = :u")
            .param("s", status.name).param("now", now.toOffsetDateTime()).param("why", staleReason).param("id", id).param("u", userId)
            .update()
    }

    /** A newer review replaces the ones still waiting. */
    fun supersede(userId: UUID, keep: UUID, now: Instant) {
        jdbc.sql(
            """
            update coach_proposal set status = 'STALE', decided_at = :now, stale_reason = 'A newer review replaced it.'
            where user_id = :u and status = 'PENDING' and id <> :keep
            """,
        ).param("now", now.toOffsetDateTime()).param("u", userId).param("keep", keep).update()
    }

    // ── Model calls ────────────────────────────────────────────────

    /** Serializes this user's reviews until the transaction ends, so two can't both pass the rate limit. */
    fun lockReviews(userId: UUID) {
        jdbc.sql("select pg_advisory_xact_lock(:key)")
            .param("key", userId.mostSignificantBits xor userId.leastSignificantBits xor REVIEW_LOCK)
            .query { _, _ -> }.list()
    }

    /** When each review since [since] started (its first call), oldest first. */
    fun reviewsSince(userId: UUID, since: Instant): List<Instant> =
        jdbc.sql("select created_at from coach_model_call where user_id = :u and attempt = 1 and created_at > :since order by created_at")
            .param("u", userId).param("since", since.toOffsetDateTime())
            .query { rs, _ -> rs.instant("created_at") }.list()

    /** Who has an active plan: the people the Monday review is for. */
    fun activePlanUsers(): List<UUID> =
        jdbc.sql("select user_id from training_plan where status = 'ACTIVE'").query { rs, _ -> rs.getObject("user_id", UUID::class.java) }.list()

    /** Claims [userId]'s review for the week of [monday]; false if it was claimed already. */
    fun claimWeek(userId: UUID, monday: LocalDate, now: Instant): Boolean =
        jdbc.sql("insert into coach_weekly_review (user_id, week_of, claimed_at) values (:u, :w, :now) on conflict do nothing")
            .param("u", userId).param("w", monday.toJavaLocalDate()).param("now", now.toOffsetDateTime()).update() == 1

    fun finishWeek(userId: UUID, monday: LocalDate, outcome: String) {
        jdbc.sql("update coach_weekly_review set outcome = :o where user_id = :u and week_of = :w")
            .param("o", outcome).param("u", userId).param("w", monday.toJavaLocalDate()).update()
    }

    /** Gives the claim back, so the review is tried again. */
    fun releaseWeek(userId: UUID, monday: LocalDate) {
        jdbc.sql("delete from coach_weekly_review where user_id = :u and week_of = :w").param("u", userId).param("w", monday.toJavaLocalDate()).update()
    }

    fun weekOutcome(userId: UUID, monday: LocalDate): String? =
        jdbc.sql("select outcome from coach_weekly_review where user_id = :u and week_of = :w")
            .param("u", userId).param("w", monday.toJavaLocalDate()).query { rs, _ -> rs.getString("outcome") ?: "" }.optional().orElse(null)

    /** Whether a review was given since [since], asked for or not. */
    fun reviewedSince(userId: UUID, since: Instant): Boolean =
        jdbc.sql("select exists (select 1 from coach_proposal where user_id = :u and created_at >= :since)")
            .param("u", userId).param("since", since.toOffsetDateTime()).query(Boolean::class.java).single()

    fun startCall(id: UUID, userId: UUID, purpose: String, promptVersion: String, model: String, attempt: Int, request: String, now: Instant) {
        jdbc.sql(
            """
            insert into coach_model_call (id, user_id, purpose, prompt_version, model, attempt, request, outcome, created_at)
            values (:id, :u, :purpose, :prompt, :model, :attempt, cast(:request as jsonb), 'STARTED', :now)
            """,
        )
            .param("id", id).param("u", userId).param("purpose", purpose).param("prompt", promptVersion).param("model", model)
            .param("attempt", attempt).param("request", request).param("now", now.toOffsetDateTime())
            .update()
    }

    fun finishCall(
        id: UUID,
        outcome: CallOutcome,
        response: String?,
        problemList: List<String>,
        inputTokens: Int?,
        outputTokens: Int?,
        costMicros: Long?,
        latencyMs: Int,
        proposalId: UUID? = null,
    ) {
        jdbc.sql(
            """
            update coach_model_call set outcome = :outcome, response = :response, problems = cast(:problems as jsonb),
              input_tokens = :in, output_tokens = :out, cost_micros = :cost, latency_ms = :ms, proposal_id = :p
            where id = :id
            """,
        )
            .param("outcome", outcome.name).param("response", response)
            .param("problems", problemList.takeIf { it.isNotEmpty() }?.let { ContractsJson.encodeToString(problems, it) })
            .param("in", inputTokens).param("out", outputTokens).param("cost", costMicros).param("ms", latencyMs)
            .param("p", proposalId).param("id", id)
            .update()
    }

    /** The calls for a review's proposal and the user's latest ones, for tests and debugging. */
    fun callsOf(userId: UUID): List<LoggedCall> =
        jdbc.sql("select * from coach_model_call where user_id = :u order by created_at, attempt")
            .param("u", userId)
            .query { rs, _ ->
                LoggedCall(
                    rs.uuid("id"), rs.getString("purpose"), rs.getString("prompt_version"), rs.getString("model"), rs.getInt("attempt"),
                    rs.getString("request"), rs.getString("response"), CallOutcome.valueOf(rs.getString("outcome")),
                    rs.getString("problems")?.let { ContractsJson.decodeFromString(problems, it) }.orEmpty(),
                    rs.getObject("proposal_id", UUID::class.java),
                )
            }.list()

    private fun ResultSet.toProposal() = CoachProposalDto(
        id = uuid("id").toString(),
        status = ProposalStatus.valueOf(getString("status")),
        summary = getString("summary"),
        changes = ContractsJson.decodeFromString(changes, getString("changes")),
        citations = ContractsJson.decodeFromString(citations, getString("citations")),
        unknowns = ContractsJson.decodeFromString(unknowns, getString("unknowns")),
        basedOn = getObject("based_on", java.time.LocalDate::class.java).toKotlinLocalDate(),
        model = getString("model"),
        promptVersion = getString("prompt_version"),
        createdAt = instant("created_at"),
        decidedAt = instantOrNull("decided_at"),
        staleReason = getString("stale_reason"),
    )

    companion object {
        private const val REVIEW_LOCK = 0x636f616368L // "coach"
    }
}

class LoggedCall(
    val id: UUID,
    val purpose: String,
    val promptVersion: String,
    val model: String,
    val attempt: Int,
    val request: String,
    val response: String?,
    val outcome: CallOutcome,
    val problems: List<String>,
    val proposalId: UUID?,
)
