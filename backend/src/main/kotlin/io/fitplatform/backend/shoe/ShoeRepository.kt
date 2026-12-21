package io.fitplatform.backend.shoe

import io.fitplatform.backend.common.toOffsetDateTime
import io.fitplatform.backend.common.uuid
import io.fitplatform.contracts.api.activity.ActivityShoeDto
import io.fitplatform.contracts.api.activity.ShoeDto
import java.sql.ResultSet
import java.time.LocalDate
import java.util.UUID
import kotlin.time.Instant
import kotlinx.datetime.toKotlinLocalDate
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Repository
import org.springframework.transaction.annotation.Transactional

@Repository
class ShoeRepository(private val jdbc: JdbcClient) {
    /** In use first (the default first), then retired; each oldest first. Deleted runs don't count. */
    fun all(userId: UUID): List<ShoeDto> = jdbc.sql("$SELECT where s.user_id = :u group by s.id order by s.retired_at is not null, s.is_default desc, s.created_at, s.id")
        .param("u", userId).query { rs, _ -> rs.toShoe() }.list()

    fun find(userId: UUID, id: UUID): ShoeDto? = jdbc.sql("$SELECT where s.user_id = :u and s.id = :id group by s.id")
        .param("u", userId).param("id", id).query { rs, _ -> rs.toShoe() }.optional().orElse(null)

    fun count(userId: UUID): Int = jdbc.sql("select count(*) from shoe where user_id = :u").param("u", userId).query(Int::class.java).single()

    /** The first shoe in use becomes the default, so new runs get it without a second step. */
    @Transactional
    fun insert(userId: UUID, id: UUID, name: String, startDistanceM: Double, addedOn: kotlinx.datetime.LocalDate, inUseFrom: Instant, now: Instant) {
        jdbc.sql(
            """
            insert into shoe (id, user_id, name, start_distance_m, is_default, added_on, in_use_from, created_at)
            values (:id, :u, :name, :start,
              not exists (select 1 from shoe where user_id = :u and is_default), :on, :from, :now)
            """.trimIndent(),
        ).param("id", id).param("u", userId).param("name", name).param("start", startDistanceM)
            .param("on", LocalDate.parse(addedOn.toString())).param("from", inUseFrom.toOffsetDateTime()).param("now", now.toOffsetDateTime())
            .update()
    }

    @Transactional
    fun update(userId: UUID, id: UUID, name: String?, startDistanceM: Double?, makeDefault: Boolean, retired: Boolean?, now: Instant) {
        if (makeDefault) {
            jdbc.sql("update shoe set is_default = false where user_id = :u and is_default and id <> :id").param("u", userId).param("id", id).update()
        }
        jdbc.sql(
            """
            update shoe set
              name = coalesce(:name, name),
              start_distance_m = coalesce(:start, start_distance_m),
              retired_at = case when :retired is null then retired_at when :retired then coalesce(retired_at, :now) end,
              is_default = case when :retired then false when :makeDefault then true else is_default end
            where user_id = :u and id = :id
            """.trimIndent(),
        ).param("u", userId).param("id", id).param("name", name).param("start", startDistanceM)
            .param("retired", retired, java.sql.Types.BOOLEAN).param("makeDefault", makeDefault).param("now", now.toOffsetDateTime())
            .update()
    }

    /** Its runs keep their distance and lose the shoe. */
    fun delete(userId: UUID, id: UUID): Boolean =
        jdbc.sql("delete from shoe where user_id = :u and id = :id").param("u", userId).param("id", id).update() > 0

    fun ofActivity(activityId: UUID): ActivityShoeDto? =
        jdbc.sql("select s.id, s.name from activity a join shoe s on s.id = a.shoe_id where a.id = :a").param("a", activityId)
            .query { rs, _ -> ActivityShoeDto(rs.uuid("id").toString(), rs.getString("name")) }.optional().orElse(null)

    /** False when the activity isn't the user's. */
    fun setOnActivity(userId: UUID, activityId: UUID, shoeId: UUID?): Boolean =
        jdbc.sql("update activity set shoe_id = :s where id = :a and user_id = :u and deleted_at is null")
            .param("s", shoeId).param("a", activityId).param("u", userId).update() > 0

    private fun ResultSet.toShoe() = ShoeDto(
        id = uuid("id").toString(),
        name = getString("name"),
        startDistanceM = getDouble("start_distance_m"),
        distanceM = getDouble("distance_m"),
        runs = getInt("runs"),
        isDefault = getBoolean("is_default"),
        retired = getBoolean("retired"),
        addedOn = getObject("added_on", LocalDate::class.java).toKotlinLocalDate(),
    )

    private companion object {
        const val SELECT = """
            select s.id, s.name, s.start_distance_m, s.is_default, s.retired_at is not null as retired, s.added_on,
                   s.start_distance_m + coalesce(sum(a.distance_m), 0) as distance_m, count(a.id) as runs
            from shoe s left join activity a on a.shoe_id = s.id and a.deleted_at is null
        """
    }
}
