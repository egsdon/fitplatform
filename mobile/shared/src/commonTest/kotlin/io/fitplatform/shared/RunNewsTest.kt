package io.fitplatform.shared

import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.domain.ActivityDetailBundle
import io.fitplatform.domain.ActivityRepository
import io.fitplatform.domain.ActivitySummary
import io.fitplatform.domain.ImportSummary
import io.fitplatform.domain.MorningReminder
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.ReminderSettings
import io.fitplatform.domain.RunNewsSettings
import io.fitplatform.shared.reminders.BackgroundCheck
import io.fitplatform.shared.reminders.MorningReminders
import io.fitplatform.shared.reminders.NewsWords
import io.fitplatform.shared.reminders.Notifier
import io.fitplatform.shared.reminders.Nudge
import io.fitplatform.shared.reminders.RunNews
import io.fitplatform.shared.trophies.TrophyKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone

class RunNewsTest {
    private class Saved(var news: RunNewsSettings = RunNewsSettings(afterRun = true, weekly = true), var seen: Instant? = null) : ReminderSettings {
        var reminder = MorningReminder()
        override fun read() = reminder
        override fun save(reminder: MorningReminder) { this.reminder = reminder }
        override fun readNews() = news
        override fun saveNews(news: RunNewsSettings) { this.news = news }
        override fun seenUpTo() = seen
        override fun seen(upTo: Instant?) { seen = upTo }
    }

    private class Phone : Notifier {
        val shown = mutableListOf<Nudge>()
        var scheduled: List<Nudge>? = null
        override fun replace(nudges: List<Nudge>) { scheduled = nudges }
        override fun show(nudge: Nudge) { shown += nudge }
    }

    private class Runs(vararg runs: ActivitySummary) : ActivityRepository {
        val cache = MutableStateFlow(runs.toList())
        var syncs = 0
        var onSync: () -> Int = { 0 }
        override fun observe(sport: Sport?): Flow<List<ActivitySummary>> = cache.map { l -> l.filter { sport == null || it.sport == sport }.sortedByDescending { it.startAt } }
        override fun observeSports(): Flow<Set<Sport>> = cache.map { l -> l.map { it.sport }.toSet() }
        override suspend fun sync(): Outcome<Int> {
            syncs++
            return Outcome.Success(onSync())
        }
        override suspend fun fetchFromGarmin() = false
        override suspend fun import(fileName: String, bytes: ByteArray): Outcome<ImportSummary> = error("unused")
        override suspend fun cachedSummary(id: String) = cache.value.firstOrNull { it.id == id }
        override suspend fun cachedDetail(id: String): ActivityDetailBundle? = null
        override suspend fun refreshDetail(id: String): Outcome<ActivityDetailBundle> = error("unused")
    }

    private val zone = TimeZone.of("Europe/Belgrade")

    private fun at(time: String) = object : Clock { override fun now() = Instant.parse(time) }

    private fun run(id: String, start: String, km: Double, seconds: Double = 1850.0) =
        aRun(id, start).copy(distanceM = km * 1000, movingS = seconds, avgSpeedMps = km * 1000 / seconds)

    private fun news(runs: Runs, saved: Saved, phone: Phone, now: String = "2026-12-16T08:00:00Z") =
        RunNews(runs, saved, phone, clock = at(now), zone = { zone }, words = { it.english() })

    @Test
    fun theFirstLookTellsNothingAndOpeningTheAppMarksEverythingSeen() = runTest {
        val runs = Runs(run("a", "2026-12-14T06:00:00Z", 5.0))
        val saved = Saved()
        val phone = Phone()
        news(runs, saved, phone).tell()
        assertEquals(emptyList(), phone.shown, "what was there before is old news")
        assertEquals(Instant.parse("2026-12-14T06:00:00Z"), saved.seen)

        runs.cache.value += run("b", "2026-12-16T06:00:00Z", 8.0)
        news(runs, saved, phone).seenInApp()
        news(runs, saved, phone).tell()
        assertEquals(emptyList(), phone.shown, "seen in the app: no note")
    }

