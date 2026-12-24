package io.fitplatform.shared

import io.fitplatform.contracts.api.streets.LooseStreetDto
import io.fitplatform.contracts.api.streets.StreetsStatus
import io.fitplatform.contracts.api.streets.TerritoryDto
import io.fitplatform.contracts.api.streets.TownStreetsDto
import io.fitplatform.domain.StreetsRepository
import io.fitplatform.domain.Volume
import io.fitplatform.shared.widget.TodayCard
import io.fitplatform.shared.widget.TodayWidget
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone

class TodayWidgetTest {
    private val monday = LocalDate(2026, 12, 14)
    private val tuesday = LocalDate(2026, 12, 15)

    /** Tuesday 15 December, 11:00 in Belgrade. */
    private val clock = object : Clock { override fun now() = Instant.parse("2026-12-15T10:00:00Z") }

    private class Town(private val at: Instant?, private vararg val loose: LooseStreetDto) : StreetsRepository {
        override fun observe() = flowOf(TownStreetsDto(StreetsStatus.READY, territory = TerritoryDto(loose = loose.toList())))
        override suspend fun savedAt() = at
        override suspend fun refresh(left: Boolean) = error("the widget asks no one")
        override suspend fun routes(meters: Int, loose: Boolean) = error("unused")
        override suspend fun share(on: Boolean) = error("unused")
    }

    private fun loose(name: String, daysLeft: Int, threat: String? = null) = LooseStreetDto(name, daysLeft, threat, 42.0, 21.0)

    @Test
    fun theStreetThatGoesFirstHasItsSignAndOneThatIsGoneHasNone() = runTest {
        val streets = arrayOf(loose("Mill Lane", 1), loose("Park Road", 2), loose("High Street", 20, "Ana"))
        assertEquals("Mill Lane", card(FakeTraining(), Town(Instant.parse("2026-12-15T06:00:00Z"), *streets)).sign)
        assertEquals("Mill Lane", card(FakeTraining(), Town(Instant.parse("2026-12-14T06:00:00Z"), *streets)).sign, "its last day")
        assertEquals("Park Road", card(FakeTraining(), Town(Instant.parse("2026-12-13T06:00:00Z"), *streets)).sign, "Mill Lane went last night")
        assertNull(card(FakeTraining(), Town(null, *streets)).sign, "nobody knows how old it is")
        assertNull(card(FakeTraining(), Town(Instant.parse("2026-12-15T06:00:00Z"))).sign)
        assertNull(card(FakeTraining()).sign)
    }

    private suspend fun card(training: FakeTraining, town: StreetsRepository? = null): TodayCard =
        TodayWidget(training, streets = town, clock = clock, zone = { TimeZone.of("Europe/Belgrade") }, words = { it.english() }).card()

    @Test
    fun todaysWorkoutLargeThenTheWeekAgainstItsPlan() = runTest {
        val training = FakeTraining().apply {
            saved[monday] = week(monday, workout("a", tuesday), workout("b", LocalDate(2026, 12, 17)))
                .copy(planned = Volume(9000, 30_000, true), actual = Volume(3600, 12_000, true))
        }
        val c = card(training)
        assertEquals("Today", c.heading)
        assertEquals("Easy run" to "5.4 km, about 30 min", c.title to c.line, "the words of the Today screen")
        assertEquals("12 km" to "11 to go", c.week to c.weekNote, "two runs of 5.4 km still to do")
        assertEquals(0.4f, c.progress)
    }

    @Test
    fun aRestDaySaysWhatIsNext() = runTest {
        val training = FakeTraining().apply {
            val w = week(monday, workout("b", LocalDate(2026, 12, 17)))
            saved[monday] = w.copy(days = w.days.map { if (it.date == tuesday) it.copy(restDay = true) else it })
        }
        val c = card(training)
        assertEquals("Rest day", c.title)
        assertTrue(c.line!!.startsWith("Next: ") && c.line.endsWith("Easy run, 5.4 km"), c.line)
        assertNull(c.progress, "no distance planned")
    }

    @Test
    fun aRunTodayWithoutAWorkoutIsTheDay() = runTest {
        val training = FakeTraining().apply {
            val w = week(monday)
            saved[monday] = w.copy(days = w.days.map { if (it.date == tuesday) it.copy(activities = listOf(aRun("r1", "2026-12-15T06:30:00Z"))) else it })
        }
        assertEquals("Run r1", card(training).title)
    }

    @Test
    fun nothingSavedSaysToOpenTheApp() = runTest {
        val c = card(FakeTraining())
        assertEquals("Not saved yet" to "Open FitPlatform once.", c.title to c.line)
        assertNull(c.week)
        assertNull(c.progress)
    }
}
