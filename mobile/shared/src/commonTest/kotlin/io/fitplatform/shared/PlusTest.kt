package io.fitplatform.shared

import io.fitplatform.contracts.api.activity.StreamMetric
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.news.MessageDto
import io.fitplatform.contracts.api.news.NewsDto
import io.fitplatform.contracts.api.plus.PlusDto
import io.fitplatform.contracts.api.plus.PlusPlan
import io.fitplatform.contracts.api.plus.PlusStore
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.domain.ActivityStreams
import io.fitplatform.domain.AppError
import io.fitplatform.domain.MorningReminder
import io.fitplatform.domain.NewsRepository
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.PlusRepository
import io.fitplatform.domain.ReminderSettings
import io.fitplatform.shared.activities.Charts
import io.fitplatform.shared.activities.Stretches
import io.fitplatform.shared.home.HomeNews
import io.fitplatform.shared.plus.PlusBook
import io.fitplatform.shared.plus.PlusOffer
import io.fitplatform.shared.plus.PlusShop
import io.fitplatform.shared.plus.Purchase
import io.fitplatform.shared.plus.Trial
import io.fitplatform.shared.plus.trialLastDay
import io.fitplatform.shared.plus.yearSaves
import io.fitplatform.shared.rank.BestEver
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.DateTimeUnit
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
    private class Kept : ReminderSettings {
        override fun read() = MorningReminder()
        override fun save(reminder: MorningReminder) = Unit
        var ends: Instant? = null
        override fun trialEnds() = ends
        override fun setTrialEnds(at: Instant?) { ends = at }
        var locked = false
        override fun plusLocked() = locked
        override fun setPlusLocked(on: Boolean) { locked = on }
        var gift: String? = null
        override fun giftSeen() = gift
        override fun seeGift(gift: String?) { this.gift = gift }
        var message: String? = null
        override fun messageSeen() = message
        override fun seeMessage(id: String?) { message = id }
    }

    private var owns: String? = null
    private val shop = object : PlusShop {
        override val store = PlusStore.GOOGLE
        override val manageUrl = ""
        override suspend fun offers() = emptyList<PlusOffer>()
        override suspend fun buy(plan: PlusPlan, account: String) = Purchase.Cancelled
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
    fun what_is_locked_stays_so_on_the_next_start() = runTest {
        val kept = Kept()
        val book = PlusBook(repo, shop, kept)
        assertFalse(book.locked.value, "nobody knows yet")
        book.refresh()
        assertTrue(book.locked.value)
        val next = PlusBook(repo, shop, kept)
        assertTrue(next.locked.value, "before the server answered")
        var went = 0
        next.need { went++ }
        assertEquals(0, went)
        owns = "good"
        next.refresh()
        assertFalse(next.locked.value || kept.locked)
        server = PlusDto(active = false, account = "a")
        owns = null
        next.refresh()
        next.forget()
        assertFalse(next.locked.value || kept.locked, "someone else may sign in here")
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
    fun the_end_of_a_trial_is_kept_for_its_reminder_until_it_is_over() = runTest {
        val kept = Kept()
        var told = 0
        val book = PlusBook(repo, shop, kept) { told++ }
        val end = Instant.parse("2027-01-06T10:00:00Z")
        server = PlusDto(true, until = end, trial = true)
        book.refresh()
        book.refresh()
        assertEquals(end, kept.ends)
        assertEquals(1, told)
        assertNull(server.trialLastDay(Instant.parse("2027-01-04T09:00:00Z"), TimeZone.UTC))
        assertEquals(LocalDate(2027, 1, 6), server.trialLastDay(Instant.parse("2027-01-04T11:00:00Z"), TimeZone.UTC))
        server = PlusDto(true, until = Instant.parse("2027-02-06T10:00:00Z"))
        book.refresh()
        assertNull(kept.ends)
        assertEquals(2, told)
        assertNull(server.trialLastDay(Instant.parse("2027-02-05T11:00:00Z"), TimeZone.UTC))
    }

    @Test
    fun a_present_is_told_once() = runTest {
        val kept = Kept()
        server = PlusDto(true, until = Instant.parse("2027-01-06T10:00:00Z"), giftFrom = "Ana")
        val book = PlusBook(repo, shop, kept)
        book.refresh()
        assertEquals("Ana", book.gift.value)
        book.giftSeen()
        book.refresh()
        assertNull(book.gift.value)
    }

    @Test
    fun a_message_stays_closed_and_a_new_one_shows() = runTest {
        var now: MessageDto? = MessageDto("1", "Hello")
        val news = HomeNews(object : NewsRepository { override suspend fun get() = Outcome.Success(NewsDto(now)) }, Kept())
        news.look()
        assertEquals("Hello", news.message.value?.text)
        news.close()
        news.look()
        assertNull(news.message.value)
        now = MessageDto("2", "New")
        news.look()
        assertEquals("New", news.message.value?.text)
        now = null
        news.look()
        assertNull(news.message.value)
    }

    @Test
    fun a_free_trial_as_the_stores_write_it() {
        assertEquals(Trial(1, DateTimeUnit.MONTH), Trial.of("P1M"))
        assertEquals(Trial(2, DateTimeUnit.WEEK), Trial.of("P2W"))
        assertEquals(Trial(2, DateTimeUnit.WEEK), Trial.of("P14D"))
        assertEquals(Trial(30, DateTimeUnit.DAY), Trial.of("P30D"))
        assertEquals(Trial(30, DateTimeUnit.DAY), Trial.of("P4W2D"))
        assertEquals(Trial(12, DateTimeUnit.MONTH), Trial.of("P1Y"))
        listOf(null, "", "P0D", "soon").forEach { assertNull(Trial.of(it), "$it") }
        assertEquals(LocalDate(2027, 2, 28), Trial(1, DateTimeUnit.MONTH).endsOn(LocalDate(2027, 1, 31)))
    }

    @Test
    fun what_a_year_saves() {
        val month = PlusOffer(PlusPlan.MONTHLY, "$1.99", 1.99)
        assertEquals(37, listOf(PlusOffer(PlusPlan.YEARLY, "$14.99", 14.99), month).yearSaves())
        assertNull(listOf(PlusOffer(PlusPlan.YEARLY, "$23.88", 23.88), month).yearSaves())
        assertNull(listOf(month).yearSaves())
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
