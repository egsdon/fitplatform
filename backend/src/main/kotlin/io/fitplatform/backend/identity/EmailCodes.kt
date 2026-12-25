package io.fitplatform.backend.identity

import io.fitplatform.backend.common.toOffsetDateTime
import io.fitplatform.backend.mail.Mailer
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.scheduling.annotation.EnableScheduling
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.stereotype.Component
import java.security.SecureRandom
import java.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlin.time.toKotlinInstant

enum class CodePurpose { SIGN_UP, PASSWORD }

/** What came of asking for a code. [WAIT]: the last one is under a minute old, and is the one to use. */
enum class CodeSent { SENT, WAIT, TOO_MANY, FAILED }

/**
 * Six digits by email, which show that an address is someone's own. A code works once, for [LASTS] and [TRIES] tries;
 * with [A_DAY] codes a day to an address, guessing one has no real chance. Kept only as a hash.
 *
 * Call [send] and [check] outside a transaction: what they count must stay counted when the request then fails.
 */
@Component
@EnableScheduling
class EmailCodes(private val jdbc: JdbcClient, private val mailer: Mailer, private val encoder: PasswordEncoder, private val clock: Clock) {
    private val random = SecureRandom()

    /** Compared against when there is no code, so both take the same time. */
    private val dummyHash by lazy { encoder.encode("no-code")!! }

    private fun now(): Instant = clock.instant().toKotlinInstant()

    /** With [taken], a sign-up with an address that has an account: the mail says so in place of the code, and everything else is the same. */
    fun send(email: String, purpose: CodePurpose, most: Int = A_DAY, taken: Boolean = false): CodeSent {
        val now = now()
        val code = random.nextInt(1_000_000).toString().padStart(6, '0')
        val saved = jdbc.sql(
            """
            insert into email_code as c (email, purpose, code_hash, expires_at, sent_at, day_start)
            values (:email, :purpose, :hash, :expires, :now, :now)
            on conflict (email, purpose) do update set
                code_hash = excluded.code_hash, expires_at = excluded.expires_at, tries = 0, sent_at = excluded.sent_at,
                day_start = case when c.day_start <= :dayAgo then excluded.day_start else c.day_start end,
                day_sent = case when c.day_start <= :dayAgo then 1 else c.day_sent + 1 end
            where c.sent_at <= :minuteAgo and (c.day_sent < :most or c.day_start <= :dayAgo)
            """,
        ).param("email", email).param("purpose", purpose.name).param("hash", encoder.encode(code)!!)
            .param("expires", (now + LASTS).toOffsetDateTime()).param("now", now.toOffsetDateTime())
            .param("dayAgo", (now - 1.days).toOffsetDateTime()).param("minuteAgo", (now - AGAIN_AFTER).toOffsetDateTime())
            .param("most", most).update() == 1
        if (!saved) {
            val recent = jdbc.sql("select sent_at > :minuteAgo from email_code where email = :email and purpose = :purpose")
                .param("minuteAgo", (now - AGAIN_AFTER).toOffsetDateTime()).param("email", email).param("purpose", purpose.name)
                .query(Boolean::class.java).optional().orElse(false)
            return if (recent) CodeSent.WAIT else CodeSent.TOO_MANY
        }
        val sent = if (taken) {
            mailer.send(email, "You already have a Streethold account", "Someone, maybe you, tried to sign up with this address. It already has an account: sign in, or set a new password in the app.\n\nIf that wasn't you, ignore this email.")
        } else {
            mailer.send(email, "$code is your Streethold code", text(code, purpose))
        }
        if (sent) return CodeSent.SENT
        // No waiting for the next try: nothing went out.
        jdbc.sql("update email_code set sent_at = :before, expires_at = :now where email = :email and purpose = :purpose")
            .param("before", (now - AGAIN_AFTER).toOffsetDateTime()).param("now", now.toOffsetDateTime())
            .param("email", email).param("purpose", purpose.name).update()
        return CodeSent.FAILED
    }

    private fun text(code: String, purpose: CodePurpose): String {
        val why = if (purpose == CodePurpose.SIGN_UP) "to confirm your email" else "to set a new password"
        return "$code\n\nThis is your Streethold code $why. It works for ${LASTS.inWholeMinutes} minutes.\n\nIf you didn't ask for it, ignore this email."
    }

    /** Whether [code] is the one last sent. Counts as a try. It still works until [use]. */
    fun check(email: String, purpose: CodePurpose, code: String): Boolean {
        val hash = jdbc.sql(
            """
            update email_code set tries = tries + 1
            where email = :email and purpose = :purpose and tries < :most and expires_at > :now
            returning code_hash
            """,
        ).param("email", email).param("purpose", purpose.name).param("most", TRIES).param("now", now().toOffsetDateTime())
            .query(String::class.java).optional().orElse(null)
        return encoder.matches(code.filter(Char::isDigit), hash ?: dummyHash) && hash != null
    }

    /** Ends the code; false when it was used already. In the transaction of what it was for. */
    fun use(email: String, purpose: CodePurpose): Boolean {
        val now = now().toOffsetDateTime()
        return jdbc.sql("update email_code set expires_at = :now where email = :email and purpose = :purpose and expires_at > :now")
            .param("now", now).param("email", email).param("purpose", purpose.name).update() == 1
    }

    /** Addresses aren't kept longer than it takes to count a day's codes. */
    @Scheduled(cron = "0 23 * * * *")
    fun forgetOld() {
        jdbc.sql("delete from email_code where sent_at < :dayAgo").param("dayAgo", (now() - 1.days).toOffsetDateTime()).update()
    }

    companion object {
        val LASTS = 15.minutes
        val AGAIN_AFTER = 1.minutes
        const val TRIES = 5
        const val A_DAY = 8
    }
}
