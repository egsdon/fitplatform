package io.fitplatform.backend

import io.fitplatform.backend.identity.EmailCodes
import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.auth.ForgotPasswordRequest
import io.fitplatform.contracts.api.auth.LoginRequest
import io.fitplatform.contracts.api.auth.RefreshRequest
import io.fitplatform.contracts.api.auth.RegisterRequest
import io.fitplatform.contracts.api.auth.ResetPasswordRequest
import io.fitplatform.contracts.api.auth.TokenResponse
import io.fitplatform.contracts.api.error.ErrorCodes
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/** A server open to everyone, which confirms emails. */
class EmailCodesTest : IntegrationTest() {
    @Autowired
    private lateinit var jdbc: JdbcClient

    private fun signUp(email: String, code: String? = null, password: String = OLD) =
        perform(post(ApiPaths.AUTH_REGISTER, RegisterRequest(email, password, "Ana", "Europe/Rome", emailCode = code)))

    private fun login(email: String, password: String) = perform(post(ApiPaths.AUTH_LOGIN, LoginRequest(email, password))).response.status
    private fun forgot(email: String) = perform(post(ApiPaths.AUTH_FORGOT_PASSWORD, ForgotPasswordRequest(email))).response.status
    private fun reset(email: String, code: String, password: String = NEW) =
        perform(post(ApiPaths.AUTH_RESET_PASSWORD, ResetPasswordRequest(email, code, password)))

    private fun wrong(code: String) = if (code == "000000") "000001" else "000000"

    /** As if the last code went out longer ago. */
    private fun waitAMinute(email: String) = jdbc.sql("update email_code set sent_at = sent_at - interval '61 seconds' where email = :e").param("e", email).update()

    private fun member(email: String = uniqueEmail()): Pair<String, TokenResponse> {
        signUp(email).problem(403)
        return email to signUp(email, FakeSmtp.code(email)).decode<TokenResponse>()
    }

    @Test
    fun `anyone can sign up, once the emailed code shows the address is theirs`() {
        val email = uniqueEmail()
        assertEquals(ErrorCodes.EMAIL_CODE_NEEDED, signUp(email).problem(403).code)
        val code = FakeSmtp.code(email)
        assertEquals(401, login(email, OLD), "there is no account yet")
        assertEquals("emailCode", signUp(email, wrong(code)).problem(400).fieldErrors.single().field)

        assertEquals(201, signUp(email, "${code.take(3)} ${code.drop(3)}").response.status)
        assertEquals(200, login(email, OLD))
        assertFalse(code in jdbc.sql("select code_hash from email_code where email = :e").param("e", email).query(String::class.java).single(), "only a hash is kept")
    }

    @Test
    fun `asking again within a minute sends nothing, and later replaces the code`() {
        val email = uniqueEmail()
        signUp(email).problem(403)
        signUp(email).problem(403)
        val first = FakeSmtp.code(email)
        assertEquals(1, FakeSmtp.mails.count { it.to == email })
        waitAMinute(email)
        signUp(email).problem(403)
        val second = FakeSmtp.code(email, after = 1)
        if (first != second) signUp(email, first).problem(400)
        assertEquals(201, signUp(email, second).response.status)
    }

    @Test
    fun `five wrong tries end a code, it ends by itself, and an address gets eight a day`() {
        val email = uniqueEmail()
        signUp(email).problem(403)
        val code = FakeSmtp.code(email)
        repeat(5) { signUp(email, wrong(code)).problem(400) }
        signUp(email, code).problem(400)

        waitAMinute(email)
        signUp(email).problem(403)
        jdbc.sql("update email_code set expires_at = now() - interval '1 second' where email = :e").param("e", email).update()
        signUp(email, FakeSmtp.code(email, after = 1)).problem(400)

        repeat(6) { waitAMinute(email); signUp(email).problem(403) }
        waitAMinute(email)
        assertEquals(ErrorCodes.RATE_LIMITED, signUp(email).problem(429).code)
        jdbc.sql("update email_code set day_start = day_start - interval '1 day' where email = :e").param("e", email).update()
        signUp(email).problem(403)
    }

