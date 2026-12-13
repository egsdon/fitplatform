package io.fitplatform.data

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.ContractsJson
import io.fitplatform.contracts.api.activity.ActivitySource
import io.fitplatform.contracts.api.activity.ActivitySummaryDto
import io.fitplatform.contracts.api.activity.ImportItemDto
import io.fitplatform.contracts.api.activity.ImportResultDto
import io.fitplatform.contracts.api.activity.ImportStatus
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.sync.SyncChangeDto
import io.fitplatform.contracts.api.sync.SyncChangesDto
import io.fitplatform.contracts.api.sync.SyncEntityType
import io.fitplatform.contracts.api.sync.SyncOp
import io.fitplatform.data.api.ApiConfig
import io.fitplatform.data.api.FitApi
import io.fitplatform.data.api.safeFileName
import io.fitplatform.data.auth.SessionManager
import io.fitplatform.data.auth.StoredTokens
import io.fitplatform.data.auth.TokenStore
import io.fitplatform.data.db.FitDatabase
import io.fitplatform.data.repository.ActivityRepositoryImpl
import io.fitplatform.domain.AppError
import io.fitplatform.domain.Outcome
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.io.IOException
import kotlinx.serialization.KSerializer
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Instant

class ActivityRepositoryTest {

    private class MemoryTokenStore(var tokens: StoredTokens?) : TokenStore {
        override fun load() = tokens
        override fun save(tokens: StoredTokens) { this.tokens = tokens }
        override fun clear() { tokens = null }
    }

    private val userId = "0193d6f2-0000-7000-8000-000000000001"

    private fun activity(id: String, day: Int, sport: Sport = Sport.RUNNING) = ActivitySummaryDto(
        id = id,
        source = ActivitySource.FIT_UPLOAD,
        sport = sport,
        name = "Activity $id",
        startAt = Instant.parse("2026-12-${day.toString().padStart(2, '0')}T06:30:00Z"),
        distanceM = 5000.0,
        version = 0,
    )

    private fun upsert(a: ActivitySummaryDto) = SyncChangeDto(SyncEntityType.ACTIVITY, a.id, SyncOp.UPSERT, a)
    private fun delete(id: String) = SyncChangeDto(SyncEntityType.ACTIVITY, id, SyncOp.DELETE)

    private inner class Harness(val server: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData) {
        val requests = mutableListOf<HttpRequestData>()
        val session = SessionManager(MemoryTokenStore(StoredTokens(userId, "access", "refresh")))
        val api = FitApi(MockEngine { req -> requests += req; server(req) }, ApiConfig("http://test.local/"), session)
        val db = FitDatabase(JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY).also { FitDatabase.Schema.create(it) })
        val repo = ActivityRepositoryImpl(api, db, session, Dispatchers.Unconfined)

