package io.fitplatform.data

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.russhwolf.settings.MapSettings
import app.cash.turbine.test
import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.ContractsJson
import io.fitplatform.contracts.api.auth.ForgotPasswordRequest
import io.fitplatform.contracts.api.auth.LoginRequest
import io.fitplatform.contracts.api.auth.TokenResponse
import io.fitplatform.contracts.api.error.ApiProblem
import io.fitplatform.contracts.api.error.ErrorCodes
import io.fitplatform.contracts.api.profile.ProfileDto
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.data.api.ApiConfig
import io.fitplatform.data.api.FitApi
import io.fitplatform.data.auth.SessionManager
import io.fitplatform.data.auth.StoredTokens
import io.fitplatform.data.db.FitDatabase
import io.fitplatform.data.repository.AuthRepositoryImpl
import io.fitplatform.data.repository.ProfileRepositoryImpl
import io.fitplatform.data.repository.SignOutCleanup
import io.fitplatform.domain.AppError
import io.fitplatform.domain.ErrorWords
import io.fitplatform.domain.LoginUseCase
import io.fitplatform.domain.userMessage
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.SessionState
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.headersOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.KSerializer

class RepositoryTest {

    private val userId = "0193d6f2-0000-7000-8000-000000000001"

    private fun profile(version: Long = 1, name: String = "Ada") = ProfileDto(
        userId = userId,
        email = "ada@example.com",
        displayName = name,
        timezone = "Europe/Rome",
        unitSystem = UnitSystem.METRIC,
        version = version,
        updatedAt = Instant.parse("2026-12-13T06:31:00Z"),
    )

    private fun tokens(n: Int) = TokenResponse(userId, "access$n", 900, "refresh$n", 5_184_000)

