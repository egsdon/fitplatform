package io.fitplatform.backend.training.advice

import io.fitplatform.backend.common.toOffsetDateTime
import io.fitplatform.backend.common.uuid
import io.fitplatform.contracts.api.ContractsJson
import io.fitplatform.contracts.api.plan.BreakReason
import io.fitplatform.contracts.api.plan.PlanBreakDto
import io.fitplatform.contracts.api.plan.ScheduledWorkoutDto
import kotlinx.datetime.LocalDate
import kotlinx.datetime.toJavaLocalDate
import kotlinx.datetime.toKotlinLocalDate
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Repository
import java.sql.ResultSet
import java.sql.Types
import java.util.UUID
import kotlin.time.Instant

/** A workout before a break changed it, and the version the break left it at: a later change of its own is kept. */
@Serializable
class BeforeBreak(val workout: ScheduledWorkoutDto, val versionAfter: Long)

class StoredBreak(val planId: UUID, val dto: PlanBreakDto, val changes: List<BeforeBreak>)

/** Answers to suggestions, and breaks from a plan (V22__plan_advice.sql). */
@Repository
class PlanAdviceRepository(private val jdbc: JdbcClient) {

    fun answers(userId: UUID): Map<String, LocalDate> =
        jdbc.sql("select subject, answered_on from plan_advice_answer where user_id = :u").param("u", userId)
            .query { rs, _ -> rs.getString("subject") to rs.day("answered_on")!! }.list().toMap()

    fun saveAnswer(userId: UUID, subject: String, on: LocalDate) {
        jdbc.sql(
            """
            insert into plan_advice_answer (user_id, subject, answered_on) values (:u, :s, :on)
            on conflict (user_id, subject) do update set answered_on = excluded.answered_on
            """,
        ).param("u", userId).param("s", subject).param("on", on.toJavaLocalDate()).update()
    }

    fun insertBreak(userId: UUID, planId: UUID, b: PlanBreakDto, changes: List<BeforeBreak>, now: Instant) {
        jdbc.sql(
            """
            insert into plan_break (id, user_id, plan_id, reason, from_day, to_day, easy_until, changes, created_at)
            values (:id, :u, :plan, :reason, :from, :to, :easy, cast(:changes as jsonb), :now)
            """,
        ).param("id", UUID.fromString(b.id)).param("u", userId).param("plan", planId).param("reason", b.reason.name)
            .param("from", b.from.toJavaLocalDate()).param("to", b.to.toJavaLocalDate()).param("easy", b.easyUntil?.toJavaLocalDate(), Types.DATE)
            .param("changes", ContractsJson.encodeToString(changesSerializer, changes)).param("now", now.toOffsetDateTime()).update()
    }

    /** The plan's breaks that aren't over on [today] and weren't ended, the first first. */
    fun openBreaks(userId: UUID, planId: UUID, today: LocalDate): List<StoredBreak> =
        jdbc.sql("select * from plan_break where user_id = :u and plan_id = :p and ended_at is null and to_day >= :today order by from_day")
            .param("u", userId).param("p", planId).param("today", today.toJavaLocalDate()).query { rs, _ -> rs.toBreak() }.list()

    fun findOpen(userId: UUID, id: UUID): StoredBreak? =
        jdbc.sql("select * from plan_break where user_id = :u and id = :id and ended_at is null for update")
            .param("u", userId).param("id", id).query { rs, _ -> rs.toBreak() }.optional().orElse(null)

    fun endBreak(id: UUID, now: Instant) {
        jdbc.sql("update plan_break set ended_at = :now where id = :id").param("id", id).param("now", now.toOffsetDateTime()).update()
    }

    fun allBreaks(userId: UUID): List<PlanBreakDto> =
        jdbc.sql("select * from plan_break where user_id = :u order by from_day, created_at").param("u", userId).query { rs, _ -> rs.toBreak().dto }.list()

    private fun ResultSet.toBreak() = StoredBreak(
        uuid("plan_id"),
        PlanBreakDto(uuid("id").toString(), BreakReason.valueOf(getString("reason")), day("from_day")!!, day("to_day")!!, day("easy_until")),
        ContractsJson.decodeFromString(changesSerializer, getString("changes")),
    )

    private fun ResultSet.day(column: String) = getObject(column, java.time.LocalDate::class.java)?.toKotlinLocalDate()

    private companion object {
        val changesSerializer = ListSerializer(BeforeBreak.serializer())
    }
}
