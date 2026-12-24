package io.fitplatform.shared

import io.fitplatform.contracts.api.plan.ScheduledWorkoutStatus
import io.fitplatform.contracts.workout.StepDuration
import io.fitplatform.contracts.workout.StepIntent
import io.fitplatform.contracts.workout.StepTarget
import io.fitplatform.contracts.workout.WorkoutStep
import io.fitplatform.domain.Forecast
import io.fitplatform.domain.HourWeather
import io.fitplatform.domain.MorningReminder
import io.fitplatform.domain.NoteStyle
import io.fitplatform.domain.Place
import io.fitplatform.domain.ReminderSettings
import io.fitplatform.domain.RunNewsSettings
import io.fitplatform.domain.SkySettings
import io.fitplatform.domain.Weather
import io.fitplatform.domain.WeatherKind
import io.fitplatform.shared.reminders.MorningReminders
import io.fitplatform.shared.reminders.Notifier
import io.fitplatform.shared.reminders.Nudge
import io.fitplatform.shared.reminders.clockText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone

class MorningRemindersTest {
    private class Saved(var r: MorningReminder) : ReminderSettings {
        override fun read() = r
        override fun save(reminder: MorningReminder) { r = reminder }
        var news = RunNewsSettings()
        override fun readNews() = news
        var ends: Instant? = null
        override fun trialEnds() = ends
        var locked = false
        override fun plusLocked() = locked
    }

    private class Phone : Notifier {
        var scheduled: List<Nudge>? = null
        override fun replace(nudges: List<Nudge>) { scheduled = nudges }
        override fun show(nudge: Nudge) = error("no notes here")
    }

    private val zone = TimeZone.of("Europe/Belgrade")
    private val monday = LocalDate(2026, 12, 14)

    /** Tuesday 15 December, 08:30 in Belgrade: today's 07:00 has passed. */
    private fun at(time: String) = object : Clock { override fun now() = Instant.parse(time) }

    private fun reminders(training: FakeTraining, settings: ReminderSettings, phone: Phone, now: String = "2026-12-15T07:30:00Z") =
        MorningReminders(training, settings, phone, clock = at(now), zone = { zone }, words = { it.english() })

    private fun training() = FakeTraining().apply {
        val tue = workout("a", LocalDate(2026, 12, 15))
        val zone2 = workout("z", LocalDate(2026, 12, 16)).let { w ->
            w.copy(definition = w.definition.copy(name = "Easy", steps = listOf(WorkoutStep.Single(StepIntent.ACTIVE, StepDuration.Time(1800), StepTarget.HeartRateZone(2)))))
        }
        val thu = workout("b", LocalDate(2026, 12, 17))
        val fri = workout("c", LocalDate(2026, 12, 18), status = ScheduledWorkoutStatus.SKIPPED)
        val mon = workout("d", LocalDate(2026, 12, 21))
        val nextTue = workout("e", LocalDate(2026, 12, 22))
        saved[monday] = week(monday, tue, zone2, thu, fri)
        saved[LocalDate(2026, 12, 21)] = week(LocalDate(2026, 12, 21), mon, nextTue)
    }

    @Test
    fun onlyDaysWithAWorkoutStillToDoAndOnlyTheWeekAhead() = runTest {
        val phone = Phone()
        reminders(training(), Saved(MorningReminder(on = true, minuteOfDay = 7 * 60)), phone).refresh()
        // Today's 07:00 is gone, Friday's was skipped, next Tuesday is past the week.
        assertEquals(
            listOf(
                "2026-12-16T06:00:00Z Today: Easy / Zone 2, about 30 min",
                "2026-12-17T06:00:00Z Today: Easy run / 5.4 km, about 30 min", "2026-12-21T06:00:00Z Today: Easy run / 5.4 km, about 30 min"),
            phone.scheduled!!.map { "${it.at} ${it.title} / ${it.text}" },
        )
    }

    @Test
    fun theSeasonsEndIsToldOnTheFirstMorningOfTheNext() = runTest {
        val phone = Phone()
        val settings = Saved(MorningReminder(on = false)).apply { news = RunNewsSettings(rival = true) }
        val runs = FakeActivities(aRun("r", "2026-12-20T07:00:00Z"))
        suspend fun plannedAt(now: String) = MorningReminders(FakeTraining(), settings, phone, activities = runs, clock = at(now), zone = { zone }, words = { it.english() }).refresh()
            .let { phone.scheduled!!.map { n -> "${n.at} ${n.title} / ${n.text}" } }
        val told = listOf("2027-01-01T09:00:00Z The season is over / You finished as Bronze III.")
        assertEquals(emptyList(), plannedAt("2026-12-20T07:30:00Z"))
        assertEquals(told, plannedAt("2026-12-29T07:30:00Z"))
        assertEquals(told, plannedAt("2027-01-01T06:00:00Z"), "still there on the morning itself")
        assertEquals(emptyList(), plannedAt("2027-01-01T10:00:00Z"))
        settings.locked = true
        assertEquals(emptyList(), plannedAt("2026-12-29T07:30:00Z"), "ranks are part of Plus")
        settings.locked = false
        settings.news = RunNewsSettings()
        assertEquals(emptyList(), plannedAt("2026-12-29T07:30:00Z"), "nobody who turned everything off is told")
    }

