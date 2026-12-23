package io.fitplatform.backend.friends

import io.fitplatform.backend.common.ApiException
import io.fitplatform.backend.common.instant
import io.fitplatform.backend.common.toOffsetDateTime
import io.fitplatform.backend.common.uuid
import io.fitplatform.backend.plus.PlusService
import io.fitplatform.contracts.api.activity.EffortType
import io.fitplatform.contracts.api.error.ErrorCodes
import io.fitplatform.contracts.api.error.FieldError
import io.fitplatform.contracts.api.friends.RelayDto
import io.fitplatform.contracts.api.friends.RelayLegDto
import io.fitplatform.contracts.rank.PointRun
import java.time.Clock
import java.util.UUID
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlin.time.toKotlinInstant
import org.springframework.http.HttpStatus
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

/** A crew running one after the other. Worked out from the runs each time, so one that comes late or goes still counts right. */
@Service
class Relays(private val jdbc: JdbcClient, private val crews: Crews, private val plus: PlusService, private val clock: Clock) {
    private class Runner(val id: UUID, val name: String, val stays: Boolean)

    fun of(userId: UUID): RelayDto? {
        val crew = crews.mine(userId) ?: return null
        val (leg, started) = jdbc.sql("select leg_m, started_at from crew_relay where crew_id = :c").param("c", crew)
            .query { rs, _ -> rs.getInt("leg_m") to rs.instant("started_at") }.optional().orElse(null) ?: return null
        val runners = jdbc.sql(
            """
            select l.user_id, p.display_name, exists (select 1 from crew_member m where m.crew_id = l.crew_id and m.user_id = l.user_id) as stays
            from crew_relay_leg l join user_profile p on p.user_id = l.user_id where l.crew_id = :c order by l.position
            """,
        ).param("c", crew).query { rs, _ -> Runner(rs.uuid("user_id"), rs.getString("display_name"), rs.getBoolean("stays")) }.list()
        var baton: Instant? = started
        val legs = runners.mapNotNull { r ->
            val ran = baton?.let { ran(r.id, leg, it) }
            // Whoever left without running is passed over.
            if (ran == null && !r.stays) return@mapNotNull null
            baton = ran?.second
            RelayLegDto(r.name, ran?.first, you = r.id == userId)
        }
        return RelayDto(leg, legs)
    }

    /** The seconds and the end of the first run begun after [since] that holds the leg. */
    private fun ran(userId: UUID, legM: Int, since: Instant): Pair<Int, Instant>? = jdbc.sql(
        """
        select a.start_at, coalesce(a.elapsed_s, 0) as took, e.elapsed_s from activity a join activity_best_effort e on e.activity_id = a.id and e.effort_type = :t
        where a.user_id = :u and a.sport = 'RUNNING' and a.source <> 'MANUAL' and a.deleted_at is null and a.start_at >= :since and coalesce(a.avg_speed_mps, 0) <= :fastest
        order by a.start_at limit 1
        """,
    ).param("t", TYPES.getValue(legM).name).param("u", userId).param("since", since.toOffsetDateTime()).param("fastest", PointRun.FASTEST_MPS)
        .query { rs, _ -> rs.getDouble("elapsed_s").roundToInt() to rs.instant("start_at") + rs.getDouble("took").seconds }.optional().orElse(null)

    /** Everyone in the crew now, in a new order each time. The one before goes, but not while it is on. */
    @Transactional
    fun start(userId: UUID, legM: Int) {
        if (legM !in RelayDto.LEGS) throw ApiException.validation(listOf(FieldError("legM", "INVALID", "Pick one of the distances")))
        val crew = crews.mine(userId) ?: throw missing("Crew")
        plus.need(userId)
        jdbc.sql("select id from crew where id = :c for update").param("c", crew).query { rs, _ -> rs.uuid("id") }.single()
        if (of(userId)?.done == false) throw ApiException(HttpStatus.CONFLICT, ErrorCodes.INVALID_STATE, "Your crew's relay is still on")
        val runners = jdbc.sql("select user_id from crew_member where crew_id = :c").param("c", crew).query { rs, _ -> rs.uuid("user_id") }.list().shuffled()
        if (runners.size < 2) throw ApiException(HttpStatus.CONFLICT, ErrorCodes.INVALID_STATE, "A relay needs two runners")
        jdbc.sql("delete from crew_relay where crew_id = :c").param("c", crew).update()
        jdbc.sql("insert into crew_relay (crew_id, leg_m, started_at) values (:c, :m, :now)").param("c", crew).param("m", legM).param("now", clock.instant().toKotlinInstant().toOffsetDateTime()).update()
        runners.forEachIndexed { i, who ->
            jdbc.sql("insert into crew_relay_leg (crew_id, user_id, position) values (:c, :u, :p)").param("c", crew).param("u", who).param("p", i).update()
        }
    }

    /** Anyone in it can end it: someone may be hurt or away. */
    fun stop(userId: UUID) {
        val crew = crews.mine(userId) ?: throw missing("Crew")
        if (jdbc.sql("delete from crew_relay where crew_id = :c").param("c", crew).update() == 0) throw missing("Relay")
    }

    private companion object {
        val TYPES = mapOf(1_000 to EffortType.KM_1, 5_000 to EffortType.KM_5, 10_000 to EffortType.KM_10)
    }
}
