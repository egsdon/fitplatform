package io.fitplatform.data

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.fit.TrackPoint
import io.fitplatform.data.auth.SessionManager
import io.fitplatform.data.auth.StoredTokens
import io.fitplatform.data.auth.TokenStore
import io.fitplatform.data.db.FitDatabase
import io.fitplatform.data.repository.RecordingStoreImpl
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class RecordingStoreTest {
    private object Tokens : TokenStore {
        override fun load() = StoredTokens("0193d6f2-0000-7000-8000-000000000001", "access", "refresh")
        override fun save(tokens: StoredTokens) = Unit
        override fun clear() = Unit
    }

    @Test
    fun aRecordingIsKeptPointByPointUntilItIsSent() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        FitDatabase.Schema.create(driver)
        val db = FitDatabase(driver)
        val store = RecordingStoreImpl(db, SessionManager(Tokens))
        val at = Instant.parse("2026-12-23T07:00:00Z")
        store.begin("a", Sport.RUNNING, at)
        store.add("a", TrackPoint(1_000, 44.8, 10.33, 0.0), 1_000)
        store.add("a", TrackPoint(2_000, 44.80003, 10.33, 3.3, 142), 2_000)
        store.guide("a", "{}")
        val open = store.open()!!
        assertEquals(at, open.startAt)
        assertEquals(2_000, open.timerMs)
        assertEquals(TrackPoint(2_000, 44.80003, 10.33, 3.3, 142), open.points.last())
        assertEquals("{}", open.guide)
        store.finish("a", byteArrayOf(1, 2, 3))
        assertNull(store.open())
        assertContentEquals(byteArrayOf(1, 2, 3), store.waiting().single().file)
        assertTrue(db.recordingQueries.points("a").executeAsList().isEmpty())
        store.remove("a")
        assertTrue(store.waiting().isEmpty())

        store.begin("b", Sport.RUNNING, at, indoor = true)
        store.add("b", TrackPoint(1_000, null, null, 0.0, 120), 1_000)
        val inside = store.open()!!
        assertTrue(inside.indoor && !open.indoor)
        assertEquals(TrackPoint(1_000, null, null, 0.0, 120), inside.points.single())
    }
}
