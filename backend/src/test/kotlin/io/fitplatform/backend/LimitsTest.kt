package io.fitplatform.backend

import io.fitplatform.backend.common.BodyLimitFilter
import io.fitplatform.backend.identity.AccountLimitFilter
import io.fitplatform.backend.identity.Guesses
import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.account.ChangePasswordRequest
import io.fitplatform.contracts.api.account.DeleteAccountRequest
import io.fitplatform.contracts.api.auth.LoginRequest
import io.fitplatform.contracts.api.error.ErrorCodes
import org.junit.jupiter.api.Test
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.mock.web.MockHttpServletResponse
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

/** What keeps one person from guessing on, or from keeping the server from everyone else. */
class LimitsTest : IntegrationTest() {
    private val wrong = "not my password at all"

    @Test
    fun `a huge request is refused before anyone reads it, signed in or not`() {
        val huge = LoginRequest("a@example.com", "x".repeat(BodyLimitFilter.MOST.toInt()))
        assertEquals(ErrorCodes.FILE_TOO_LARGE, perform(post(ApiPaths.AUTH_LOGIN, huge)).problem(413).code)
    }

    @Test
    fun `a request that doesn't say how long it is gets cut off too`() {
        fun send(bytes: Int): Int {
            val request = object : MockHttpServletRequest("POST", ApiPaths.AUTH_LOGIN) {
                override fun getContentLengthLong() = -1L
            }
            request.setContent(ByteArray(bytes))
            val response = MockHttpServletResponse()
            BodyLimitFilter().doFilter(request, response) { r, _ -> r.inputStream.readAllBytes() }
            return response.status
        }
        assertEquals(200, send(BodyLimitFilter.MOST.toInt()))
        assertEquals(413, send(BodyLimitFilter.MOST.toInt() + 1))
    }

    @Test
    fun `only where files go may a request be as large as a file`() {
        fun send(to: String): Int {
            val request = MockHttpServletRequest("POST", to).apply { contentType = "multipart/form-data; boundary=x"; setContent(ByteArray(BodyLimitFilter.MOST.toInt() + 1)) }
            val response = MockHttpServletResponse()
            BodyLimitFilter().doFilter(request, response) { _, _ -> }
            return response.status
        }
        for (path in listOf(ApiPaths.ACTIVITIES_IMPORT, ApiPaths.ME_PHOTO, ApiPaths.activityPhotos("1"))) assertEquals(200, send(path), path)
        for (path in listOf(ApiPaths.AUTH_LOGIN, ApiPaths.AUTH_REGISTER, ApiPaths.ACTIVITIES, "/watch/photos")) assertEquals(413, send(path), path)
    }

    @Test
    fun `whoever holds someone's phone can't guess the password on it`() {
        val me = register(password = PASSWORD)
        // Two rounds' worth, as a new ten minutes may begin in between.
        val tries = (1..2 * Guesses.MOST + 2).map { i ->
            if (i % 2 == 0) perform(post(ApiPaths.ME_PASSWORD, ChangePasswordRequest(wrong, "a new battery staple", null), me.accessToken)).response.status
            else perform(post(ApiPaths.ME_DELETE, DeleteAccountRequest(wrong), me.accessToken)).response.status
        }
        assertEquals(setOf(403, 429), tries.toSet())
        val other = register(password = PASSWORD)
        assertEquals(204, perform(post(ApiPaths.ME_DELETE, DeleteAccountRequest(PASSWORD), other.accessToken)).response.status)
    }

    @Test
    fun `a stranger's wrong passwords don't keep the owner's own phone out`() {
        val email = uniqueEmail()
        val phone = assertNotNull(register(email, PASSWORD).deviceKey)
        fun login(password: String, key: String?) = perform(post(ApiPaths.AUTH_LOGIN, LoginRequest(email, password, key))).response.status
        fun guess(key: String?) = assertEquals(429, (1..2 * Guesses.MOST + 2).map { login(wrong, key) }.max())

        guess(null)
        assertEquals(429, login(PASSWORD, null), "a new phone waits")
        assertEquals(429, login(PASSWORD, register().deviceKey), "another account's phone is a stranger")
        assertEquals(429, login(PASSWORD, "made.up"))
        assertEquals(200, login(PASSWORD, phone))

        guess(phone)
        assertEquals(429, login(PASSWORD, phone), "nor can the phone guess on")
    }

    @Test
    fun `one account gets only so many exports, the others go on`() {
        val me = register()
        fun export(token: String) = perform(get(ApiPaths.ME_EXPORT, token).header("X-Forwarded-For", "203.0.113.9")).response.status
        assertEquals(setOf(200, 429), (1..2 * AccountLimitFilter.EXPORTS + 2).map { export(me.accessToken) }.toSet())
        assertEquals(200, export(register().accessToken))
    }

    private companion object {
        const val PASSWORD = "correct horse battery"
    }
}
