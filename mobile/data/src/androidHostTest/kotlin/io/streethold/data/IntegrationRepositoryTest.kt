package io.streethold.data

import io.streethold.contracts.api.ApiPaths
import io.streethold.contracts.api.ContractsJson
import io.streethold.contracts.api.error.ApiProblem
import io.streethold.contracts.api.error.ErrorCodes
import io.streethold.contracts.api.integration.ConnectIntegrationDto
import io.streethold.contracts.api.integration.IntegrationCapabilitiesDto
import io.streethold.contracts.api.integration.IntegrationDto
import io.streethold.contracts.api.integration.IntegrationProvider
import io.streethold.contracts.api.integration.IntegrationStatus
import io.streethold.data.api.ApiConfig
import io.streethold.data.api.FitApi
import io.streethold.data.auth.SessionManager
import io.streethold.data.auth.StoredTokens
import io.streethold.data.repository.IntegrationRepositoryImpl
import io.streethold.domain.AppError
import io.streethold.domain.Outcome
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