        suspend fun cachedIds(sport: Sport? = null) = repo.observe(sport).first().map { it.id }
        fun cursor() = db.syncCursorQueries.selectSince(userId).executeAsOneOrNull()
    }

    private fun <T> MockRequestHandleScope.json(s: KSerializer<T>, body: T) =
        respond(ContractsJson.encodeToString(s, body), HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))

    private fun HttpRequestData.since() = url.parameters["since"]?.toLong()

    @Test
    fun syncAppliesChangesInOrderAndResumesFromWhereItLeftOff() = runTest {
        val h = Harness { req ->
            when (req.since()) {
                0L -> json(SyncChangesDto.serializer(), SyncChangesDto(listOf(upsert(activity("a", 1)), upsert(activity("b", 3))), 7, false))
                7L -> json(SyncChangesDto.serializer(), SyncChangesDto(listOf(delete("a"), upsert(activity("c", 2, Sport.CYCLING))), 9, false))
                else -> error("unexpected since=${req.since()}")
            }
        }
        assertEquals(Outcome.Success(2), h.repo.sync())
        assertEquals(listOf("b", "a"), h.cachedIds()) // newest first
        assertEquals(7L, h.cursor())

        assertEquals(Outcome.Success(2), h.repo.sync())
        assertEquals(listOf("b", "c"), h.cachedIds())
        assertEquals(listOf("c"), h.cachedIds(Sport.CYCLING))
        assertEquals(setOf(Sport.RUNNING, Sport.CYCLING), h.repo.observeSports().first())
        assertEquals(9L, h.cursor())
        assertEquals(listOf(0L, 7L), h.requests.map { it.since() })
        assertEquals("500", h.requests.first().url.parameters["limit"])
    }

    @Test
    fun syncKeepsAskingWhileTheServerHasMore() = runTest {
        val h = Harness { req ->
            val s = req.since()!!
            json(SyncChangesDto.serializer(), SyncChangesDto(listOf(upsert(activity("p$s", (s + 1).toInt()))), s + 1, hasMore = s < 2))
        }
        assertEquals(Outcome.Success(3), h.repo.sync())
        assertEquals(listOf("p2", "p1", "p0"), h.cachedIds())
        assertEquals(3L, h.cursor())
    }

    @Test
    fun offlineSyncKeepsTheCacheAndTheCursor() = runTest {
        var online = true
        val h = Harness { req ->
            if (!online) throw IOException("no route to host")
            json(SyncChangesDto.serializer(), SyncChangesDto(listOf(upsert(activity("a", 1))), 4, false))
        }
        h.repo.sync()
        online = false
        assertEquals(Outcome.Failure(AppError.Network), h.repo.sync())
        assertEquals(listOf("a"), h.cachedIds())
        assertEquals(4L, h.cursor())
    }

    @Test
    fun signingOutClearsTheActivityCacheAndCursor() = runTest {
        val h = Harness { json(SyncChangesDto.serializer(), SyncChangesDto(listOf(upsert(activity("a", 1))), 4, false)) }
        h.repo.sync()
        h.session.signedOut()
        assertTrue(h.repo.observe().first().isEmpty())
        assertEquals(0, h.db.cachedActivityQueries.selectByUser(userId).executeAsList().size)
        assertEquals(null, h.cursor())
    }

    @Test
    fun importUploadsTheFileAsMultipartThenSyncs() = runTest {
        val h = Harness { req ->
            when (req.url.encodedPath) {
                ApiPaths.ACTIVITIES_IMPORT -> json(
                    ImportResultDto.serializer(),
                    ImportResultDto(
                        imported = 1, duplicates = 0, failed = 1, skipped = 2,
                        items = listOf(
                            ImportItemDto("run.fit", ImportStatus.IMPORTED, "a"),
                            ImportItemDto("course.fit", ImportStatus.FAILED, message = "This FIT file is not an activity."),
                        ),
                    ),
                )
                ApiPaths.SYNC_CHANGES -> json(SyncChangesDto.serializer(), SyncChangesDto(listOf(upsert(activity("a", 1))), 1, false))
                else -> error("unexpected ${req.url}")
            }
        }
        val result = h.repo.import("watch export.zip", byteArrayOf(1, 2, 3))
        val summary = (result as Outcome.Success).value
        assertEquals(1, summary.imported)
        assertEquals(2, summary.skipped)
        assertEquals("This FIT file is not an activity.", summary.problems.single().message)
        assertEquals(listOf("a"), h.cachedIds())

        val upload = h.requests.first()
        assertTrue(upload.body.contentType!!.match(ContentType.MultiPart.FormData), "sent as ${upload.body.contentType}")
        val body = upload.body.toByteArray().decodeToString()
        assertContains(body, "name=\"file\"")
        assertContains(body, "filename=\"watch export.zip\"")
    }

    @Test
    fun fileNamesAreMadeSafeForTheUploadHeader() {
        assertEquals("run.fit", safeFileName("C:\\Users\\me\\run.fit"))
        assertEquals("a_b_.fit", safeFileName("a\"b\u00e9.fit"))
        assertEquals("upload", safeFileName(""))
    }
}
