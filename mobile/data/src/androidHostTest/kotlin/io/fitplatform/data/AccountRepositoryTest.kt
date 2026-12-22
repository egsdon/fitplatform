package io.fitplatform.data

import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.ContractsJson
import io.fitplatform.contracts.api.account.ChangePasswordRequest
import io.fitplatform.contracts.api.error.ApiProblem
import io.fitplatform.contracts.api.error.ErrorCodes
import io.fitplatform.data.api.ApiConfig
import io.fitplatform.data.api.FitApi
import io.fitplatform.data.auth.SessionManager
import io.fitplatform.data.auth.StoredTokens
import io.fitplatform.data.auth.TokenStore
import io.fitplatform.data.repository.AccountRepositoryImpl
import io.fitplatform.domain.AppError
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.SessionState
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import kotlinx.io.files.Path
import java.io.File
import java.nio.file.Files
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AccountRepositoryTest {
    private class MemoryTokenStore(var tokens: StoredTokens?) : TokenStore {
        override fun load() = tokens
        override fun save(tokens: StoredTokens) { this.tokens = tokens }
        override fun clear() { tokens = null }
    }

    private val folder = Files.createTempDirectory("export-test").toFile()

    private inner class Harness(val server: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData) {
        val requests = mutableListOf<HttpRequestData>()
        val store = MemoryTokenStore(StoredTokens("u1", "access", "refresh"))
        val session = SessionManager(store)
        val api = FitApi(MockEngine { req -> requests += req; server(req) }, ApiConfig("http://test.local/"), session)
        val repo = AccountRepositoryImpl(api, session, Dispatchers.Unconfined, Path(folder.path))
    }

    private fun MockRequestHandleScope.problem(status: Int, code: String) = respond(
        ContractsJson.encodeToString(ApiProblem.serializer(), ApiProblem(title = "That password isn't right", status = status, code = code)),
        HttpStatusCode.fromValue(status),
        headersOf(HttpHeaders.ContentType, ApiPaths.PROBLEM_CONTENT_TYPE),
    )

    @Test
    fun theExportIsWrittenToAFileAndAFailureLeavesNone() = runTest {
        val zip = Random(7).nextBytes(300_000)
        var ok = true
        val h = Harness { if (ok) respond(zip, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/zip")) else problem(500, "boom") }

        val file = (h.repo.export() as Outcome.Success).value
        assertTrue(file.name.startsWith("fitplatform-export-") && file.name.endsWith(".zip"))
        assertContentEquals(zip, File(file.path).readBytes())
        File(file.path).delete()

        ok = false
        assertIs<Outcome.Failure>(h.repo.export())
        assertTrue(folder.listFiles().isNullOrEmpty(), "no half-written file left behind")
    }

    @Test
    fun deletingSignsOutAndAWrongPasswordDoesNot() = runTest {
        var status = 403
        val h = Harness { if (status == 204) respond("", HttpStatusCode.NoContent) else problem(status, if (status == 403) ErrorCodes.INVALID_CREDENTIALS else ErrorCodes.NOT_FOUND) }

        assertEquals(Outcome.Failure(AppError.InvalidCredentials("That password isn't right")), h.repo.delete("wrong"))
        assertIs<SessionState.SignedIn>(h.session.state.value)
        assertNull(h.requests.last().headers[ApiPaths.HEADER_IDEMPOTENCY_KEY], "no fingerprint of a password request")

        status = 204
        assertEquals(Outcome.Success(Unit), h.repo.delete("right"))
        assertEquals(SessionState.SignedOut, h.session.state.value)
        assertNull(h.store.tokens)
    }

    @Test
    fun changingThePasswordNamesThisSignInSoItStays() = runTest {
        var status = 403
        val h = Harness { if (status == 204) respond("", HttpStatusCode.NoContent) else problem(status, ErrorCodes.INVALID_CREDENTIALS) }
        assertEquals(Outcome.Failure(AppError.InvalidCredentials("That password isn't right")), h.repo.changePassword("wrong", "new password"))

        status = 204
        assertEquals(Outcome.Success(Unit), h.repo.changePassword("old password", "new password"))
        val sent = ContractsJson.decodeFromString(ChangePasswordRequest.serializer(), (h.requests.last().body as TextContent).text)
        assertEquals(ChangePasswordRequest("old password", "new password", "refresh"), sent)
        assertNull(h.requests.last().headers[ApiPaths.HEADER_IDEMPOTENCY_KEY], "no fingerprint of a password request")
        assertIs<SessionState.SignedIn>(h.session.state.value)
    }

    @Test
    fun anAccountAlreadyGoneCountsAsDeleted() = runTest {
        val h = Harness { problem(404, ErrorCodes.NOT_FOUND) }
        assertEquals(Outcome.Success(Unit), h.repo.delete("right"))
        assertFalse(h.session.state.value is SessionState.SignedIn)
    }
}
