package io.fitplatform.data

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.ContractsJson
import io.fitplatform.contracts.api.activity.ActivityDetailDto
import io.fitplatform.contracts.api.activity.ActivitySource
import io.fitplatform.contracts.api.activity.ActivityStreamsDto
import io.fitplatform.contracts.api.activity.ActivitySummaryDto
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.progress.ConsistencyDto
import io.fitplatform.contracts.api.progress.GarminPredictionDto
import io.fitplatform.contracts.api.progress.GarminPredictionsDto
import io.fitplatform.contracts.api.progress.ProgressDto
import io.fitplatform.contracts.api.progress.ProgressWeekDto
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
import io.fitplatform.data.repository.ActivityRepositoryImpl
import io.fitplatform.data.repository.OfflineCopiesImpl
import io.fitplatform.data.repository.ProgressRepositoryImpl
import io.fitplatform.data.repository.SignOutCleanup
import io.fitplatform.domain.AppError
import io.fitplatform.domain.Outcome
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.io.IOException
import kotlinx.serialization.KSerializer

/** What the app keeps for when there is no connection: Progress, and the newest activities without opening them. */
class OfflineTest {
    private class MemoryTokenStore(var tokens: StoredTokens?) : TokenStore {
        override fun load() = tokens
        override fun save(tokens: StoredTokens) { this.tokens = tokens }
        override fun clear() { tokens = null }
    }

