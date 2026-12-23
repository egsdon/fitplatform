package io.fitplatform.shared

import io.fitplatform.contracts.api.activity.ActivitySource
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.domain.ActivityRepository
import io.fitplatform.domain.ActivitySummary
import io.fitplatform.domain.MorningReminder
import io.fitplatform.domain.ReminderSettings
import io.fitplatform.shared.home.Latest
import io.fitplatform.shared.reminders.RunArrivals
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest

class RunArrivalsTest {
    private var now = Instant.parse("2026-12-24T12:00:00Z")
    private val clock = object : Clock { override fun now() = this@RunArrivalsTest.now }
    private val runs = MutableStateFlow(emptyList<ActivitySummary>())
    private val settings = FakeSettings()

    private fun arrivals() = RunArrivals(object : ActivityRepository by FakeActivities() { override fun observe(sport: Sport?) = runs }, settings, clock)

    private fun watchRun(id: String, start: String) = aRun(id, start).copy(source = ActivitySource.GARMIN)

    @Test
    fun a_run_from_the_watch_is_greeted_once_and_counted_until_the_feed_is_opened() = runTest {
        runs.value = listOf(watchRun("before", "2026-12-24T08:00:00Z"))
        val a = arrivals()
        assertEquals(emptyList(), a.toGreet.first(), "was there before the first look")
        now += 3.hours
        runs.value = listOf(watchRun("new", "2026-12-24T13:30:00.123456Z"), aRun("phone", "2026-12-24T13:00:00Z").copy(source = ActivitySource.FIT_UPLOAD)) + runs.value
        assertEquals(listOf("new"), a.toGreet.first().map { it.id }, "what this app recorded was seen already")
        a.greeted(a.toGreet.first())
        assertEquals(emptyList(), a.toGreet.first())
        assertEquals(emptyList(), arrivals().toGreet.first(), "nor after a restart")
        assertEquals(1, a.newInFeed.first().size)
        a.seenInFeed(a.newInFeed.first())
        assertEquals(0, a.newInFeed.first().size)
    }

    @Test
    fun what_comes_in_days_late_or_was_taken_out_of_the_feed_is_no_news() = runTest {
        val a = arrivals()
        runs.value = listOf(watchRun("late", "2026-12-24T13:00:00Z"))
        now += 72.hours
        assertEquals(emptyList(), a.toGreet.first())
        runs.value = listOf(watchRun("hidden", "2026-12-27T10:00:00Z").copy(hidden = true))
        assertEquals(emptyList(), a.toGreet.first())
    }

    @Test
    fun a_notification_opens_its_page_and_nothing_else_does() {
        for (page in listOf(AppPage(AppPage.Kind.RUN, "0b9d-1"), AppPage(AppPage.Kind.WEEK, "2026-12-21"), AppPage(AppPage.Kind.FRIENDS))) assertEquals(page, AppPage.of(page.url))
        for (url in listOf("fitplatform://open/run", "fitplatform://open/run/a%2Fb", "fitplatform://open/run/a/b", "fitplatform://open/week/monday", "fitplatform://open/friends/x", "fitplatform://open/admin", "https://open/run/a")) assertNull(AppPage.of(url), url)
    }

    @Test
    fun home_tells_one_thing_at_a_time() {
        assertEquals(Latest.WEEK_OVER, Latest.of(Latest.TROPHIES, null, Latest.WEEK_OVER))
        assertNull(Latest.of(null, null))
    }

    private class FakeSettings : ReminderSettings {
        override fun read() = MorningReminder()
        override fun save(reminder: MorningReminder) = Unit
        private var greeted: Instant? = null
        private var feed: Instant? = null
        override fun arrivalsGreeted() = greeted
        // As the phone keeps it.
        override fun greetArrivals(upTo: Instant?) { greeted = upTo?.let { Instant.fromEpochMilliseconds(it.toEpochMilliseconds()) } }
        override fun arrivalsInFeed() = feed
        override fun seeArrivalsInFeed(upTo: Instant?) { feed = upTo }
    }
}
