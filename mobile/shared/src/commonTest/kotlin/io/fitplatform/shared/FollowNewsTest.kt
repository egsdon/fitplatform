package io.fitplatform.shared

import io.fitplatform.contracts.api.friends.PeopleDto
import io.fitplatform.contracts.api.friends.PersonRowDto
import io.fitplatform.contracts.api.friends.PrivacyDto
import io.fitplatform.domain.MorningReminder
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.PeopleRepository
import io.fitplatform.domain.ReminderSettings
import io.fitplatform.domain.RunNewsSettings
import io.fitplatform.shared.reminders.FollowNews
import io.fitplatform.shared.reminders.Notifier
import io.fitplatform.shared.reminders.Nudge
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.TimeZone

class FollowNewsTest {
    private var on = true
    private var told = emptySet<String>()
    private var now = Instant.parse("2026-12-23T12:00:00Z")
    private var asking = listOf<PersonRowDto>()
    private var following = listOf<PersonRowDto>()
    private val shown = mutableListOf<String>()

    private val news = FollowNews(
        object : PeopleRepository {
            override suspend fun requests() = Outcome.Success(PeopleDto(asking, following))
            override suspend fun find(name: String) = error("unused")
            override suspend fun answer(id: String, yes: Boolean) = error("unused")
            override suspend fun person(id: String) = error("unused")
            override suspend fun follow(id: String) = error("unused")
            override suspend fun unfollow(id: String) = error("unused")
            override suspend fun removeFollower(id: String) = error("unused")
            override suspend fun followers(id: String) = error("unused")
            override suspend fun following(id: String) = error("unused")
            override suspend fun privacy() = error("unused")
            override suspend fun changePrivacy(privacy: PrivacyDto) = error("unused")
        },
        object : ReminderSettings {
            override fun read() = MorningReminder()
            override fun save(reminder: MorningReminder) = Unit
            override fun readNews() = RunNewsSettings(follows = on)
            override fun followsTold() = told
            override fun tellFollows(told: Set<String>) { this@FollowNewsTest.told = told }
        },
        object : Notifier {
            override fun replace(nudges: List<Nudge>) = Unit
            override fun show(nudge: Nudge) { shown += nudge.title }
        },
        clock = object : Clock { override fun now() = this@FollowNewsTest.now }, zone = { TimeZone.UTC }, words = { it.english() },
    )

    @Test
    fun eachOneWhoAsksIsToldOnce() = runTest {
        asking = listOf(PersonRowDto("a", "Ana"))
        repeat(2) { news.tell() }
        assertEquals(listOf("Ana wants to follow you"), shown)
        asking = asking + PersonRowDto("b", "Ben") + PersonRowDto("c", "Cleo")
        news.tell()
        assertEquals("Ben and 1 more want to follow you", shown.last())
        // Taken back and asked again is new.
        asking = emptyList()
        news.tell()
        asking = listOf(PersonRowDto("a", "Ana"))
        news.tell()
        assertEquals(3, shown.size)
    }

    @Test
    fun whoeverFollowsAtOnceIsToldToo() = runTest {
        asking = listOf(PersonRowDto("a", "Ana"))
        news.tell()
        asking = emptyList()
        following = listOf(PersonRowDto("a", "Ana"))
        repeat(2) { news.tell() }
        assertEquals(listOf("Ana wants to follow you", "Ana follows you now"), shown)
    }

    @Test
    fun nothingAtNightOrWhenOffOrSeenInTheApp() = runTest {
        asking = listOf(PersonRowDto("a", "Ana"))
        now = Instant.parse("2026-12-23T02:00:00Z")
        news.tell()
        now = Instant.parse("2026-12-23T12:00:00Z")
        on = false
        news.tell()
        on = true
        news.seenInApp(PeopleDto(asking))
        news.tell()
        assertEquals(emptyList(), shown)
    }
}
