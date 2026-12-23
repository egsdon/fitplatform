package io.fitplatform.backend.identity

import io.fitplatform.backend.common.ApiException
import io.fitplatform.backend.common.uuid
import io.fitplatform.backend.config.SecurityProperties
import io.fitplatform.contracts.api.error.ErrorCodes
import io.fitplatform.contracts.validation.Validation
import jakarta.annotation.PostConstruct
import java.time.Clock
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import org.springframework.http.HttpStatus
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.security.oauth2.core.OAuth2Error
import org.springframework.security.oauth2.core.OAuth2TokenValidator
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.stereotype.Component

/**
 * Who an admin shut out. Their access token would go on for a few minutes; this ends it at once, without asking the
 * database on each request. In memory: one server.
 */
@Component
class ShutOut(private val jdbc: JdbcClient) : OAuth2TokenValidator<Jwt> {
    private val ids: MutableSet<String> = ConcurrentHashMap.newKeySet()

    @PostConstruct
    fun load() {
        ids += jdbc.sql("select id from user_account where status = 'DISABLED'").query { rs, _ -> rs.uuid("id").toString() }.list()
    }

    fun set(userId: UUID, out: Boolean) {
        if (out) ids += userId.toString() else ids -= userId.toString()
    }

    override fun validate(token: Jwt): OAuth2TokenValidatorResult =
        if (token.subject in ids) OAuth2TokenValidatorResult.failure(OAuth2Error("invalid_token", "This account is closed", null)) else OAuth2TokenValidatorResult.success()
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
