package io.fitplatform.shared

import io.fitplatform.contracts.api.friends.FriendsDto
import io.fitplatform.contracts.api.friends.RivalDto
import io.fitplatform.domain.FriendsRepository
import io.fitplatform.domain.MorningReminder
import io.fitplatform.domain.NoteStyle
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.ReminderSettings
import io.fitplatform.domain.RunNewsSettings
import io.fitplatform.shared.reminders.Notifier
import io.fitplatform.shared.reminders.Nudge
import io.fitplatform.shared.reminders.RivalNews
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.TimeZone

class RivalNewsTest {
    private var news = RunNewsSettings(rival = true, style = NoteStyle.PLAIN)
    private var seen: String? = null
    private var now = Instant.parse("2026-12-23T12:00:00Z") // a Wednesday
    private var score: RivalDto? = null
    private var asked = 0
    private val shown = mutableListOf<Nudge>()

    private val rivals = RivalNews(
        object : FriendsRepository {
            override suspend fun get() = Outcome.Success(FriendsDto(rival = score)).also { asked++ }
            override suspend fun invite() = error("unused")
            override suspend fun add(code: String) = error("unused")
            override suspend fun remove(id: String) = error("unused")
            override suspend fun rival(id: String?) = error("unused")
            override suspend fun shareRuns(on: Boolean, racing: Boolean?) = error("unused")
            override suspend fun say(runId: String, text: String) = error("unused")
            override suspend fun unsay(commentId: String) = error("unused")
            override suspend fun ghost(runId: String) = error("unused")
            override suspend fun askBattle(crewId: String) = error("unused")
            override suspend fun answerBattle(id: String, yes: Boolean) = error("unused")
            override suspend fun cheer(runId: String, on: Boolean) = error("unused")
            override suspend fun startCrew(name: String) = error("unused")
            override suspend fun crew(id: String?) = error("unused")
        },
        object : ReminderSettings {
            override fun read() = MorningReminder()
            override fun save(reminder: MorningReminder) = Unit
            override fun readNews() = news
            override fun rivalSeen() = seen
            override fun seeRival(standing: String?) { seen = standing }
        },
        object : Notifier {
            override fun replace(nudges: List<Nudge>) = Unit
            override fun show(nudge: Nudge) { shown += nudge }
        },
        clock = object : Clock { override fun now() = this@RivalNewsTest.now },
        zone = { TimeZone.UTC },
        words = { it.english() },
    )

    private fun score(them: Int, you: Int, id: String = "ana") = RivalDto(id, "Ana", them, you, 0, 0)

    private suspend fun check(them: Int, you: Int): Int {
        score = score(them, you)
        rivals.tell()
        return shown.size
    }

    @Test
    fun beingPassedIsToldOnceEachTime() = runTest {
        assertEquals(0, check(50, 40), "a first look is not being passed")
        assertEquals(0, check(50, 50))
        assertEquals(1, check(142, 50))
        assertEquals("Ana passed you", shown.last().title)
        assertEquals("142 to 50 points.", shown.last().text)
        assertEquals(1, check(160, 50))
        assertEquals(1, check(160, 200))
        assertEquals(2, check(220, 200))
    }

    @Test
    fun whatTheAppShowedAndAnotherWeekOrRivalIsNotTold() = runTest {
        check(0, 0)
        rivals.seenInApp(score(30, 0))
        assertEquals(0, check(30, 0))
        // A new week starts level.
        now = Instant.parse("2026-12-28T12:00:00Z")
        assertEquals(0, check(0, 0))
        assertEquals(1, check(30, 0))
        assertEquals("Ana ran first this week", shown.last().title)
        rivals.seenInApp(score(0, 0, id = "ben"))
        assertEquals(1, check(40, 0))
        score = null
        rivals.tell()
        assertNull(seen)
    }

    @Test
    fun theNightWaitsForTheMorningAndOffAsksNothing() = runTest {
        check(10, 20)
        now = Instant.parse("2026-12-24T02:00:00Z")
        assertEquals(0, check(30, 20))
        now = Instant.parse("2026-12-24T07:05:00Z")
        assertEquals(1, check(30, 20))
        news = news.copy(rival = false)
        val before = asked
        rivals.tell()
        assertEquals(before, asked)
    }
}