    private val userId = "0193d6f2-0000-7000-8000-000000000001"
    private val session = SessionManager(MemoryTokenStore(StoredTokens(userId, "access", "refresh")))
    private val db = FitDatabase(JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY).also { FitDatabase.Schema.create(it) })
    private val asked = mutableListOf<String>()
    private var connected = true
    private var broken: String? = null
    private var later = 0.hours

    private val api = FitApi(
        MockEngine { req ->
            if (!connected) throw IOException("no network")
            val path = req.url.encodedPath
            val weeks = req.url.parameters["weeks"]
            asked += path.removePrefix(ApiPaths.BASE) + (weeks?.let { "?$it" } ?: "")
            when {
                path == ApiPaths.PROGRESS -> json(ProgressDto.serializer(), progress(weeks!!.toInt()))
                path == ApiPaths.PROGRESS_GARMIN_PREDICTIONS -> json(GarminPredictionsDto.serializer(), GarminPredictionsDto(listOf(five)))
                broken != null && broken!! in path -> respond("", HttpStatusCode.InternalServerError)
                path.endsWith("/streams") -> json(ActivityStreamsDto.serializer(), ActivityStreamsDto(path.split('/').let { it[it.lastIndex - 1] }, 0, null, emptyMap()))
                else -> json(ActivityDetailDto.serializer(), ActivityDetailDto(activity(path.substringAfterLast("run").toInt())))
            }
        },
        ApiConfig("http://test.local/"), session,
    )
    private val activities = ActivityRepositoryImpl(api, db, session, Dispatchers.Unconfined)
    private val progress = ProgressRepositoryImpl(api, db, session, Dispatchers.Unconfined)
    private val copies = OfflineCopiesImpl(
        activities, progress, db, session, Dispatchers.Unconfined,
        object : Clock { override fun now() = Clock.System.now() + later },
    )

    init {
        SignOutCleanup(session, db)
    }

    private val five = GarminPredictionDto(5_000.0, 1_272, LocalDate(2026, 12, 20))

    private fun progress(weeks: Int) = ProgressDto(
        asOf = LocalDate(2026, 12, 20), weeks = List(weeks) { ProgressWeekDto(LocalDate(2026, 12, 14), 1, 1.0, 1.0) },
        consistency = ConsistencyDto(1, 1, 1, 1), load = emptyList(), vo2max = emptyList(), predictions = emptyList(), records = emptyList(),
    )

    private fun activity(n: Int) = ActivitySummaryDto(
        id = "run$n", source = ActivitySource.FIT_UPLOAD, sport = Sport.RUNNING, name = "Run $n",
        startAt = Instant.parse("2026-11-01T06:00:00Z") + (24 * n).hours, distanceM = 5000.0, version = 0,
    )

    private fun <T> MockRequestHandleScope.json(s: KSerializer<T>, body: T) =
        respond(ContractsJson.encodeToString(s, body), HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))

    /** As a sync would store it. */
    private fun runs(range: IntRange) = range.forEach { n ->
        val a = activity(n)
        db.cachedActivityQueries.upsert(a.id, userId, a.startAt.toEpochMilliseconds(), a.sport.name, ContractsJson.encodeToString(ActivitySummaryDto.serializer(), a))
    }

    @Test
    fun progressIsSavedOneRangeAtATimeAndSigningOutRemovesIt() = runTest {
        assertNull(progress.cached(12))
        assertEquals(12, (progress.progress(12) as Outcome.Success).value.weeks.size)
        progress.progress(52)

        connected = false
        assertEquals(Outcome.Failure(AppError.Network), progress.progress(12))
        assertEquals(progress(12), progress.cached(12))
        assertNull(progress.cached(26))
        assertEquals(52, progress.cached(52)?.weeks?.size)

        connected = true
        assertEquals(listOf(five), (progress.setGarminPrediction(5_000.0, 1_272) as Outcome.Success).value)
        assertEquals(listOf(five), progress.cached(12)?.garminPredictions)
        assertEquals(listOf(five), progress.cached(52)?.garminPredictions, "in every saved range")

        session.signedOut()
        assertEquals(0, count("cached_progress"))
    }

    @Test
    fun theNewestActivitiesAndProgressAreFetchedOnceThenOnlyWhatIsNew() = runTest {
        runs(1..25)
        activities.refreshDetail("run25") // opened by hand before
        asked.clear()

        copies.topUp()
        val details = asked.filter { it.startsWith("/activities/") && !it.endsWith("/streams") }
        assertEquals((24 downTo 6).map { "/activities/run$it" }, details, "the newest 20 without the one already here")
        assertEquals(listOf("/progress?12", "/progress?26", "/progress?52"), asked.takeLast(3))

        connected = false
        assertNotNull(activities.cachedDetail("run6"))
        assertNull(activities.cachedDetail("run5"))

        connected = true
        asked.clear()
        copies.topUp()
        assertEquals(emptyList(), asked, "everything is here")

        runs(26..26)
        copies.topUp()
        assertEquals(setOf("/activities/run26", "/activities/run26/streams", "/progress?12", "/progress?26", "/progress?52"), asked.toSet(), "a new run changes Progress too")

        asked.clear()
        later = 13.hours
        copies.topUp()
        assertEquals(3, asked.size, "Progress again after half a day")
    }

    @Test
    fun aMissingConnectionEndsItButOneActivityThatFailsDoesNot() = runTest {
        runs(1..3)
        connected = false
        copies.topUp()
        assertEquals(0, count("cached_activity_detail"))

        connected = true
        broken = "run2"
        copies.topUp()
        assertNotNull(activities.cachedDetail("run1"))
        assertNull(activities.cachedDetail("run2"))
        assertNotNull(progress.cached(52))
    }

    private fun count(table: String): Int = when (table) {
        "cached_progress" -> listOf(12L, 26L, 52L).count { db.cachedProgressQueries.selectByWeeks(userId, it).executeAsOneOrNull() != null }
        else -> (1..3).count { db.cachedActivityDetailQueries.selectById("run$it", userId).executeAsOneOrNull() != null }
    }

    @Test
    fun anOlderAppsDatabaseGetsTheNewTable() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        FitDatabase.Schema.create(driver)
        driver.execute(null, "DROP TABLE cached_progress", 0)
        FitDatabase.Schema.migrate(driver, 4, FitDatabase.Schema.version)
        val rows = driver.executeQuery(null, "SELECT count(*) FROM cached_progress", { c -> c.next(); QueryResult.Value(c.getLong(0)) }, 0).value
        assertEquals(0L, rows)
        assertEquals(5L, FitDatabase.Schema.version)
    }
}
