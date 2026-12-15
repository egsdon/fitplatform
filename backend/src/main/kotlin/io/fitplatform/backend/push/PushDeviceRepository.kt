package io.fitplatform.backend.push

import io.fitplatform.backend.common.Uuid7
import io.fitplatform.backend.common.instant
import io.fitplatform.backend.common.toOffsetDateTime
import io.fitplatform.contracts.api.push.ExportedPushDeviceDto
import io.fitplatform.contracts.api.push.PushPlatform
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Repository
import java.util.UUID
import kotlin.time.Instant

class PushDevice(val platform: PushPlatform, val token: String)

/** V10__push_device.sql. */
@Repository
class PushDeviceRepository(private val jdbc: JdbcClient) {

    /** Adds or refreshes [token], moving it to [userId] if another account had it. Keeps each account's newest [keep]. */
    fun register(userId: UUID, platform: PushPlatform, token: String, now: Instant, keep: Int = MAX_PER_ACCOUNT) {
        jdbc.sql(
            """
            insert into push_device (id, user_id, platform, token, registered_at, last_seen_at)
            values (:id, :u, :p, :t, :now, :now)
            on conflict (token) do update set
                registered_at = case when push_device.user_id = excluded.user_id then push_device.registered_at else excluded.registered_at end,
                user_id = excluded.user_id,
                platform = excluded.platform,
                last_seen_at = excluded.last_seen_at
            """.trimIndent(),
        ).param("id", Uuid7.next()).param("u", userId).param("p", platform.name).param("t", token)
            .param("now", now.toOffsetDateTime()).update()
        jdbc.sql(
            """
            delete from push_device where user_id = :u and id not in
                (select id from push_device where user_id = :u order by last_seen_at desc, id desc limit :keep)
            """.trimIndent(),
        ).param("u", userId).param("keep", keep).update()
    }

    /** On signing out. Only the account's own: another account can't stop pushes to a phone it doesn't have. */
    fun remove(userId: UUID, token: String): Int =
        jdbc.sql("delete from push_device where user_id = :u and token = :t").param("u", userId).param("t", token).update()

    /** Firebase or Apple said the address is no longer valid. */
    fun removeToken(token: String): Int = jdbc.sql("delete from push_device where token = :t").param("t", token).update()

    /** The account's phones seen since [seenSince]; older ones are removed first. */
    fun active(userId: UUID, seenSince: Instant): List<PushDevice> {
        jdbc.sql("delete from push_device where user_id = :u and last_seen_at < :since")
            .param("u", userId).param("since", seenSince.toOffsetDateTime()).update()
        return jdbc.sql("select platform, token from push_device where user_id = :u order by last_seen_at desc")
            .param("u", userId)
            .query { rs, _ -> PushDevice(PushPlatform.valueOf(rs.getString("platform")), rs.getString("token")) }
            .list()
    }

    fun export(userId: UUID): List<ExportedPushDeviceDto> =
        jdbc.sql("select platform, registered_at, last_seen_at from push_device where user_id = :u order by registered_at")
            .param("u", userId)
            .query { rs, _ ->
                ExportedPushDeviceDto(PushPlatform.valueOf(rs.getString("platform")), rs.instant("registered_at"), rs.instant("last_seen_at"))
            }
            .list()

    companion object {
        /** More phones than anyone uses; an account that signs in on more drops the one unseen the longest. */
        const val MAX_PER_ACCOUNT = 10
    }
}