    /** Wires the real repositories against a scripted server and an in-memory SQLite. */
    private inner class Harness(
        storedTokens: StoredTokens? = null,
        val server: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData,
    ) {
        val requests = mutableListOf<String>()
        val store = MemoryTokenStore(storedTokens)
        val session = SessionManager(store, MapSettings())
        val engine = MockEngine { req ->
            requests += "${req.method.value} ${req.url.encodedPath} ${req.headers[HttpHeaders.Authorization] ?: "-"}"
            server(req)
        }
        val api = FitApi(engine, ApiConfig("http://test.local/"), session)
        val db = FitDatabase(JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY).also { FitDatabase.Schema.create(it) })
        val auth = AuthRepositoryImpl(api, session)
        val profiles = ProfileRepositoryImpl(api, db, session, Dispatchers.Unconfined)
        init {
            SignOutCleanup(session, db)
        }
    }

    private fun <T> MockRequestHandleScope.json(s: KSerializer<T>, body: T, status: HttpStatusCode = HttpStatusCode.OK) =
        respond(ContractsJson.encodeToString(s, body), status, headersOf(HttpHeaders.ContentType, "application/json"))

    private fun MockRequestHandleScope.problem(status: Int, code: String) = respond(
        ContractsJson.encodeToString(ApiProblem.serializer(), ApiProblem(title = code, status = status, code = code)),
        HttpStatusCode.fromValue(status),
        headersOf(HttpHeaders.ContentType, ApiPaths.PROBLEM_CONTENT_TYPE),
    )

    private fun HttpRequestData.bodyText() = (body as OutgoingContent.ByteArrayContent).bytes().decodeToString()

    @Test
    fun whatTheServerSaysIsPutInThePhonesLanguage() = runTest {
        val h = Harness { problem(400, "FRIEND_UNKNOWN") }
        ErrorWords.said = { "<$it>" }
        try {
            assertEquals("<FRIEND_UNKNOWN>", assertIs<Outcome.Failure>(h.auth.login("ada", "secret")).error.userMessage())
            val checked = LoginUseCase(h.auth)("", "secret")
            assertEquals("<Enter your username or email>", assertIs<AppError.Validation>(assertIs<Outcome.Failure>(checked).error).fieldErrors["email"])
        } finally {
            ErrorWords.said = { it }
        }
    }

    @Test
    fun loginStoresTokensAndAuthenticatesLaterCalls() = runTest {
        val h = Harness { req ->
            when (req.url.encodedPath) {
                ApiPaths.AUTH_LOGIN -> json(TokenResponse.serializer(), tokens(1))
                ApiPaths.ME_PROFILE -> json(ProfileDto.serializer(), profile())
                else -> error("unexpected ${req.url}")
            }
        }
        assertEquals(Outcome.Success(Unit), h.auth.login("ada@example.com", "secret pw"))
        assertEquals(SessionState.SignedIn(userId), h.session.state.value)
        assertEquals("refresh1", h.store.tokens?.refreshToken)

        assertIs<Outcome.Success<*>>(h.profiles.refresh())
        assertEquals(
            listOf("POST ${ApiPaths.AUTH_LOGIN} -", "GET ${ApiPaths.ME_PROFILE} Bearer access1"),
            h.requests,
        )
    }

    @Test
    fun thePhoneShowsItSignedInBeforeAlsoAfterSigningOut() = runTest {
        val sent = mutableListOf<String?>()
        val h = Harness { req ->
            when (req.url.encodedPath) {
                ApiPaths.AUTH_LOGIN -> {
                    sent += ContractsJson.decodeFromString(LoginRequest.serializer(), req.bodyText()).deviceKey
                    json(TokenResponse.serializer(), tokens(1).copy(deviceKey = "key"))
                }
                ApiPaths.AUTH_FORGOT_PASSWORD -> {
                    sent += ContractsJson.decodeFromString(ForgotPasswordRequest.serializer(), req.bodyText()).deviceKey
                    respond("", HttpStatusCode.NoContent)
                }
                else -> respond("", HttpStatusCode.NoContent)
            }
        }
        h.auth.login("ada@example.com", "secret pw")
        h.auth.logout()
        h.auth.login("ada@example.com", "secret pw")
        h.auth.forgotPassword("ada@example.com")
        assertEquals(listOf(null, "key", "key"), sent)
    }

    @Test
    fun aPhoneSignedInFromBeforeGetsItsKeyWhenTheSessionIsRenewed() = runTest {
        val h = Harness(StoredTokens(userId, "access1", "refresh1")) { req ->
            when {
                req.url.encodedPath == ApiPaths.AUTH_REFRESH -> json(TokenResponse.serializer(), tokens(2).copy(deviceKey = "key"))
                req.headers[HttpHeaders.Authorization] == "Bearer access2" -> json(ProfileDto.serializer(), profile())
                else -> problem(401, ErrorCodes.UNAUTHENTICATED)
            }
        }
        h.profiles.refresh()
        assertEquals("key", h.session.deviceKey)
    }

    @Test
    fun expiredAccessTokenIsRefreshedOnceAndTheCallRetried() = runTest {
        val h = Harness(StoredTokens(userId, "access1", "refresh1")) { req ->
            when (req.url.encodedPath) {
                ApiPaths.ME_PROFILE ->
                    if (req.headers[HttpHeaders.Authorization] == "Bearer access2") {
                        json(ProfileDto.serializer(), profile())
                    } else {
                        problem(401, ErrorCodes.UNAUTHENTICATED)
                    }
                ApiPaths.AUTH_REFRESH -> {
                    assertEquals("""{"refreshToken":"refresh1"}""", req.bodyText())
                    json(TokenResponse.serializer(), tokens(2))
                }
                else -> error("unexpected ${req.url}")
            }
        }
        assertIs<Outcome.Success<*>>(h.profiles.refresh())
        assertEquals(StoredTokens(userId, "access2", "refresh2"), h.store.tokens)
        assertEquals(
            listOf(
                "GET ${ApiPaths.ME_PROFILE} Bearer access1",
                "POST ${ApiPaths.AUTH_REFRESH} -",
                "GET ${ApiPaths.ME_PROFILE} Bearer access2",
            ),
            h.requests,
        )
    }

    @Test
    fun rejectedRefreshEndsTheSessionAndWipesCachedPersonalData() = runTest {
        var serverAcceptsTokens = true
        val h = Harness(StoredTokens(userId, "access1", "refresh1")) { req ->
            when (req.url.encodedPath) {
                ApiPaths.ME_PROFILE ->
                    if (serverAcceptsTokens) json(ProfileDto.serializer(), profile()) else problem(401, ErrorCodes.UNAUTHENTICATED)
                ApiPaths.AUTH_REFRESH -> problem(401, ErrorCodes.INVALID_REFRESH_TOKEN)
                else -> error("unexpected ${req.url}")
            }
        }
        h.profiles.refresh()
        assertEquals("Ada", h.db.cachedProfileQueries.selectByUser(userId).executeAsOneOrNull()?.let { "Ada" })

        serverAcceptsTokens = false
        val result = h.profiles.refresh()
        assertEquals(AppError.SessionExpired, assertIs<Outcome.Failure>(result).error)
        assertEquals(SessionState.SignedOut, h.session.state.value)
        assertNull(h.store.tokens)
        assertNull(h.db.cachedProfileQueries.selectByUser(userId).executeAsOneOrNull())
    }

    @Test
    fun offlineReadsStillShowTheCachedProfile() = runTest {
        var online = true
        val h = Harness(StoredTokens(userId, "access1", "refresh1")) { req ->
            if (!online) throw kotlinx.io.IOException("no network")
            json(ProfileDto.serializer(), profile(name = "Cached Ada"))
        }
        h.profiles.refresh()
        online = false
        assertEquals(AppError.Network, assertIs<Outcome.Failure>(h.profiles.refresh()).error)
        h.profiles.observe().test {
            assertEquals("Cached Ada", awaitItem()?.displayName)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun versionConflictReloadsWhatTheOtherDeviceSaved() = runTest {
        val h = Harness(StoredTokens(userId, "access1", "refresh1")) { req ->
            when (req.method) {
                HttpMethod.Put -> {
                    assertEquals("\"1\"", req.headers[ApiPaths.HEADER_IF_MATCH])
                    problem(412, ErrorCodes.VERSION_CONFLICT)
                }
                else -> json(ProfileDto.serializer(), profile(version = 5, name = "Saved on tablet"))
            }
        }
        val draft = profile().let {
            io.fitplatform.domain.ProfileDraft(it.displayName, it.timezone, it.unitSystem, null, it.sex, null, null, null, null, emptySet())
        }
        val result = h.profiles.update(draft, expectedVersion = 1)
        assertIs<AppError.Conflict>(assertIs<Outcome.Failure>(result).error)
        h.profiles.observe().test {
            val latest = awaitItem()
            assertEquals(5, latest?.version)
            assertEquals("Saved on tablet", latest?.displayName)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun logoutWorksOfflineAndForgetsTokens() = runTest {
        val h = Harness(StoredTokens(userId, "access1", "refresh1")) { throw kotlinx.io.IOException("no network") }
        h.auth.logout()
        assertEquals(SessionState.SignedOut, h.session.state.value)
        assertNull(h.store.tokens)
    }

    @Test
    fun serverValidationErrorsArriveAsFieldErrors() = runTest {
        val h = Harness { _ ->
            respond(
                ContractsJson.encodeToString(
                    ApiProblem.serializer(),
                    ApiProblem(
                        title = "Email already registered",
                        status = 409,
                        code = ErrorCodes.EMAIL_TAKEN,
                        fieldErrors = listOf(io.fitplatform.contracts.api.error.FieldError("email", "EMAIL_TAKEN", "An account with this email already exists")),
                    ),
                ),
                HttpStatusCode.Conflict,
                headersOf(HttpHeaders.ContentType, ApiPaths.PROBLEM_CONTENT_TYPE),
            )
        }
        val result = h.auth.register("ada@example.com", "long enough", "Ada", "UTC", "ada")
        val error = assertIs<AppError.Validation>(assertIs<Outcome.Failure>(result).error)
        assertEquals("An account with this email already exists", error.fieldErrors["email"])
        assertEquals(SessionState.SignedOut, h.session.state.value)
    }

    @Test
    fun aUsernameGoesAlongAndOneThatIsTakenIsSaidAtItsField() = runTest {
        var sent = ""
        val h = Harness { request ->
            sent = request.body.toByteArray().decodeToString()
            respond(
                ContractsJson.encodeToString(
                    ApiProblem.serializer(),
                    ApiProblem(
                        title = "Username taken", status = 409, code = ErrorCodes.USERNAME_TAKEN,
                        fieldErrors = listOf(io.fitplatform.contracts.api.error.FieldError("username", "USERNAME_TAKEN", "This username is taken")),
                    ),
                ),
                HttpStatusCode.Conflict,
                headersOf(HttpHeaders.ContentType, ApiPaths.PROBLEM_CONTENT_TYPE),
            )
        }
        val result = h.auth.register("ada@example.com", "long enough", "Ada", "UTC", "ada")
        assertEquals("ada", ContractsJson.decodeFromString(io.fitplatform.contracts.api.auth.RegisterRequest.serializer(), sent).username)
        assertEquals("This username is taken", assertIs<AppError.Validation>(assertIs<Outcome.Failure>(result).error).fieldErrors["username"])
    }
}
