package io.fitplatform.backend

import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.auth.LoginRequest
import io.fitplatform.contracts.api.auth.LogoutRequest
import io.fitplatform.contracts.api.auth.RefreshRequest
import io.fitplatform.contracts.api.auth.RegisterRequest
import io.fitplatform.contracts.api.auth.TokenResponse
import io.fitplatform.contracts.api.error.ErrorCodes
import io.fitplatform.contracts.api.profile.ProfileDto
import org.junit.jupiter.api.Test
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class AuthFlowTest : IntegrationTest() {

    @Test
    fun `register, use access token, log in again`() {
        val email = uniqueEmail()
        val tokens = register(email = email, displayName = "  Ada  ")
        assertTrue(tokens.accessTokenExpiresInSeconds in 60..3600)

        val profile = perform(get(ApiPaths.ME_PROFILE, tokens.accessToken)).decode<ProfileDto>()
        assertEquals("Ada", profile.displayName)
        assertEquals(email, profile.email)
        assertEquals("Europe/Belgrade", profile.timezone)
        assertEquals(tokens.userId, profile.userId)

        val login = perform(post(ApiPaths.AUTH_LOGIN, LoginRequest(email.uppercase(), "correct horse battery")))
        assertEquals(200, login.response.status, login.response.contentAsString)
        assertEquals(tokens.userId, login.decode<TokenResponse>().userId)
    }

    @Test
    fun `refresh rotates tokens and a reused refresh token revokes the whole family`() {
        val first = register()

        val second = perform(post(ApiPaths.AUTH_REFRESH, RefreshRequest(first.refreshToken))).decode<TokenResponse>()
        assertNotEquals(first.refreshToken, second.refreshToken)
        assertEquals(200, perform(get(ApiPaths.ME_PROFILE, second.accessToken)).response.status)

        // Replaying the already-used token is treated as theft…
        val replay = perform(post(ApiPaths.AUTH_REFRESH, RefreshRequest(first.refreshToken)))
        assertEquals(ErrorCodes.INVALID_REFRESH_TOKEN, replay.problem(401).code)
        // …so the legitimate newer token is revoked too and the user must sign in again.
        val afterReplay = perform(post(ApiPaths.AUTH_REFRESH, RefreshRequest(second.refreshToken)))
        assertEquals(ErrorCodes.INVALID_REFRESH_TOKEN, afterReplay.problem(401).code)
    }

    @Test
    fun `logout revokes the session`() {
        val tokens = register()
        val logout = perform(post(ApiPaths.AUTH_LOGOUT, LogoutRequest(tokens.refreshToken)))
        assertEquals(204, logout.response.status)
        val refresh = perform(post(ApiPaths.AUTH_REFRESH, RefreshRequest(tokens.refreshToken)))
        assertEquals(ErrorCodes.INVALID_REFRESH_TOKEN, refresh.problem(401).code)
    }

    @Test
    fun `email is unique regardless of case and whitespace`() {
        val email = uniqueEmail()
        register(email = email)
        val dup = perform(post(ApiPaths.AUTH_REGISTER, RegisterRequest(" ${email.uppercase()} ", "another password", "Dup", "UTC")))
        val problem = dup.problem(409)
        assertEquals(ErrorCodes.EMAIL_TAKEN, problem.code)
        assertEquals("email", problem.fieldErrors.single().field)
    }

    @Test
    fun `invalid registration lists every bad field`() {
        val res = perform(post(ApiPaths.AUTH_REGISTER, RegisterRequest("nope", "short", "", "Atlantis/Lost")))
        val problem = res.problem(400)
        assertEquals(ErrorCodes.VALIDATION_FAILED, problem.code)
        assertEquals(setOf("email", "password", "displayName", "timezone"), problem.fieldErrors.map { it.field }.toSet())
    }

    @Test
    fun `wrong password and unknown email look identical`() {
        val email = uniqueEmail()
        register(email = email)
        val wrongPassword = perform(post(ApiPaths.AUTH_LOGIN, LoginRequest(email, "not the password"))).problem(401)
        val unknownEmail = perform(post(ApiPaths.AUTH_LOGIN, LoginRequest(uniqueEmail(), "not the password"))).problem(401)
        assertEquals(ErrorCodes.INVALID_CREDENTIALS, wrongPassword.code)
        assertEquals(wrongPassword.copy(instance = null), unknownEmail.copy(instance = null))
    }

    @Test
    fun `protected endpoints reject missing and forged tokens with problem json`() {
        assertEquals(ErrorCodes.UNAUTHENTICATED, perform(get(ApiPaths.ME_PROFILE)).problem(401).code)
        val forged = perform(get(ApiPaths.ME_PROFILE, "eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiJ4In0.c2lnbmF0dXJl"))
        assertEquals(401, forged.response.status)
    }

    @Test
    fun `malformed json is a 400 problem`() {
        val res = perform(
            MockMvcRequestBuilders.post(ApiPaths.AUTH_LOGIN).contentType(MediaType.APPLICATION_JSON).content("{\"email\":"),
        )
        assertEquals(ErrorCodes.MALFORMED_REQUEST, res.problem(400).code)
    }
}
