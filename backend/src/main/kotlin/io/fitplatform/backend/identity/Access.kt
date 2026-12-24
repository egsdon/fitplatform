package io.fitplatform.backend.identity

import io.fitplatform.backend.common.ApiException
import io.fitplatform.backend.common.uuid
import io.fitplatform.backend.config.SecurityProperties
import io.fitplatform.contracts.api.error.ErrorCodes
import io.fitplatform.contracts.validation.Validation
import jakarta.annotation.PostConstruct
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.toKotlinInstant
import org.springframework.http.HttpStatus
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.security.oauth2.core.OAuth2Error
import org.springframework.security.oauth2.core.OAuth2TokenValidator
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.stereotype.Component
import org.springframework.transaction.support.TransactionSynchronization
import org.springframework.transaction.support.TransactionSynchronizationManager

/**
 * Who an admin shut out, and which sessions ended. Their access tokens would go on for a few minutes; this ends them at
 * once, without asking the database on each request. In memory: one server.
 */
@Component
class ShutOut(private val jdbc: JdbcClient, private val sessions: RefreshTokenRepository, private val props: SecurityProperties, private val clock: Clock) : OAuth2TokenValidator<Jwt> {
    private val ids: MutableSet<String> = ConcurrentHashMap.newKeySet()

    /** Sessions that ended, and until when an access token of theirs may still be out there. */
    private val ended = ConcurrentHashMap<String, Instant>()

    @PostConstruct
    fun load() {
        ids += jdbc.sql("select id from user_account where status = 'DISABLED'").query { rs, _ -> rs.uuid("id").toString() }.list()
        end(sessions.endedSince((clock.instant() - outlives()).toKotlinInstant()))
    }

    fun set(userId: UUID, out: Boolean) {
        if (out) ids += userId.toString() else ids -= userId.toString()
    }

    /** Only once it is certain: an ending that was taken back must not keep anyone out. */
    fun end(families: Collection<UUID>) {
        if (families.isEmpty()) return
        if (!TransactionSynchronizationManager.isSynchronizationActive()) return note(families)
        TransactionSynchronizationManager.registerSynchronization(object : TransactionSynchronization {
            override fun afterCommit() = note(families)
        })
    }

    private fun note(families: Collection<UUID>) {
        val now = clock.instant()
        ended.values.removeIf { it < now }
        families.forEach { ended[it.toString()] = now + outlives() }
    }

    /** With the minute that clocks may differ by. */
    private fun outlives(): Duration = props.accessTokenTtl + Duration.ofMinutes(2)

    override fun validate(token: Jwt): OAuth2TokenValidatorResult = when {
        token.subject in ids -> failure("This account is closed")
        token.getClaimAsString(SESSION)?.let(ended::containsKey) == true -> failure("This session ended")
        else -> OAuth2TokenValidatorResult.success()
    }

    private fun failure(why: String) = OAuth2TokenValidatorResult.failure(OAuth2Error("invalid_token", why, null))

    companion object {
        /** Which sign-in an access token came from: the family of its refresh tokens. */
        const val SESSION = "sid"
    }
}

/** Who may use the admin panel. Asked on every request there, so taking the role away counts at once. */
@Component
class Admins(private val jdbc: JdbcClient, props: SecurityProperties) {
    private val listed = props.adminEmails.map(Validation::normalizeEmail).filter { it.isNotEmpty() }

    /** The owner's, from the server's own settings. */
    val owners: List<String> get() = listed

    fun lists(email: String): Boolean = email in listed

    fun has(userId: UUID): Boolean = jdbc.sql("select email, role from user_account where id = :u and status = 'ACTIVE'").param("u", userId)
        .query { rs, _ -> rs.getString("role") == "ADMIN" || lists(rs.getString("email")) }.optional().orElse(false)
}

/** Wrong passwords for one account, from wherever they come: after [MOST] in ten minutes it takes a break. */
@Component
class Guesses(clock: Clock) {
    private val wrong = Tally(clock, 600)

    /** Throws when [who], an email or an account's id, has had enough. */
    fun mayTry(who: String) {
        if (wrong.of(who) >= MOST) throw ApiException(HttpStatus.TOO_MANY_REQUESTS, ErrorCodes.RATE_LIMITED, "Too many tries", "Too many tries. Wait ten minutes.")
    }

    fun wrong(who: String) {
        wrong.add(who)
    }

    fun right(who: String) = wrong.forget(who)

    companion object {
        const val MOST = 20
    }
}
