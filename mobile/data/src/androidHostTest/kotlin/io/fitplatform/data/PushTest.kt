package io.fitplatform.data

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.ContractsJson
import io.fitplatform.contracts.api.activity.ActivitySource
import io.fitplatform.contracts.api.activity.ActivitySummaryDto
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.auth.LogoutRequest
import io.fitplatform.contracts.api.auth.TokenResponse
import io.fitplatform.contracts.api.push.PushDeviceDto
import io.fitplatform.contracts.api.push.PushPlatform
import io.fitplatform.contracts.api.sync.SyncChangeDto
import io.fitplatform.contracts.api.sync.SyncChangesDto
import io.fitplatform.contracts.api.sync.SyncEntityType
import io.fitplatform.contracts.api.sync.SyncOp
import io.fitplatform.data.api.ApiConfig
import io.fitplatform.data.api.FitApi
import io.fitplatform.data.auth.SessionManager
import io.fitplatform.data.auth.StoredTokens
import io.fitplatform.data.auth.TokenStore
import io.fitplatform.data.db.FitDatabase
import io.fitplatform.data.push.PushHandler
import io.fitplatform.data.push.PushRegistrar
import io.fitplatform.data.push.PushTokens
import io.fitplatform.data.repository.ActivityRepositoryImpl
import io.fitplatform.data.repository.AuthRepositoryImpl
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.util.Collections
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Instant

class PushTest {

    private class MemoryTokenStore(var tokens: StoredTokens?) : TokenStore {
        override fun load() = tokens
        override fun save(tokens: StoredTokens) { this.tokens = tokens }
        override fun clear() { tokens = null }
    }

    private val userId = "0193d6f2-0000-7000-8000-000000000001"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** Requests as "METHOD path body", in order. */
    private val requests: MutableList<String> = Collections.synchronizedList(mutableListOf())
    private var newActivities = 0

    private val session = SessionManager(MemoryTokenStore(StoredTokens(userId, "access", "refresh")))
    private val api = FitApi(
        MockEngine { req ->
            val body = (req.body as? io.ktor.http.content.OutgoingContent.ByteArrayContent)?.bytes()?.decodeToString().orEmpty()
            requests += "${req.method.value} ${req.url.encodedPath} $body".trim()
            val json = headersOf(HttpHeaders.ContentType, "application/json")
            when (req.url.encodedPath) {
                ApiPaths.ME_PUSH_DEVICES, ApiPaths.AUTH_LOGOUT -> respond("", HttpStatusCode.NoContent)
                ApiPaths.AUTH_LOGIN -> respond(ContractsJson.encodeToString(TokenResponse.serializer(), TokenResponse(userId, "access2", 900, "refresh2", 9999)), HttpStatusCode.OK, json)
                ApiPaths.SYNC_CHANGES -> respond(ContractsJson.encodeToString(SyncChangesDto.serializer(), changes()), HttpStatusCode.OK, json)
                else -> error("unexpected ${req.url}")
            }
        },
        ApiConfig("http://test.local/"),
        session,
    )
    private val tokens = PushTokens()
    private val auth = AuthRepositoryImpl(api, session, tokens)
    private val activities = ActivityRepositoryImpl(
        api, FitDatabase(JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY).also { FitDatabase.Schema.create(it) }), session, Dispatchers.Unconfined,
    )
    private val handler = PushHandler(tokens, session, activities)

    private fun changes(): SyncChangesDto {
        val list = List(newActivities) {
            val a = ActivitySummaryDto(
                id = "a$it", source = ActivitySource.FIT_UPLOAD, sport = Sport.RUNNING, name = "Run $it",
                startAt = Instant.parse("2026-12-15T06:30:00Z"), distanceM = 5000.0, version = 0,
            )
            SyncChangeDto(SyncEntityType.ACTIVITY, a.id, SyncOp.UPSERT, a)
        }
        newActivities = 0
        return SyncChangesDto(list, list.size.toLong(), false)
    }

    private fun register(token: String) =
        "PUT ${ApiPaths.ME_PUSH_DEVICES} ${ContractsJson.encodeToString(PushDeviceDto.serializer(), PushDeviceDto(PushPlatform.ANDROID, token))}"

    /** Waits for the registrar, which runs on its own threads. */
    private fun awaitRequests(vararg expected: String) = runBlocking {
        withTimeout(5_000) { while (requests.toList() != expected.toList()) delay(10) }
    }

    @AfterTest
    fun stop() = scope.cancel()

    @Test
    fun theAddressIsRegisteredWhileSignedIn_andSigningOutSendsIt() = runBlocking {
        PushRegistrar(tokens, session, api).start(scope)
        delay(100)
        assertEquals(emptyList(), requests.toList(), "No address yet: nothing to register")

        tokens.update("fcm-1")
        awaitRequests(register("fcm-1"))
        tokens.update("fcm-1")
        tokens.update("fcm-2")
        awaitRequests(register("fcm-1"), register("fcm-2"))

        auth.logout()
        val logout = "POST ${ApiPaths.AUTH_LOGOUT} ${ContractsJson.encodeToString(LogoutRequest.serializer(), LogoutRequest("refresh", "fcm-2"))}"
        awaitRequests(register("fcm-1"), register("fcm-2"), logout)

        // The same account and address again, after signing back in.
        auth.login("ada@example.com", "secret pw")
        awaitRequests(register("fcm-1"), register("fcm-2"), logout, requests.first { it.contains(ApiPaths.AUTH_LOGIN) }, register("fcm-2"))
    }

    @Test
    fun aPushRefreshes_onlyWhileSignedIn() = runBlocking {
        newActivities = 2
        assertTrue(handler.received(PushDeviceDto.DATA_SYNC), "Two new activities came in")
        assertFalse(handler.received(null), "Nothing new the second time")
        assertFalse(handler.received("something-else"))
        assertEquals(2, requests.count { it.startsWith("GET ${ApiPaths.SYNC_CHANGES}") }, "An unknown kind of push is ignored")

        session.signedOut()
        assertFalse(handler.received(PushDeviceDto.DATA_SYNC))
        assertEquals(2, requests.count { it.startsWith("GET ${ApiPaths.SYNC_CHANGES}") }, "Signed out: the push was for an account no longer here")
    }
}