    @Test
    fun aNewRunGetsOneNoteWithItsNumbers() = runTest {
        // Longer runs before it: this one earns no trophy.
        val runs = Runs(run("a", "2026-12-01T06:00:00Z", 12.0), run("b", "2026-12-05T06:00:00Z", 12.0))
        val saved = Saved(seen = Instant.parse("2026-12-05T06:00:00Z"))
        val phone = Phone()
        runs.cache.value += run("c", "2026-12-16T06:00:00Z", 10.2, seconds = 3130.0)
        news(runs, saved, phone).tell()
        assertEquals(listOf("Run c / 10.2 km · 52:10 · 5:07 /km"), phone.shown.map { "${it.title} / ${it.text}" })
        news(runs, saved, phone).tell()
        assertEquals(1, phone.shown.size, "told once")

        saved.news = saved.news.copy(afterRun = false)
        runs.cache.value += run("d", "2026-12-16T07:00:00Z", 4.0)
        news(runs, saved, phone).tell()
        assertEquals(1, phone.shown.size, "off: no note")
        assertEquals(Instant.parse("2026-12-16T07:00:00Z"), saved.seen, "but seen: no note when turned on again")
    }

    @Test
    fun anOldRunThatCameInLateOrAnotherSportGetsNoNote() = runTest {
        val runs = Runs(run("a", "2026-12-01T06:00:00Z", 5.6))
        val saved = Saved(seen = Instant.parse("2026-12-01T06:00:00Z"))
        val phone = Phone()
        runs.cache.value += run("late", "2026-12-12T06:00:00Z", 10.0)
        runs.cache.value += aRun("ride", "2026-12-16T06:00:00Z", Sport.CYCLING)
        news(runs, saved, phone).tell()
        assertEquals(emptyList(), phone.shown)
        assertEquals(Instant.parse("2026-12-16T06:00:00Z"), saved.seen)
    }

    @Test
    fun aRunThatEarnsATrophySaysSo() = runTest {
        val runs = Runs(run("a", "2026-12-01T06:00:00Z", 5.6), run("b", "2026-12-05T06:00:00Z", 5.6))
        val saved = Saved(seen = Instant.parse("2026-12-05T06:00:00Z"))
        val phone = Phone()
        runs.cache.value += run("c", "2026-12-16T06:00:00Z", 10.2, seconds = 3130.0)
        news(runs, saved, phone).tell()
        assertEquals(listOf("Trophy: 10K / 10.2 km · 52:10 · 5:07 /km"), phone.shown.map { "${it.title} / ${it.text}" })
    }

    @Test
    fun theTitleSaysWhatIsTrue() {
        val now = "2026-12-16T06:00:00Z"
        val year = listOf(run("a", "2026-03-01T06:00:00Z", 5.6), run("b", "2026-06-01T06:00:00Z", 5.6), run("c", "2026-09-01T06:00:00Z", 5.6))
        val lastYear = run("old", "2025-10-01T06:00:00Z", 30.0)
        fun title(run: ActivitySummary, earlier: List<ActivitySummary>, done: String? = null, units: UnitSystem = UnitSystem.METRIC) =
            NewsWords.special(run, earlier, done, zone, units)?.english() ?: run.name

        assertEquals("Longest run this year", title(run("x", now, 12.0), year + lastYear), "last year's 30 km doesn't count")
        assertEquals("Run x", title(run("x", now, 12.0), year.take(2)), "too few runs this year to say")
        assertEquals("100 km this year", title(run("x", now, 6.0), listOf(run("a", "2026-03-01T06:00:00Z", 95.0))))
        assertEquals("1\u202F000 km this year", title(run("x", now, 5.0), listOf(run("a", "2026-03-01T06:00:00Z", 998.0))))
        assertEquals("100 mi this year", title(run("x", now, 5.0), listOf(run("a", "2026-03-01T06:00:00Z", 98 * 1.609344)), units = UnitSystem.IMPERIAL))
        assertEquals("Tempo run: done", title(run("x", now, 5.0), year, done = "Tempo run"))
        assertEquals("Run x", title(run("x", now, 5.0), year))
        assertEquals("Trophy: Half marathon", NewsWords.special(run("x", now, 21.2), year, "Tempo run", zone, UnitSystem.METRIC, TrophyKind.HALF)!!.english(), "a trophy first")
        assertEquals("Your best on this route", NewsWords.special(run("x", now, 5.0), year, "Tempo run", zone, UnitSystem.METRIC, routeBest = true)!!.english(), "ahead of the plan")
        assertEquals("Longest run this year", NewsWords.special(run("x", now, 12.0), year, null, zone, UnitSystem.METRIC, routeBest = true)!!.english())
        assertEquals("Trophy: 100 mi month", NewsWords.special(run("x", now, 5.0), year, null, zone, UnitSystem.IMPERIAL, TrophyKind.MONTH_100)!!.english())
    }

