package io.fitplatform.backend.friends

import io.fitplatform.backend.common.ApiException
import io.fitplatform.backend.common.instant
import io.fitplatform.backend.common.toOffsetDateTime
import io.fitplatform.backend.common.uuid
import io.fitplatform.backend.plus.PlusService
import io.fitplatform.contracts.api.error.ErrorCodes
import io.fitplatform.contracts.api.error.FieldError
import io.fitplatform.contracts.api.friends.LiveAnswerDto
import io.fitplatform.contracts.api.friends.LiveCheer
import io.fitplatform.contracts.api.friends.LiveHeardDto
import io.fitplatform.contracts.api.friends.LiveRunDto
import io.fitplatform.contracts.api.friends.LiveUpdateRequest
import java.time.Clock
import java.util.UUID
import kotlin.time.Duration.Companion.minutes
import kotlin.time.toKotlinInstant
import org.springframework.http.HttpStatus
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

/** Runs their runners show while they go on, and what friends shout at them. */
@Service
class LiveRuns(private val jdbc: JdbcClient, private val plus: PlusService, private val clock: Clock) {
    fun of(userId: UUID): List<LiveRunDto> = jdbc.sql(
        """
        select l.user_id, p.display_name, l.distance_m, l.seconds, l.updated_at, (select count(*) from live_cheer c where c.runner_id = l.user_id and c.user_id = :u) as sent
        from live_run l join friendship f on f.friend_id = l.user_id and f.user_id = :u join user_profile p on p.user_id = l.user_id
        where l.updated_at >= :since order by l.started_at
        """,
    ).param("u", userId).param("since", (now() - QUIET).toOffsetDateTime()).query { rs, _ ->
        LiveRunDto(
            rs.uuid("user_id").toString(), rs.getString("display_name"), rs.getDouble("distance_m"), rs.getInt("seconds"), rs.instant("updated_at"),
            (LiveRunDto.CHEERS - rs.getInt("sent")).coerceAtLeast(0),
        )
    }.list()

    /** The run goes on, or is [LiveUpdateRequest.done]. Answers with the cheers the phone doesn't have yet. */
    @Transactional
    fun update(userId: UUID, run: LiveUpdateRequest): LiveAnswerDto {
        if (run.done) {
            jdbc.sql("delete from live_run where user_id = :u").param("u", userId).update()
            return LiveAnswerDto()
        }
        plus.need(userId)
        if (!run.distanceM.isFinite() || run.distanceM < 0 || run.seconds < 0) throw ApiException.validation(listOf(FieldError("distanceM", "INVALID", "Not a run")))
        val started = run.startedAt.toOffsetDateTime()
        // Another run than the last one: that one and its cheers go. So do those whose phone went quiet for good.
        jdbc.sql("delete from live_run where user_id = :u and started_at <> :s or updated_at < :old").param("u", userId).param("s", started).param("old", (now() - FORGOTTEN).toOffsetDateTime()).update()
        jdbc.sql(
            """
            insert into live_run (user_id, started_at, distance_m, seconds, updated_at) values (:u, :s, :m, :t, :now)
            on conflict (user_id) do update set distance_m = excluded.distance_m, seconds = excluded.seconds, updated_at = excluded.updated_at
            """,
        ).param("u", userId).param("s", started).param("m", run.distanceM).param("t", run.seconds).param("now", now().toOffsetDateTime()).update()
        return LiveAnswerDto(
            jdbc.sql("select c.n, p.display_name, c.cheer from live_cheer c join user_profile p on p.user_id = c.user_id where c.runner_id = :u and c.n > :n order by c.n limit 5")
                .param("u", userId).param("n", run.heard).query { rs, _ -> LiveHeardDto(rs.getLong("n"), rs.getString("display_name"), LiveCheer.valueOf(rs.getString("cheer"))) }.list(),
        )
    }

    @Transactional
    fun cheer(userId: UUID, runner: UUID, cheer: LiveCheer) {
        val run = of(userId).firstOrNull { it.id == runner.toString() } ?: throw missing("Run")
        if (run.cheersLeft == 0) throw ApiException(HttpStatus.CONFLICT, ErrorCodes.INVALID_STATE, "That's enough for one run")
        jdbc.sql("insert into live_cheer (runner_id, user_id, cheer, at) values (:r, :u, :c, :now)")
            .param("r", runner).param("u", userId).param("c", cheer.name).param("now", now().toOffsetDateTime()).update()
    }

    private fun now() = clock.instant().toKotlinInstant()

    private companion object {
        /** Without a word for this long, someone is no longer out running: twenty missed updates. */
        val QUIET = 10.minutes
        val FORGOTTEN = (24 * 60).minutes
    }
}