    @Test
    fun `a new password with a code signs out everywhere else, and the code works once`() {
        val (email, before) = member()
        assertEquals(204, forgot(" ${email.uppercase()} "))
        val code = FakeSmtp.code(email, after = 1)
        assertEquals("code", reset(email, wrong(code)).problem(400).fieldErrors.single().field)
        assertEquals("newPassword", reset(email, code, "short").problem(400).fieldErrors.single().field)

        val now = reset(email, code).decode<TokenResponse>()
        assertEquals(before.userId, now.userId)
        assertEquals(401, login(email, OLD))
        assertEquals(200, login(email, NEW))
        perform(post(ApiPaths.AUTH_REFRESH, RefreshRequest(before.refreshToken))).problem(401)
        assertEquals(200, perform(post(ApiPaths.AUTH_REFRESH, RefreshRequest(now.refreshToken))).response.status)
        assertEquals("code", reset(email, code, "yet another password").problem(400).fieldErrors.single().field)
    }

    @Test
    fun `nobody learns whether an email has an account, and a sign-up code isn't a password code`() {
        val stranger = uniqueEmail()
        assertEquals(204, forgot(stranger))
        reset(stranger, "123456").problem(400)
        signUp(stranger).problem(403)
        reset(stranger, FakeSmtp.code(stranger)).problem(400)
        assertEquals(1, FakeSmtp.mails.count { it.to == stranger }, "only the sign-up's")
    }

    @Test
    fun `signing up with an address that has an account answers as for any other, and its owner reads why`() {
        val (email, _) = member()
        waitAMinute(email)
        val stranger = uniqueEmail()
        val answers = listOf(email, stranger).map { signUp(it).response.run { status to contentAsString } }
        assertEquals(answers[1], answers[0])
        assertEquals(signUp(stranger, wrong(FakeSmtp.code(stranger))).response.contentAsString, signUp(email, "123456").response.contentAsString)

        val mail = FakeSmtp.last(email, after = 1)
        assertContains(mail, "already has an account")
        assertFalse(Regex("\\d{6}").containsMatchIn(mail.substringAfter("\n\n")), "a code would be of no use")
        assertEquals(200, login(email, OLD))
    }

    @Test
    fun `strangers can use up an address's codes, but not those of its owner's phone`() {
        val (email, tokens) = member()
        fun forgot(key: String?) = perform(post(ApiPaths.AUTH_FORGOT_PASSWORD, ForgotPasswordRequest(email, key))).response.status
        repeat(EmailCodes.A_DAY) { waitAMinute(email); forgot(null); FakeSmtp.last(email, after = it + 1) }
        waitAMinute(email)
        forgot(null)
        forgot(tokens.deviceKey)
        assertEquals(200, reset(email, FakeSmtp.code(email, after = EmailCodes.A_DAY + 1)).response.status)
    }

    @Test
    fun `when the mail server fails it says so, and trying again works at once`() {
        val email = uniqueEmail()
        FakeSmtp.down = true
        try {
            assertEquals(ErrorCodes.EMAIL_NOT_SENT, signUp(email).problem(503).code)
        } finally {
            FakeSmtp.down = false
        }
        signUp(email).problem(403)
        assertEquals(201, signUp(email, FakeSmtp.code(email)).response.status)
    }

    @Test
    fun `one address behind the proxy gets only so many tries`() {
        fun attempt(from: String) = perform(post(ApiPaths.AUTH_LOGIN, LoginRequest("no@example.com", "")).header("X-Forwarded-For", from)).response.status
        // Two rounds' worth, as a new ten minutes may begin in between.
        assertEquals(429, (1..82).map { attempt("203.0.113.7") }.max())
        assertEquals(400, attempt("203.0.113.8"))
    }

    companion object {
        private const val OLD = "correct horse battery"
        private const val NEW = "a whole new password"

        @JvmStatic
        @DynamicPropertySource
        fun mail(registry: DynamicPropertyRegistry) {
            registry.add("fitplatform.mail.host") { "127.0.0.1" }
            registry.add("fitplatform.mail.port") { FakeSmtp.port }
            registry.add("fitplatform.mail.from") { "app@example.com" }
            registry.add("fitplatform.mail.starttls") { "false" }
            registry.add("fitplatform.security.open-sign-up") { "true" }
            registry.add("fitplatform.security.allowed-emails") { "someone-else@example.com" }
        }
    }
}
