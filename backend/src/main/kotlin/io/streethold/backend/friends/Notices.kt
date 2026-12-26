package io.streethold.backend.friends

import io.streethold.backend.account.ProfilePhotos
import io.streethold.backend.common.instant
import io.streethold.backend.common.toOffsetDateTime
import io.streethold.backend.common.userId
import io.streethold.backend.common.uuid
import io.streethold.contracts.api.ApiPaths
import io.streethold.contracts.api.friends.NoticeDto
import io.streethold.contracts.api.friends.NoticeKind
import io.streethold.contracts.api.friends.NoticesDto
import io.streethold.contracts.api.friends.NoticesSeenRequest
import io.streethold.contracts.api.friends.PersonRowDto
import java.time.Clock
import java.util.UUID
import kotlin.time.Instant
import kotlin.time.toKotlinInstant
import org.springframework.http.HttpStatus
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.stereotype.Service
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

/** What others did that concerns someone, read from the likes, comments and follows themselves: what is taken back is gone here too. */
@Service
class Notices(private val jdbc: JdbcClient, private val clock: Clock) {
    private fun now() = clock.instant().toKotlinInstant()

    fun of(userId: UUID): NoticesDto = NoticesDto(
        asked(userId, "select n.*, p.display_name, ${ProfilePhotos.SHOWN}, w.username, n.at > me.notices_seen_at as new $FROM order by n.at desc, n.id limit ${NoticesDto.MOST}").query { rs, _ ->
            NoticeDto(
                rs.getString("id"), NoticeKind.valueOf(rs.getString("kind")),
                PersonRowDto(rs.uuid("who").toString(), rs.getString("display_name"), photo = rs.getString("photo_key")?.let(ProfilePhotos::tag), username = rs.getString("username")),
                rs.instant("at"), run = rs.getString("run"), text = rs.getString("text"), new = rs.getBoolean("new"),
            )
        }.list(),
    )

    /** No more than the list holds. */
    fun unread(userId: UUID): Int = asked(userId, "select count(*) from (select 1 $FROM and n.at > me.notices_seen_at limit ${NoticesDto.MOST}) c").query(Int::class.java).single()

    /** Never back, and never past now. */
    fun seen(userId: UUID, until: Instant) {
        jdbc.sql("update user_profile set notices_seen_at = greatest(notices_seen_at, cast(:t as timestamptz)) where user_id = :u").param("t", minOf(until, now()).toOffsetDateTime()).param("u", userId).update()
    }

    private fun asked(userId: UUID, sql: String) = jdbc.sql(sql).param("u", userId).param("from", (now() - FriendRuns.LOOKS_BACK).toOffsetDateTime())

    private companion object {
        /** An invite joins two at the same moment: nobody let the other in. */
        const val FROM = """
            from (
                select 'LIKE' as kind, 'like-' || c.activity_id || '-' || c.user_id as id, c.user_id as who, c.at, cast(c.activity_id as text) as run, cast(null as text) as text
                from cheer c join activity a on a.id = c.activity_id where a.user_id = :u and c.user_id <> :u and a.deleted_at is null
                union all
                select 'COMMENT', 'comment-' || c.id, c.user_id, c.at, cast(c.activity_id as text), c.text
                from run_comment c join activity a on a.id = c.activity_id where a.user_id = :u and c.user_id <> :u and a.deleted_at is null
                union all
                select 'REPLY', 'comment-' || c.id, c.user_id, c.at, cast(c.activity_id as text), c.text
                from run_comment c join activity r on r.id = c.activity_id and r.user_id = c.user_id
                where exists (select 1 from run_comment m where m.activity_id = c.activity_id and m.user_id = :u and m.at <= c.at) and c.activity_id in (select a.id ${FriendRuns.SEEN})
                union all
                select case when f.accepted then 'FOLLOW' else 'ASK' end, 'follow-' || f.user_id, f.user_id, f.since, null, null
                from follow f where f.followed_id = :u and not (f.accepted and f.known)
                union all
                select 'ACCEPTED', 'accepted-' || f.followed_id, f.followed_id, f.since, null, null
                from follow f where f.user_id = :u and f.accepted and f.known
                  and not exists (select 1 from follow o where o.user_id = f.followed_id and o.followed_id = :u and o.since = f.since)
            ) n
            join user_profile p on p.user_id = n.who join user_account w on w.id = n.who join user_profile me on me.user_id = :u
            where n.at >= :from and not exists (select 1 from user_block b where (b.user_id = :u and b.blocked_id = n.who) or (b.user_id = n.who and b.blocked_id = :u))
        """
    }
}

@RestController
class NoticesController(private val notices: Notices) {
    @GetMapping(ApiPaths.NOTICES)
    fun notices(@AuthenticationPrincipal jwt: Jwt): NoticesDto = notices.of(jwt.userId())

    @PutMapping(ApiPaths.NOTICES)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun noticesSeen(@AuthenticationPrincipal jwt: Jwt, @RequestBody request: NoticesSeenRequest) = notices.seen(jwt.userId(), request.until)
}
