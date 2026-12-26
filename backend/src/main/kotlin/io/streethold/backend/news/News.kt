package io.streethold.backend.news

import io.streethold.backend.common.instant
import io.streethold.backend.common.toOffsetDateTime
import io.streethold.backend.common.userId
import io.streethold.backend.common.uuid
import io.streethold.backend.friends.Notices
import io.streethold.contracts.api.ApiPaths
import io.streethold.contracts.api.news.MessageDto
import io.streethold.contracts.api.news.NewsDto
import java.time.Clock
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlin.time.toKotlinInstant
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.stereotype.Component
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RestController

/** Who has the app in front of them now. In memory only: nothing keeps when someone was here. */
@Component
class Online(private val clock: Clock) {
    private val seen = ConcurrentHashMap<UUID, Instant>()

    fun here(userId: UUID) {
        seen[userId] = clock.instant().toKotlinInstant()
    }

    fun ids(): Set<UUID> {
        val since = clock.instant().toKotlinInstant() - WINDOW
        seen.values.removeIf { it < since }
        return seen.keys.toSet()
    }

    private companion object {
        /** One question of the app may get lost or be late. */
        val WINDOW = (NewsDto.EVERY_S * 5 / 2).seconds
    }
}

/** What the admins tell everyone. */
@Component
class Announcements(private val jdbc: JdbcClient, private val clock: Clock) {
    class Shown(val id: UUID, val text: String, val at: Instant, val until: Instant)

    private fun now() = clock.instant().toKotlinInstant()

    fun current(): Shown? = jdbc.sql("select id, text, at, until from announcement where until > :now order by at desc limit 1").param("now", now().toOffsetDateTime())
        .query { rs, _ -> Shown(rs.uuid("id"), rs.getString("text"), rs.instant("at"), rs.instant("until")) }.optional().orElse(null)

    fun show(text: String, days: Int) {
        end()
        jdbc.sql("insert into announcement (id, text, at, until) values (:id, :t, :now, :until)").param("id", UUID.randomUUID()).param("t", text)
            .param("now", now().toOffsetDateTime()).param("until", (now() + days.days).toOffsetDateTime()).update()
    }

    /** False when none was there. */
    fun end(): Boolean = jdbc.sql("update announcement set until = :now where until > :now").param("now", now().toOffsetDateTime()).update() > 0
}

@RestController
class NewsController(private val announcements: Announcements, private val online: Online, private val notices: Notices) {
    @GetMapping(ApiPaths.NEWS)
    fun news(@AuthenticationPrincipal jwt: Jwt): NewsDto {
        online.here(jwt.userId())
        return NewsDto(announcements.current()?.let { MessageDto(it.id.toString(), it.text) }, notices.unread(jwt.userId()))
    }
}