    private val weeks = listOf(
        run("m1", "2026-12-14T06:00:00Z", 5.0, 1500.0), run("m2", "2026-12-16T06:00:00Z", 5.2, 1800.0), run("m3", "2026-12-19T08:00:00Z", 5.0, 2100.0),
        run("w2", "2026-12-09T06:00:00Z", 6.0), run("w3", "2026-12-01T06:00:00Z", 6.0),
        // A week without a run before these: the weeks in a row stop there.
        run("w5", "2026-11-17T06:00:00Z", 6.0),
    )

    @Test
    fun mondaysRecapSaysLastWeekAndTheWeeksInARow() {
        val sunday = NewsWords.recap(weeks, Instant.parse("2026-12-20T18:00:00Z"), zone, UnitSystem.METRIC)!!
        assertEquals(LocalDate(2026, 12, 21), sunday.monday)
        assertEquals(Instant.parse("2026-12-21T08:00:00Z"), sunday.at, "09:00 in Belgrade")
        assertEquals("Last week: 15.2 km", sunday.title.english())
        assertEquals("3 runs · 1 h 30 min · 3 weeks in a row", sunday.text.english())

        val mondayEarly = NewsWords.recap(weeks, Instant.parse("2026-12-21T07:00:00Z"), zone, UnitSystem.METRIC)!!
        assertEquals(Instant.parse("2026-12-21T08:00:00Z"), mondayEarly.at, "before 09:00 on Monday: today's")
        assertNull(NewsWords.recap(weeks, Instant.parse("2026-12-21T09:00:00Z"), zone, UnitSystem.METRIC), "next Monday's: a week with no run yet says nothing")
        val one = NewsWords.recap(weeks.filter { it.id == "w5" }, Instant.parse("2026-11-22T10:00:00Z"), zone, UnitSystem.METRIC)!!
        assertEquals("1 run · 31 min", one.text.english(), "one week: no weeks in a row")
    }

    @Test
    fun theRecapIsScheduledWithTheRunDaysAndOnlyWhenOn() = runTest {
        val phone = Phone()
        val saved = Saved()
        val reminders = MorningReminders(FakeTraining(), saved, phone, activities = Runs(*weeks.toTypedArray()), clock = at("2026-12-20T18:00:00Z"), zone = { zone }, words = { it.english() })
        reminders.refresh()
        assertEquals(listOf("2026-12-21T08:00:00Z Last week: 15.2 km"), phone.scheduled!!.map { "${it.at} ${it.title}" })
        saved.news = saved.news.copy(weekly = false)
        reminders.refresh()
        assertEquals(emptyList(), phone.scheduled)
    }

    @Test
    fun theBackgroundCheckPullsRunsSetsRemindersAndTells() = runTest {
        var signedIn = false
        val runs = Runs(run("a", "2026-12-14T06:00:00Z", 5.0))
        val saved = Saved(seen = Instant.parse("2026-12-14T06:00:00Z"))
        val phone = Phone()
        val training = FakeTraining()
        val clock = at("2026-12-16T08:00:00Z")
        val check = BackgroundCheck(
            { signedIn }, runs, training,
            MorningReminders(training, saved, phone, activities = runs, clock = clock, zone = { zone }, words = { it.english() }),
            RunNews(runs, saved, phone, clock = clock, zone = { zone }, words = { it.english() }),
            clock = clock, zone = { zone },
        )
        assertFalse(check.run(), "signed out: nothing")
        assertEquals(0, runs.syncs)

        signedIn = true
        runs.onSync = { runs.cache.value += run("b", "2026-12-16T06:30:00Z", 8.0); 1 }
        assertTrue(check.run())
        assertEquals(listOf(LocalDate(2026, 12, 14) to LocalDate(2026, 12, 27)), training.fetches, "this fortnight, as Today")
        assertEquals(listOf("Run b"), phone.shown.map { it.title })
        assertEquals(listOf("2026-12-21T08:00:00Z"), phone.scheduled!!.map { it.at.toString() }, "the recap, with the new run in it")
    }
}
