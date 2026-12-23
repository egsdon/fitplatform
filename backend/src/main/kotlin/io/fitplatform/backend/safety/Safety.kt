package io.fitplatform.backend.safety

import io.fitplatform.backend.common.ApiException
import io.fitplatform.backend.common.toOffsetDateTime
import io.fitplatform.backend.common.userId
import io.fitplatform.backend.common.uuid
import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.error.ErrorCodes
import io.fitplatform.contracts.api.error.FieldError
import io.fitplatform.contracts.api.safety.BlockRequest
import io.fitplatform.contracts.api.safety.BlockedDto
import io.fitplatform.contracts.api.safety.ReportRequest
import java.time.Clock
import java.util.UUID
import kotlin.time.Duration.Companion.days
import kotlin.time.toKotlinInstant
import org.springframework.http.HttpStatus
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.stereotype.Repository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

@Repository
class Blocks(private val jdbc: JdbcClient) {
    /** Everyone [userId] doesn't see: whoever they blocked, and whoever blocked them. */
    fun hidden(userId: UUID): Set<UUID> = jdbc.sql("select blocked_id as id from user_block where user_id = :u union select user_id from user_block where blocked_id = :u")
        .param("u", userId).query { rs, _ -> rs.uuid("id") }.list().toSet()
}

/** Blocking and reporting people. */
@Service
class SafetyService(private val jdbc: JdbcClient, private val clock: Clock) {
    private fun now() = clock.instant().toKotlinInstant()

    fun blocked(userId: UUID): List<BlockedDto> = jdbc.sql(
        "select b.blocked_id, p.display_name from user_block b join user_profile p on p.user_id = b.blocked_id where b.user_id = :u order by b.at desc",
    ).param("u", userId).query { rs, _ -> BlockedDto(rs.uuid("blocked_id").toString(), rs.getString("display_name")) }.list()

    /** Also ends what they had together. */
    @Transactional
    fun block(userId: UUID, person: String): List<BlockedDto> {
        val other = person(userId, person)
        jdbc.sql("insert into user_block (user_id, blocked_id, at) values (:u, :o, :now) on conflict do nothing")
            .param("u", userId).param("o", other).param("now", now().toOffsetDateTime()).update()
        for (table in listOf("follow" to "followed_id", "friendship" to "friend_id", "rival" to "rival_id", "bet" to "friend_id", "birthday_wish" to "from_id")) {
            val (name, column) = table
            jdbc.sql("delete from $name where (user_id = :u and $column = :o) or (user_id = :o and $column = :u)").param("u", userId).param("o", other).update()
        }
        for (table in listOf("cheer", "run_comment")) {
            jdbc.sql("delete from $table c using activity a where a.id = c.activity_id and ((c.user_id = :o and a.user_id = :u) or (c.user_id = :u and a.user_id = :o))")
                .param("u", userId).param("o", other).update()
        }
        return blocked(userId)
    }

    fun unblock(userId: UUID, other: UUID): List<BlockedDto> {
        jdbc.sql("delete from user_block where user_id = :u and blocked_id = :o").param("u", userId).param("o", other).update()
        return blocked(userId)
    }

    fun report(userId: UUID, request: ReportRequest) {
        val other = person(userId, request.person)
        val today = jdbc.sql("select count(*) from report where reporter_id = :u and at > :from").param("u", userId).param("from", (now() - 1.days).toOffsetDateTime()).query(Int::class.java).single()
        if (today >= A_DAY) throw ApiException(HttpStatus.TOO_MANY_REQUESTS, ErrorCodes.RATE_LIMITED, "Enough reports for today")
        val comment = request.comment?.let { id(it, "Comment") }
        val words = comment?.let {
            jdbc.sql("select text from run_comment where id = :c and user_id = :o").param("c", it).param("o", other).query(String::class.java).optional()
                .orElseThrow { ApiException(HttpStatus.NOT_FOUND, ErrorCodes.NOT_FOUND, "Comment not found") }
        }
        jdbc.sql(
            """
            insert into report (id, reporter_id, reported_id, comment_id, name, words, reason, at)
            select :id, :u, p.user_id, :c, p.display_name, :words, :reason, :now from user_profile p where p.user_id = :o
            """,
        ).param("id", UUID.randomUUID()).param("u", userId).param("o", other).param("c", comment, java.sql.Types.OTHER).param("words", words, java.sql.Types.VARCHAR)
            .param("reason", request.reason.name).param("now", now().toOffsetDateTime()).update()
    }

    private fun person(userId: UUID, text: String): UUID {
        val id = id(text, "Person")
        val there = id != userId && jdbc.sql("select exists (select 1 from user_account where id = :o)").param("o", id).query(Boolean::class.java).single()
        return if (there) id else throw ApiException(HttpStatus.NOT_FOUND, ErrorCodes.NOT_FOUND, "Person not found")
    }

    private fun id(text: String, what: String): UUID =
        runCatching { UUID.fromString(text) }.getOrElse { throw ApiException(HttpStatus.NOT_FOUND, ErrorCodes.NOT_FOUND, "$what not found") }

    companion object {
        const val A_DAY = 20
    }
}

/** Words no one should have to read in a name or a comment. Whole words only, so that no innocent one is caught. */
object Decent {
    private val words: Set<String> by lazy {
        Decent::class.java.getResourceAsStream("/rude-words.txt")!!.bufferedReader().useLines { lines -> lines.map(String::trim).filter { it.isNotEmpty() && !it.startsWith("#") }.toSet() }
    }
    private val alike = mapOf('0' to 'o', '1' to 'i', '3' to 'e', '4' to 'a', '5' to 's', '7' to 't', '@' to 'a', '$' to 's')

    fun allows(text: String): Boolean = text.lowercase().map { alike[it] ?: it }.joinToString("").split(Regex("[^\\p{L}]+")).none { w -> w in words || w.removeSuffix("s") in words }

    fun check(text: String, field: String) {
        if (!allows(text)) throw ApiException.validation(listOf(FieldError(field, "RUDE", "Keep it friendly")))
    }
}

@RestController
class SafetyController(private val safety: SafetyService) {
    @PostMapping(ApiPaths.SAFETY_REPORTS)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun report(@AuthenticationPrincipal jwt: Jwt, @RequestBody request: ReportRequest) = safety.report(jwt.userId(), request)

    @GetMapping(ApiPaths.SAFETY_BLOCKS)
    fun blocked(@AuthenticationPrincipal jwt: Jwt): List<BlockedDto> = safety.blocked(jwt.userId())

    @PostMapping(ApiPaths.SAFETY_BLOCKS)
    fun block(@AuthenticationPrincipal jwt: Jwt, @RequestBody request: BlockRequest): List<BlockedDto> = safety.block(jwt.userId(), request.person)

    @DeleteMapping(ApiPaths.SAFETY_BLOCK)
    fun unblock(@AuthenticationPrincipal jwt: Jwt, @PathVariable id: UUID): List<BlockedDto> = safety.unblock(jwt.userId(), id)
}
