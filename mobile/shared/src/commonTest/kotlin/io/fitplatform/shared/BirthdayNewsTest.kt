package io.fitplatform.shared

import io.fitplatform.contracts.api.friends.FriendDto
import io.fitplatform.contracts.api.friends.FriendsDto
import io.fitplatform.contracts.rank.Birthday
import io.fitplatform.domain.FriendsRepository
import io.fitplatform.domain.MorningReminder
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.ReminderSettings
import io.fitplatform.domain.RunNewsSettings
import io.fitplatform.shared.reminders.BirthdayNews
import io.fitplatform.shared.reminders.Notifier
import io.fitplatform.shared.reminders.Nudge
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone

class BirthdayNewsTest {
    private var on = true
    private var told = emptySet<String>()
    private var now = Instant.parse("2026-12-23T12:00:00Z")
    private var friends = FriendsDto()
    private val shown = mutableListOf<String>()

    private val news = BirthdayNews(
        object : FriendsRepository {
            override suspend fun get() = Outcome.Success(friends)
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
            override fun readNews() = RunNewsSettings(birthdays = on)
            override fun birthdaysTold() = told
            override fun tellBirthdays(told: Set<String>) { this@BirthdayNewsTest.told = told }
        },
        object : Notifier {
            override fun replace(nudges: List<Nudge>) = Unit
            override fun show(nudge: Nudge) { shown += nudge.title }
        },
        clock = object : Clock { override fun now() = this@BirthdayNewsTest.now }, zone = { TimeZone.UTC }, words = { it.english() },
    )

    private fun ana(birthday: Boolean) = FriendDto("a", "Ana", 10, 5, birthday = birthday)

    @Test
    fun aBirthdayAndAWishAreToldOnceAndAgainNextYear() = runTest {
        friends = FriendsDto(runners = listOf(ana(true), FriendDto("me", "Me", 1, 1, you = true, birthday = true)))
        repeat(2) { news.tell() }
        assertEquals(listOf("It's Ana's birthday"), shown)
        friends = friends.copy(wishes = listOf("Ben"))
        news.tell()
        assertEquals("Ben wished you a happy birthday", shown.last())
        friends = FriendsDto(runners = listOf(ana(false)))
        news.tell()
        friends = FriendsDto(runners = listOf(ana(true)))
        news.tell()
        assertEquals(3, shown.size)
    }

    @Test
    fun nothingAtNightOrWhenOffOrSeenInTheApp() = runTest {
        friends = FriendsDto(runners = listOf(ana(true)))
        now = Instant.parse("2026-12-23T02:00:00Z")
        news.tell()
        now = Instant.parse("2026-12-23T12:00:00Z")
        on = false
        news.tell()
        on = true
        news.seenInApp(friends)
        news.tell()
        assertEquals(emptyList(), shown)
    }

    @Test
    fun aLeapDayIsTheDayBeforeMarchInOtherYears() {
        assertEquals(LocalDate(2027, 2, 28), Birthday.inYear(LocalDate(2000, 2, 29), 2027))
        assertEquals(LocalDate(2028, 2, 29), Birthday.inYear(LocalDate(2000, 2, 29), 2028))
    }
}
