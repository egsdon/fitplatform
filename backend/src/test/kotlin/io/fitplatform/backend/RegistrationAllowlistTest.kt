package io.fitplatform.backend

import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.auth.LoginRequest
import io.fitplatform.contracts.api.auth.RegisterRequest
import io.fitplatform.contracts.api.error.ErrorCodes
import org.junit.jupiter.api.Test
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import kotlin.test.assertEquals

/** A server on the internet that only its owner uses: `ALLOWED_EMAILS` lists who may sign up. */
class RegistrationAllowlistTest : IntegrationTest() {

    @Test
    fun `only the listed emails can sign up, in any case or spacing`() {
        val owner = register(email = " ${OWNER.uppercase()} ")
        assertEquals(200, perform(post(ApiPaths.AUTH_LOGIN, LoginRequest(OWNER, "correct horse battery"))).response.status)

        val stranger = perform(post(ApiPaths.AUTH_REGISTER, RegisterRequest("stranger@example.com", "correct horse battery", "Stranger", "UTC")))
        val problem = stranger.problem(403)
        assertEquals(ErrorCodes.REGISTRATION_CLOSED, problem.code)
        assertEquals("inviteCode", problem.fieldErrors.single().field, "the sign-up form shows it under the code")

        // Signing in, and everything after it, doesn't change for whoever already has an account.
        assertEquals(200, perform(get(ApiPaths.ME_PROFILE, owner.accessToken)).response.status)
    }

    companion object {
        private const val OWNER = "listed@example.com"

        @JvmStatic
        @DynamicPropertySource
        fun allowlist(registry: DynamicPropertyRegistry) {
            registry.add("fitplatform.security.allowed-emails") { " Listed@Example.com , second@example.com" }
        }
    }
}
