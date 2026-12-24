package io.fitplatform.backend

import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.ContractsJson
import io.fitplatform.contracts.api.account.AccountDto
import io.fitplatform.contracts.api.account.AccountExportDto
import io.fitplatform.contracts.api.account.UpdateAccountRequest
import io.fitplatform.contracts.api.auth.LoginRequest
import io.fitplatform.contracts.api.auth.RegisterRequest
import io.fitplatform.contracts.api.auth.TokenResponse
import io.fitplatform.contracts.api.error.ErrorCodes
import io.fitplatform.contracts.api.friends.Audience
import io.fitplatform.contracts.api.friends.PeopleDto
import io.fitplatform.contracts.api.friends.PrivacyDto
import org.junit.jupiter.api.Test
import java.util.UUID
import java.util.zip.ZipInputStream
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** A name to sign in with in place of the email, and to be found by. */
class UsernameTest : IntegrationTest() {
    private val password = "correct horse battery"

    private fun name() = "r" + UUID.randomUUID().toString().filter(Char::isLetterOrDigit).take(12)

    private fun signUp(username: String?, email: String = uniqueEmail(), displayName: String = "Test Runner") =
        perform(post(ApiPaths.AUTH_REGISTER, RegisterRequest(email, password, displayName, "Europe/Belgrade", username = username)))

    private fun login(who: String, with: String = password) = perform(post(ApiPaths.AUTH_LOGIN, LoginRequest(who, with)))
    private fun account(token: String) = perform(get(ApiPaths.ME_ACCOUNT, token)).decode<AccountDto>()

    @Test
    fun `signing in works with the username or the email, however they are written`() {
        val email = uniqueEmail()
        val username = name()
        val made = signUp(" ${username.uppercase()} ", email)
        assertEquals(201, made.response.status, made.response.contentAsString)
        val id = made.decode<TokenResponse>().userId
        assertEquals(listOf(id, id, id), listOf(username, " ${username.uppercase()}", email).map { login(it).decode<TokenResponse>().userId })
        assertEquals(username, account(made.decode<TokenResponse>().accessToken).username)
    }

    @Test
    fun `an app that knows no usernames still signs up, and one can be chosen later`() {
        val tokens = signUp(null).decode<TokenResponse>()
        assertNull(account(tokens.accessToken).username)
        val username = name()
        fun change(req: UpdateAccountRequest) = perform(put(ApiPaths.ME_ACCOUNT, req, tokens.accessToken))
        assertEquals(username, change(UpdateAccountRequest("+383 44 123 456", " ${username.uppercase()} ")).decode<AccountDto>().username)
        assertEquals(tokens.userId, login(username).decode<TokenResponse>().userId)
        assertEquals(username, change(UpdateAccountRequest("+383 44 123 456")).decode<AccountDto>().username, "an older app says nothing of it")
        assertEquals(200, change(UpdateAccountRequest(null, username)).response.status, "one's own isn't taken")

        val next = name()
        change(UpdateAccountRequest(null, next))
        login(username).problem(401)
        assertEquals(tokens.userId, login(next).decode<TokenResponse>().userId)
    }

    @Test
    fun `a username belongs to one account`() {
        val username = name()
        signUp(username)
        val taken = signUp(username.uppercase()).problem(409)
        assertEquals(ErrorCodes.USERNAME_TAKEN to "username", taken.code to taken.fieldErrors.single().field)

        val other = register()
        val change = perform(put(ApiPaths.ME_ACCOUNT, UpdateAccountRequest("+383 44 123 456", username), other.accessToken)).problem(409)
        assertEquals(ErrorCodes.USERNAME_TAKEN, change.code)
        assertNull(account(other.accessToken).let { it.username ?: it.phone }, "nothing of it is saved")
    }

    @Test
    fun `a username is 3 to 20 letters, numbers and underscores, and a friendly one`() {
        val token = register().accessToken
        listOf("ab", "a".repeat(21), "two words", "ana@example.com", "zoë", "a.b", "", "wh0re").forEach { bad ->
            assertEquals("username", signUp(bad).problem(400).fieldErrors.single().field, "sign up as '$bad'")
            assertEquals("username", perform(put(ApiPaths.ME_ACCOUNT, UpdateAccountRequest(null, bad), token)).problem(400).fieldErrors.single().field, "change to '$bad'")
        }
        assertEquals(201, signUp("ana_" + name().take(8)).response.status)
    }

    @Test
    fun `a wrong password and an unknown username look the same, and tries at the username don't lock the email out`() {
        val email = uniqueEmail()
        val username = name()
        signUp(username, email)
        val wrong = login(username, "not the password").problem(401)
        assertEquals(wrong.copy(instance = null), login(name(), "not the password").problem(401).copy(instance = null))
        repeat(19) { login(username, "not the password").problem(401) }
        login(username).problem(429)
        assertEquals(200, login(email).response.status)
    }

    @Test
    fun `someone is found by the start of their username, unless they aren't to be found`() {
        val me = register(displayName = "Asker")
        val username = name()
        val her = signUp(username, displayName = "Zoe").decode<TokenResponse>()
        fun find(q: String) = perform(get(ApiPaths.PEOPLE, me.accessToken).param("q", q)).decode<PeopleDto>().people.map { it.id to it.username }
        assertEquals(listOf(her.userId to username), find(username.take(9)))
        assertEquals(listOf(her.userId to username), find("@${username.uppercase()}"))
        assertEquals(emptyList(), find(username.drop(3)), "only from its start")
        perform(put(ApiPaths.PEOPLE_PRIVACY, PrivacyDto(Audience.FOLLOWERS, findable = false), her.accessToken))
        assertEquals(emptyList(), find(username))
    }

    @Test
    fun `the export has the username`() {
        val username = name()
        val token = signUp(username).decode<TokenResponse>().accessToken
        val zip = ZipInputStream(perform(get(ApiPaths.ME_EXPORT, token)).response.contentAsByteArray.inputStream())
        val file = generateSequence { zip.nextEntry }.first { it.name == AccountExportDto.ACCOUNT_FILE }.let { String(zip.readBytes()) }
        assertEquals(username, ContractsJson.decodeFromString(AccountExportDto.serializer(), file).account.username)
    }
}