    @Test
    fun aTrialIsToldTwoDaysBeforeItEndsWhateverElseIsOff() = runTest {
        val phone = Phone()
        val settings = Saved(MorningReminder(on = false)).apply { news = RunNewsSettings(weekly = false, skipped = false); ends = Instant.parse("2026-12-20T18:00:00Z") }
        reminders(training(), settings, phone).refresh()
        assertEquals(listOf("2026-12-18T09:00:00Z Your free trial ends 20 Dec"), phone.scheduled!!.map { "${it.at} ${it.title}" })
        reminders(training(), settings, phone, now = "2026-12-18T10:00:00Z").refresh()
        assertEquals(emptyList(), phone.scheduled)
    }

    @Test
    fun theBestTimeIsToldWhileAForecastKnowsTheDay() = runTest {
        val place = Place.around(44.8, 20.5)
        // Rain in Belgrade all Wednesday but for the hour from 14:00, which is 13:00 UTC.
        val from = Instant.parse("2026-12-16T00:00:00Z")
        val hours = (0 until 24).map { HourWeather(from + it.hours, WeatherKind.RAIN, 8.0, 7.0, if (it == 13) 0.0 else 1.0, 10.0) }
        val sky = object : SkySettings {
            override var living = true
            override var place: Place? = place
            override var weather: Weather? = null
            override var forecast: Forecast? = Forecast(place, Instant.parse("2026-12-15T07:00:00Z"), hours)
        }
        val phone = Phone()
        val settings = Saved(MorningReminder(on = true, minuteOfDay = 7 * 60))
        MorningReminders(training(), settings, phone, sky = sky, clock = at("2026-12-15T07:30:00Z"), zone = { zone }, words = { it.english() }).refresh()
        assertEquals("Zone 2, about 30 min. Best at 14:00: Dry, 8°, daylight.", phone.scheduled!!.first().text)
        assertEquals("5.4 km, about 30 min", phone.scheduled!![1].text, "no forecast that far")
    }

    @Test
    fun aSkippedRunIsNudgedInTheEveningAndAfterQuietDays() = runTest {
        val settings = Saved(MorningReminder(on = false)).apply { news = RunNewsSettings(skipped = true) }
        suspend fun nudges(run: String, style: NoteStyle = NoteStyle.PLAIN): List<String> {
            val phone = Phone()
            settings.news = settings.news.copy(style = style)
            MorningReminders(training(), settings, phone, activities = FakeActivities(aRun("r", run)), clock = at("2026-12-15T07:30:00Z"), zone = { zone }, words = { it.english() }).refresh()
            return phone.scheduled!!.map { "${it.at} ${it.title} / ${it.text}" }
        }
        val still = "There's still time."
        val going = "A short one is enough to get going again."
        assertEquals(
            listOf(
                "2026-12-15T18:00:00Z Still on today: Easy run / $still", "2026-12-16T18:00:00Z Still on today: Easy / $still",
                "2026-12-17T18:00:00Z 4 days without a run / $going", "2026-12-21T18:00:00Z 8 days without a run / $going", "2026-12-28T18:00:00Z 15 days without a run / $going",
            ),
            nudges("2026-12-13T08:00:00Z"),
        )
        assertEquals("2026-12-16T18:00:00Z Still on today: Easy / $still", nudges("2026-12-15T06:00:00Z").first(), "today's is run")
        assertNotEquals(nudges("2026-12-13T08:00:00Z", NoteStyle.FUNNY), nudges("2026-12-13T08:00:00Z", NoteStyle.ROAST))
    }

    @Test
    fun offOrNothingSavedClearsWhatWasScheduled() = runTest {
        val phone = Phone().apply { scheduled = listOf(Nudge(1, Instant.parse("2026-12-16T06:00:00Z"), "x", "y")) }
        reminders(training(), Saved(MorningReminder(on = false)), phone).refresh()
        assertEquals(emptyList(), phone.scheduled)
        phone.scheduled = null
        reminders(FakeTraining(), Saved(MorningReminder(on = true)), phone).refresh()
        assertEquals(emptyList(), phone.scheduled, "no calendar on the phone: nothing to remind of")
    }

    @Test
    fun theTimeIsTheOnePickedOnThePhonesClock() = runTest {
        val phone = Phone()
        reminders(training(), Saved(MorningReminder(on = true, minuteOfDay = 5 * 60 + 45)), phone, now = "2026-12-15T04:00:00Z").refresh()
        assertEquals(Instant.parse("2026-12-15T04:45:00Z"), phone.scheduled!!.first().at, "05:45 in Belgrade, still to come")
        assertEquals(listOf("07:00", "05:45", "23:55"), listOf(7 * 60, 5 * 60 + 45, 23 * 60 + 55).map(::clockText))
    }
}
