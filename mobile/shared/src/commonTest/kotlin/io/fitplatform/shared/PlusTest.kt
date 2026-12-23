package io.fitplatform.shared

import io.fitplatform.contracts.api.activity.StreamMetric
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.plus.PlusDto
import io.fitplatform.contracts.api.plus.PlusStore
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.domain.ActivityStreams
import io.fitplatform.domain.AppError
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.PlusRepository
import io.fitplatform.shared.activities.Charts
import io.fitplatform.shared.activities.Stretches
import io.fitplatform.shared.plus.PlusBook
import io.fitplatform.shared.plus.PlusShop
import io.fitplatform.shared.plus.Purchase
import io.fitplatform.shared.rank.BestEver
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone

class PlusTest {
    private var server = PlusDto(active = false, account = "a")
    private val sent = mutableListOf<String>()
    private val repo = object : PlusRepository {
        override suspend fun get() = Outcome.Success(server)
        override suspend fun bought(store: PlusStore, proof: String): Outcome<PlusDto> {
            sent += proof
            if (proof != "good") return Outcome.Failure(AppError.Server(422, "This purchase doesn't count"))
            server = server.copy(active = true, store = store)
            return Outcome.Success(server)
        }
    }
    private var owns: String? = null
    private val shop = object : PlusShop {
        override val store = PlusStore.GOOGLE
        override val manageUrl = ""
        override suspend fun price() = "1,99 \u20AC"
        override suspend fun buy(account: String) = Purchase.Cancelled
        override suspend fun owned() = owns
    }

    @Test
    fun whatever_needs_plus_leads_to_its_page_without_it() = runTest {
        val book = PlusBook(repo, shop)
        var went = 0
        book.need { went++ }
        assertEquals(1, went, "nobody knows yet: the server has the last word")
        book.refresh()
        book.need { went++ }
        assertEquals(1, went)
        assertTrue(book.asked.value)
        book.shown()
        assertEquals(AppError.NotFound, book.restore())
        owns = "good"
        book.refresh() // renewed in the store meanwhile
        book.need { went++ }
        assertEquals(2, went)
        assertFalse(book.asked.value)
    }

    @Test
    fun a_purchase_the_server_refuses_unlocks_nothing() = runTest {
        val book = PlusBook(repo, shop)
        owns = "bad"
        book.refresh()
        assertEquals(listOf("bad"), sent)
        assertFalse(book.state.value!!.active)
    }

    @Test
    fun on_a_phone_without_a_store_it_is_only_asked_for() = runTest {
        val book = PlusBook(repo)
        book.refresh()
        assertEquals(AppError.NotFound, book.restore())
    }

    @Test
    fun the_best_there_ever_was() {
        assertNull(BestEver.of(listOf(aRun("r", "2026-12-01T08:00:00Z", Sport.CYCLING)), TimeZone.UTC))
        val runs = listOf("2025-03-03" to 5_000.0, "2025-03-09" to 21_000.0, "2025-03-10" to 9_000.0, "2026-12-22" to 10_000.0)
            .map { (day, m) -> aRun(day, "${day}T08:00:00Z").copy(distanceM = m) }
        val best = BestEver.of(runs, TimeZone.UTC)!!
        assertEquals("2025-03-09", best.longestId)
        assertEquals(26_000.0, best.weekM)
        assertEquals(LocalDate(2025, 3, 3), best.week)
        assertEquals(45_000.0, best.totalM)
    }

    @Test
    fun a_segment_is_picked_by_distance_and_sent_by_time() {
        val n = 601
        val charts = Charts.build(
            ActivityStreams(originalSampleCount = n, cadenceUnit = null, series = mapOf(StreamMetric.TIME_OFFSET to List(n) { it * 1.0 }, StreamMetric.DISTANCE to List(n) { it * 3.0 }, StreamMetric.LAT to List(n) { 44.8 + it * 0.00003 }, StreamMetric.LNG to List(n) { 20.45 })),
            Sport.RUNNING,
        )!!
        val s = Stretches(charts, UnitSystem.METRIC)
        assertEquals(4, s.lengths.first(), "a little over the least")
        assertEquals(18, s.lengths.last(), "no longer than the run")
        assertEquals(14, s.starts.last())
        val (from, to) = s.seconds(s.samples(5, 10))
        assertTrue(from in 166..168 && to in 499..501, "$from to $to")
        assertEquals(600, s.seconds(s.samples(14, 18)).second, "it ends where the run does")
    }
}
