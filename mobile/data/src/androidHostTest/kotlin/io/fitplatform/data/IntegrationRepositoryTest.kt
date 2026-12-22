package io.fitplatform.data

import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.ContractsJson
import io.fitplatform.contracts.api.error.ApiProblem
import io.fitplatform.contracts.api.error.ErrorCodes
import io.fitplatform.contracts.api.integration.ConnectIntegrationDto
import io.fitplatform.contracts.api.integration.IntegrationCapabilitiesDto
import io.fitplatform.contracts.api.integration.IntegrationDto
import io.fitplatform.contracts.api.integration.IntegrationProvider
import io.fitplatform.contracts.api.integration.IntegrationStatus
import io.fitplatform.data.api.ApiConfig
import io.fitplatform.data.api.FitApi
import io.fitplatform.data.auth.SessionManager
import io.fitplatform.data.auth.StoredTokens
import io.fitplatform.data.auth.TokenStore
import io.fitplatform.data.repository.IntegrationRepositoryImpl
import io.fitplatform.domain.AppError
import io.fitplatform.domain.Outcome
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class IntegrationRepositoryTest {
    private class MemoryTokenStore(var tokens: StoredTokens?) : TokenStore {
        override fun load() = tokens
        override fun save(tokens: StoredTokens) { this.tokens = tokens }
        override fun clear() { tokens = null }
    }

    private class Harness(val server: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData) {
        val requests = mutableListOf<HttpRequestData>()
        val session = SessionManager(MemoryTokenStore(StoredTokens("u1", "access", "refresh")))
        val api = FitApi(MockEngine { req -> requests += req; server(req) }, ApiConfig("http://test.local/"), session)
        val repo = IntegrationRepositoryImpl(api)
    }

    private val json = headersOf(HttpHeaders.ContentType, "application/json")

    private fun MockRequestHandleScope.problem(status: Int, code: String) = respond(
        ContractsJson.encodeToString(ApiProblem.serializer(), ApiProblem(title = "Garmin isn't set up on this server", status = status, code = code)),
        HttpStatusCode.fromValue(status),
        headersOf(HttpHeaders.ContentType, ApiPaths.PROBLEM_CONTENT_TYPE),
    )

    @Test
    fun garminIsReadFromTheList() = runTest {
        val garmin = IntegrationDto(
            provider = IntegrationProvider.GARMIN,
            configured = true,
            status = IntegrationStatus.CONNECTED,
            capabilities = IntegrationCapabilitiesDto(activityImport = false, workoutPublish = false),
        )
        val h = Harness { respond(ContractsJson.encodeToString(listOf(garmin)), HttpStatusCode.OK, json) }
        assertEquals(garmin, (h.repo.garmin() as Outcome.Success).value)
        assertEquals(ApiPaths.INTEGRATIONS, h.requests.single().url.encodedPath)
    }

    @Test
    fun connectingAnswersTheSignInAddress() = runTest {
        val h = Harness { respond(ContractsJson.encodeToString(ConnectIntegrationDto("https://sign-in.test/?state=s")), HttpStatusCode.OK, json) }
        assertEquals("https://sign-in.test/?state=s", (h.repo.startGarminConnect() as Outcome.Success).value)
        assertEquals(HttpMethod.Post, h.requests.single().method)
        assertEquals(ApiPaths.GARMIN_CONNECT, h.requests.single().url.encodedPath)
    }

    @Test
    fun aServerWithoutGarminSaysSo() = runTest {
        val h = Harness { problem(503, ErrorCodes.GARMIN_NOT_CONFIGURED) }
        val error = assertIs<AppError.Server>((h.repo.startGarminConnect() as Outcome.Failure).error)
        assertEquals("Garmin isn't set up on this server yet.", error.message)
    }

    @Test
    fun aKeyIsSentOnceAndARefusalSaysSo() = runTest {
        val h = Harness { problem(400, ErrorCodes.GARMIN_KEY_REFUSED) }
        val error = assertIs<AppError.Server>((h.repo.setGarminKey("k") as Outcome.Failure).error)
        assertEquals("Garmin didn't accept this key. Copy all of it and try again.", error.message)
        assertEquals(ApiPaths.GARMIN_KEY, h.requests.single().url.encodedPath)
        assertEquals(null, h.requests.single().headers["Idempotency-Key"])
    }

    @Test
    fun disconnectingDeletes() = runTest {
        val h = Harness { respond("", HttpStatusCode.NoContent) }
        assertIs<Outcome.Success<Unit>>(h.repo.disconnectGarmin())
        assertEquals(HttpMethod.Delete, h.requests.single().method)
        assertEquals(ApiPaths.INTEGRATION_GARMIN, h.requests.single().url.encodedPath)
    }
}
