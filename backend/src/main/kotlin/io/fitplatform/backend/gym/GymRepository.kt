package io.fitplatform.backend.gym

import io.fitplatform.backend.common.instant
import io.fitplatform.backend.common.toOffsetDateTime
import io.fitplatform.backend.common.uuid
import io.fitplatform.contracts.api.gym.GymExerciseDto
import io.fitplatform.contracts.api.gym.GymSessionDto
import io.fitplatform.contracts.api.ContractsJson
import java.sql.ResultSet
import java.util.UUID
import kotlin.time.Instant
import kotlinx.serialization.builtins.ListSerializer
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Repository

/** A strength activity: its original file's key, if it has one. */
class GymActivity(val fileKey: String?)

@Repository
class GymRepository(private val jdbc: JdbcClient) {
    private val list = ListSerializer(GymExerciseDto.serializer())

    /** Newest first. */
    fun all(userId: UUID): List<GymSessionDto> =
        jdbc.sql("$SELECT where g.user_id = :u and a.deleted_at is null order by a.start_at desc, a.id").param("u", userId).query { rs, _ -> rs.toSession() }.list()

    /** Null when it isn't a strength activity of theirs. */
    fun activity(userId: UUID, id: UUID): GymActivity? =
        jdbc.sql("select fit_file_key from activity where id = :id and user_id = :u and deleted_at is null and sport = 'STRENGTH'")
            .param("id", id).param("u", userId).query { rs, _ -> GymActivity(rs.getString("fit_file_key")) }.optional().orElse(null)

    fun save(userId: UUID, activityId: UUID, exercises: List<GymExerciseDto>, now: Instant) {
        jdbc.sql(
            """
            insert into gym_session (activity_id, user_id, exercises, updated_at) values (:id, :u, cast(:e as jsonb), :now)
            on conflict (activity_id) do update set exercises = excluded.exercises, updated_at = excluded.updated_at
            """,
        ).param("id", activityId).param("u", userId).param("e", ContractsJson.encodeToString(list, exercises)).param("now", now.toOffsetDateTime()).update()
    }

    fun delete(userId: UUID, activityId: UUID) {
        jdbc.sql("delete from gym_session where activity_id = :id and user_id = :u").param("id", activityId).param("u", userId).update()
    }

    private fun ResultSet.toSession() = GymSessionDto(uuid("activity_id").toString(), instant("start_at"), ContractsJson.decodeFromString(list, getString("exercises")))

    private companion object {
        const val SELECT = "select g.activity_id, a.start_at, g.exercises from gym_session g join activity a on a.id = g.activity_id"
    }
}
