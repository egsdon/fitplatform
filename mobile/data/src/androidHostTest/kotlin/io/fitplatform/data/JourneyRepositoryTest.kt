package io.fitplatform.data

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import io.fitplatform.contracts.api.ContractsJson
import io.fitplatform.contracts.api.journey.JourneyDto
import io.fitplatform.contracts.api.journey.JourneyStopDto
import io.fitplatform.contracts.api.journey.JourneysDto
import io.fitplatform.data.api.ApiConfig
import io.fitplatform.data.api.FitApi
import io.fitplatform.data.auth.SessionManager
import io.fitplatform.data.auth.StoredTokens
import io.fitplatform.data.auth.TokenStore
import io.fitplatform.data.db.FitDatabase
import io.fitplatform.data.repository.JourneyRepositoryImpl
import io.fitplatform.data.repository.SignOutCleanup
import io.fitplatform.domain.Outcome
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.io.IOException

class JourneyRepositoryTest {
    private class MemoryTokenStore(var tokens: StoredTokens?) : TokenStore {
        override fun load() = tokens
        override fun save(tokens: StoredTokens) { this.tokens = tokens }
        override fun clear() { tokens = null }
    }

    private val session = SessionManager(MemoryTokenStore(StoredTokens("u1", "access", "refresh")))
    private val db = FitDatabase(JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY).also { FitDatabase.Schema.create(it) })
    private val journey = JourneyDto("j", "Alpha", "Bravo", Instant.parse("2026-12-10T00:00:00Z"), 9_000, "", listOf(JourneyStopDto("Bravo", "Land", 0.0, 0.0, 9_000)))
    private var onServer = emptyList<JourneyDto>()
    private var connected = true
    private val api = FitApi(
        MockEngine { req ->
            if (!connected) throw IOException("no network")
            when (req.method) {
                HttpMethod.Post -> onServer = listOf(journey)
                HttpMethod.Delete -> onServer = emptyList()
                else -> Unit
            }
            respond(ContractsJson.encodeToString(JourneysDto.serializer(), JourneysDto(onServer)), HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
        },
        ApiConfig("http://test.local/"), session,
    )
    private val journeys = JourneyRepositoryImpl(api, db, session, Dispatchers.Unconfined)

    init {
        SignOutCleanup(session, db)
    }

    @Test
    fun aJourneyStaysOnThePhoneUntilGivenUpOrSignedOut() = runTest {
        assertNull(journeys.observe().first(), "not known yet")
        journeys.refresh()
        assertEquals(emptyList(), journeys.observe().first(), "known: none")
        journeys.start("city")
        assertEquals(listOf(journey), journeys.observe().first())

        connected = false
        assertIs<Outcome.Failure>(journeys.refresh())
        assertIs<Outcome.Failure>(journeys.giveUp("j"))
        assertEquals(listOf(journey), journeys.observe().first(), "offline it is still there")

        connected = true
        journeys.giveUp("j")
        assertEquals(emptyList(), journeys.observe().first())

        journeys.start("city")
        session.signedOut()
        assertNull(db.cachedJourneysQueries.selectByUser("u1").executeAsOneOrNull())
    }
}
