package io.fitplatform.data

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.ContractsJson
import io.fitplatform.contracts.api.activity.ActivityDetailDto
import io.fitplatform.contracts.api.activity.ActivitySource
import io.fitplatform.contracts.api.activity.ActivityStreamsDto
import io.fitplatform.contracts.api.activity.ActivitySummaryDto
import io.fitplatform.contracts.api.activity.SplitDto
import io.fitplatform.contracts.api.activity.StreamMetric
import io.fitplatform.contracts.api.activity.ImportItemDto
import io.fitplatform.contracts.api.activity.ImportResultDto
import io.fitplatform.contracts.api.activity.ImportStatus
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.integration.GarminSyncDto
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
import io.fitplatform.data.repository.SignOutCleanup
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
import io.ktor.http.HttpMethod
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
import kotlin.test.assertNull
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
        init {
            SignOutCleanup(session, db)
        }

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
        assertEquals(listOf("b"), h.repo.observeLatest(null, 1).first().map { it.id })
        assertEquals(listOf("b", "a"), h.repo.observeLatest(Sport.RUNNING, 5).first().map { it.id })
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
    fun yourWordsAndPhotosShowAtOnceAndPhotosStayOnThePhone() = runTest {
        val photo = byteArrayOf(1, 2, 3)
        val h = Harness { req ->
            when {
                req.url.encodedPath == ApiPaths.activityPhoto("a", "p") && req.method == HttpMethod.Get -> respond(photo)
                req.url.encodedPath == ApiPaths.activityPhoto("a", "p") -> json(ActivitySummaryDto.serializer(), activity("a", 1))
                req.url.encodedPath == ApiPaths.activityPhotos("a") -> json(ActivitySummaryDto.serializer(), activity("a", 1).copy(photos = listOf("p")))
                req.url.encodedPath == ApiPaths.activity("a") -> json(ActivitySummaryDto.serializer(), activity("a", 1).copy(name = "Snow", note = "Cold"))
                else -> error("unexpected ${req.url}")
            }
        }
        h.repo.change("a", "Snow", "Cold")
        assertEquals("Snow" to "Cold", h.repo.observe().first().single().let { it.name to it.note })
        h.repo.addPhoto("a", photo)
        assertEquals(listOf("p"), h.repo.observe().first().single().photos)

        assertTrue(photo.contentEquals(h.repo.photo("a", "p")))
        val asked = h.requests.size
        assertTrue(photo.contentEquals(h.repo.photo("a", "p")))
        assertEquals(asked, h.requests.size, "kept on the phone")

        h.repo.removePhoto("a", "p")
        assertEquals(emptyList(), h.repo.observe().first().single().photos)
        assertNull(h.db.cachedActivityPhotoQueries.selectById("p", userId).executeAsOneOrNull())
        h.repo.addPhoto("a", photo)
        h.repo.photo("a", "p")
        h.session.signedOut()
        assertNull(h.db.cachedActivityPhotoQueries.selectById("p", userId).executeAsOneOrNull())
    }

    @Test
    fun newActivitiesAtGarminAreFetchedThenSynced() = runTest {
        var check = GarminSyncDto(checked = true, imported = 1)
        val h = Harness { req ->
            when {
                req.url.encodedPath == ApiPaths.GARMIN_SYNC -> json(GarminSyncDto.serializer(), check)
                req.since() == 0L -> json(SyncChangesDto.serializer(), SyncChangesDto(listOf(upsert(activity("a", 1))), 7, false))
                else -> json(SyncChangesDto.serializer(), SyncChangesDto(emptyList(), 7, false))
            }
        }
        assertTrue(h.repo.fetchFromGarmin())
        assertEquals(listOf("a"), h.cachedIds())
        assertEquals(HttpMethod.Post, h.requests.first().method)

        check = GarminSyncDto(checked = true, imported = 0)
        assertEquals(false, h.repo.fetchFromGarmin())
        assertEquals(4, h.requests.size)

        // Not connected: nothing more to ask.
        check = GarminSyncDto(checked = false, imported = 0)
        assertEquals(false, h.repo.fetchFromGarmin())
        assertEquals(5, h.requests.size)
    }

    @Test
    fun aServerThatCantCheckGarminChangesNothing() = runTest {
        val h = Harness { respond("", HttpStatusCode.NotFound) }
        assertEquals(false, h.repo.fetchFromGarmin())
        assertEquals(1, h.requests.size)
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

    private fun detail(a: ActivitySummaryDto) = ActivityDetailDto(
        summary = a,
        timerS = 1560.0,
        maxHr = 160,
        splitsKm = listOf(SplitDto(1, 1000.0, 300.0, 300.0, 10.0 / 3, 140)),
        availableStreams = listOf(StreamMetric.TIME_OFFSET, StreamMetric.HR),
    )

    private fun streams(id: String) = ActivityStreamsDto(
        activityId = id,
        originalSampleCount = 3,
        streams = mapOf(StreamMetric.TIME_OFFSET to listOf(0.0, 1.0, 2.0), StreamMetric.HR to listOf(140.0, null, 142.0)),
    )

    /** Serves sync with activity "a", and its detail and streams while [online]. */
    private inner class DetailServer {
        var online = true
        var deleted = false
        val a = activity("a", 1)

        fun harness() = Harness { req ->
            if (!online) throw IOException("no route to host")
            val notFound = { respond("""{"code":"NOT_FOUND","title":"Not found","status":404}""", HttpStatusCode.NotFound) }
            when (req.url.encodedPath) {
                ApiPaths.SYNC_CHANGES -> json(
                    SyncChangesDto.serializer(),
                    if (deleted) SyncChangesDto(listOf(delete("a")), 2, false) else SyncChangesDto(listOf(upsert(a)), 1, false),
                )
                ApiPaths.activity("a") -> if (deleted) notFound() else json(ActivityDetailDto.serializer(), detail(a))
                ApiPaths.activityStreams("a") -> if (deleted) notFound() else json(ActivityStreamsDto.serializer(), streams("a"))
                else -> error("unexpected ${req.url}")
            }
        }
    }

    @Test
    fun openedActivitiesStayReadableOffline() = runTest {
        val server = DetailServer()
        val h = server.harness()
        h.repo.sync()
        assertNull(h.repo.cachedDetail("a"), "never opened: nothing saved yet")
        assertEquals("Activity a", h.repo.cachedSummary("a")?.name)

        val fresh = (h.repo.refreshDetail("a") as Outcome.Success).value
        assertEquals(160, fresh.detail.maxHr)
        assertEquals(listOf(140.0, null, 142.0), fresh.streams?.get(StreamMetric.HR), "gaps stay gaps")
        assertEquals("1000", h.requests.last { it.url.encodedPath.endsWith("/streams") }.url.parameters["maxPoints"])

        server.online = false
        assertEquals(Outcome.Failure(AppError.Network), h.repo.refreshDetail("a"))
        assertEquals(fresh, h.repo.cachedDetail("a"), "the saved copy is what was shown online")

        h.session.signedOut()
        assertNull(h.repo.cachedDetail("a"))
        assertEquals(0, h.db.cachedActivityDetailQueries.selectById("a", userId).executeAsList().size)
    }

    @Test
    fun aSyncedDeleteTakesTheSavedDetailWithIt() = runTest {
        val server = DetailServer()
        val h = server.harness()
        h.repo.sync()
        h.repo.refreshDetail("a")

        server.deleted = true // on another device
        h.repo.sync()
        assertTrue(h.cachedIds().isEmpty())
        assertNull(h.repo.cachedDetail("a"))
    }

    @Test
    fun openingAnActivityDeletedElsewhereRemovesItAtOnce() = runTest {
        val server = DetailServer()
        val h = server.harness()
        h.repo.sync()
        h.repo.refreshDetail("a")

        server.deleted = true // on another device; no sync here yet
        assertEquals(Outcome.Failure(AppError.NotFound), h.repo.refreshDetail("a"))
        assertTrue(h.cachedIds().isEmpty())
        assertNull(h.repo.cachedDetail("a"))
        assertNull(h.repo.cachedSummary("a"))
    }

    @Test
    fun fileNamesAreMadeSafeForTheUploadHeader() {
        assertEquals("run.fit", safeFileName("C:\\Users\\me\\run.fit"))
        assertEquals("a_b_.fit", safeFileName("a\"b\u00e9.fit"))
        assertEquals("upload", safeFileName(""))
    }
}
