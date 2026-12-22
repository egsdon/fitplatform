package io.fitplatform.data

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import io.fitplatform.data.api.ApiConfig
import io.fitplatform.data.api.FitApi
import io.fitplatform.data.auth.SessionManager
import io.fitplatform.data.auth.StoredTokens
import io.fitplatform.data.auth.TokenStore
import io.fitplatform.data.db.FitDatabase
import io.fitplatform.data.repository.PhotoRepositoryImpl
import io.fitplatform.data.repository.SignOutCleanup
import io.fitplatform.domain.Outcome
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.io.IOException

class PhotoRepositoryTest {
    private class MemoryTokenStore(var tokens: StoredTokens?) : TokenStore {
        override fun load() = tokens
        override fun save(tokens: StoredTokens) { this.tokens = tokens }
        override fun clear() { tokens = null }
    }

    private val session = SessionManager(MemoryTokenStore(StoredTokens("u1", "access", "refresh")))
    private val db = FitDatabase(JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY).also { FitDatabase.Schema.create(it) })
    private var onServer: Pair<String, ByteArray>? = null
    private var connected = true
    private val asked = mutableListOf<String>()
    private val api = FitApi(
        MockEngine { req ->
            if (!connected) throw IOException("no network")
            val tag = req.headers[HttpHeaders.IfNoneMatch]
            asked += listOfNotNull(req.method.value, tag).joinToString(" ")
            val there = onServer
            when {
                req.method == HttpMethod.Post -> respond("", HttpStatusCode.NoContent)
                req.method == HttpMethod.Delete -> respond("", HttpStatusCode.NoContent).also { onServer = null }
                there == null -> respond("", HttpStatusCode.NotFound)
                tag == there.first -> respond("", HttpStatusCode.NotModified)
                else -> respond(there.second, HttpStatusCode.OK, headersOf(HttpHeaders.ETag, there.first))
            }
        },
        ApiConfig("http://test.local/"), session,
    )
    private val photos = PhotoRepositoryImpl(api, db, session, Dispatchers.Unconfined)

    init {
        SignOutCleanup(session, db)
    }

    @Test
    fun aPictureFromAnotherDeviceIsFetchedOnceAndStaysOffline() = runTest {
        assertEquals(Outcome.Success(Unit), photos.refresh())
        assertNull(photos.observe().first())

        onServer = "\"a\"" to byteArrayOf(1, 2)
        photos.refresh()
        assertContentEquals(byteArrayOf(1, 2), photos.observe().first())
        photos.refresh()
        assertEquals(listOf("GET", "GET", "GET \"a\""), asked)

        connected = false
        assertIs<Outcome.Failure>(photos.refresh())
        assertContentEquals(byteArrayOf(1, 2), photos.observe().first())

        connected = true
        onServer = null
        photos.refresh()
        assertNull(photos.observe().first(), "removed on another device")
    }

    @Test
    fun aNewPictureShowsAtOnceAndSigningOutTakesItAway() = runTest {
        photos.set(byteArrayOf(5))
        assertContentEquals(byteArrayOf(5), photos.observe().first())
        connected = false
        assertIs<Outcome.Failure>(photos.set(byteArrayOf(6)))
        assertIs<Outcome.Failure>(photos.remove())
        assertContentEquals(byteArrayOf(5), photos.observe().first(), "a failed change changes nothing")
        connected = true
        photos.remove()
        assertNull(photos.observe().first())

        photos.set(byteArrayOf(5))
        session.signedOut()
        assertNull(db.cachedPhotoQueries.selectByUser("u1").executeAsOneOrNull())
    }
}
