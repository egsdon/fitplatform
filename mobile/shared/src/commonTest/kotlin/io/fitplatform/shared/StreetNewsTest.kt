package io.fitplatform.shared

import io.fitplatform.contracts.api.streets.StreetToTakeDto
import io.fitplatform.contracts.api.streets.StreetsStatus
import io.fitplatform.contracts.api.streets.TerritoryDto
import io.fitplatform.contracts.api.streets.TownStreetsDto
import io.fitplatform.domain.MorningReminder
import io.fitplatform.domain.NoteStyle
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.ReminderSettings
import io.fitplatform.domain.RunNewsSettings
import io.fitplatform.domain.StreetsRepository
import io.fitplatform.shared.reminders.Notifier
import io.fitplatform.shared.reminders.Nudge
import io.fitplatform.shared.reminders.StreetNews
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.TimeZone

class StreetNewsTest {
    private var seen: String? = null
    private var now = Instant.parse("2026-12-23T08:00:00Z")
    private var territory = TerritoryDto()
    private var asked = 0
    private val shown = mutableListOf<Nudge>()

    private val news = StreetNews(
        object : StreetsRepository {
            override fun observe() = flowOf(null)
            override suspend fun refresh(left: Boolean) = Outcome.Success(TownStreetsDto(StreetsStatus.READY, territory = territory)).also { asked++ }
            override suspend fun routes(meters: Int, loose: Boolean) = error("unused")
            override suspend fun share(on: Boolean) = error("unused")
        },
        object : ReminderSettings {
            override fun read() = MorningReminder()
            override fun save(reminder: MorningReminder) = Unit
            override fun readNews() = RunNewsSettings(streets = true, style = NoteStyle.PLAIN)
            override fun streetsSeen() = seen
            override fun seeStreets(standing: String?) { seen = standing }
        },
        object : Notifier {
            override fun replace(nudges: List<Nudge>) = Unit
            override fun show(nudge: Nudge) { shown += nudge }
        },
        clock = object : Clock { override fun now() = this@StreetNewsTest.now },
        zone = { TimeZone.UTC },
        words = { it.english() },
    )

    private fun town(yours: List<String>, vararg taken: StreetToTakeDto) = TerritoryDto(sharing = true, names = yours, toTake = taken.toList())

    private suspend fun check(t: TerritoryDto, after: Int = 5): Int {
        now += after.hours
        territory = t
        news.tell()
        return shown.size
    }

    @Test
    fun a_street_taken_is_told_once_and_one_that_was_never_yours_is_not() = runTest {
        val high = StreetToTakeDto("High Street", "Ana", 2)
        val mill = StreetToTakeDto("Mill Lane", "Ben", 1)
        assertEquals(0, check(town(listOf("Mill Lane", "Park Road"), high), after = 0), "a first look")
        assertEquals(0, check(town(listOf("Park Road"), high, mill), after = 1))
        assertEquals(1, asked, "not asked again so soon")
        assertEquals(1, check(town(listOf("Park Road"), high, mill)))
        assertEquals("Ben took Mill Lane" to "1 run takes it back.", shown.last().let { it.title to it.text })
        assertEquals(1, check(town(listOf("Park Road"), high, mill), after = 4))
        // One that only faded has no one in it.
        assertEquals(1, check(town(emptyList(), high, mill), after = 14))
    }

    @Test
    fun several_are_told_together_and_without_playing_nothing_is_kept() = runTest {
        news.seenInApp(town(listOf("A", "B")))
        assertEquals(1, check(town(emptyList(), StreetToTakeDto("A", "Ana", 1), StreetToTakeDto("B", "Ben", 3))))
        assertEquals("2 of your streets were taken" to "A, B.", shown.last().let { it.title to it.text })
        check(TerritoryDto(), after = 6)
        assertNull(seen)
    }
}
