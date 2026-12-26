package io.streethold.shared

import io.streethold.contracts.api.friends.NoticeDto
import io.streethold.contracts.api.friends.NoticeKind
import io.streethold.contracts.api.friends.NoticesDto
import io.streethold.contracts.api.friends.PeopleDto
import io.streethold.contracts.api.friends.PersonRowDto
import io.streethold.contracts.api.friends.PrivacyDto
import io.streethold.contracts.api.news.NewsDto
import io.streethold.domain.MorningReminder
import io.streethold.domain.NewsRepository
import io.streethold.domain.Outcome
import io.streethold.domain.PeopleRepository
import io.streethold.domain.ReminderSettings
import io.streethold.domain.RunNewsSettings
import io.streethold.shared.friends.NoticesViewModel
import io.streethold.shared.home.HomeNews
import io.streethold.shared.reminders.NoticeNews
import io.streethold.shared.reminders.Notifier
import io.streethold.shared.reminders.Nudge
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Clock
import kotlin.time.Duration.Companion.microseconds
import kotlin.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.TimeZone

@OptIn(ExperimentalCoroutinesApi::class)
class NoticesTest {
    private val dispatcher = StandardTestDispatcher()
    private var on = true
    private var told: Instant? = null
    private var now = Instant.parse("2026-12-23T12:00:00Z")
    private var notices = listOf<NoticeDto>()
    private var seen: Instant? = null
    private val shown = mutableListOf<Pair<String, String>>()

    private val repo = object : NewsRepository {
        override suspend fun get() = Outcome.Success(NewsDto(unread = notices.count { it.new }))
        override suspend fun notices() = Outcome.Success(NoticesDto(notices))
        override suspend fun noticesSeen(until: Instant): Outcome<Unit> {
            seen = until
            notices = notices.map { if (it.at <= until) it.copy(new = false) else it }
            return Outcome.Success(Unit)
        }
    }
    private val settings = object : ReminderSettings {
        override fun read() = MorningReminder()
        override fun save(reminder: MorningReminder) = Unit
        override fun readNews() = RunNewsSettings(follows = on)
        override fun noticesTold() = told
        override fun tellNotices(upTo: Instant?) { told = upTo }
    }
    private val people = object : PeopleRepository {
        override suspend fun requests() = error("unused")
        override suspend fun find(name: String) = error("unused")
        override suspend fun answer(id: String, yes: Boolean): Outcome<PeopleDto> {
            notices = notices.filterNot { it.kind == NoticeKind.ASK && it.person.id == id }
            return Outcome.Success(PeopleDto())
        }
        override suspend fun person(id: String) = error("unused")
        override suspend fun follow(id: String) = error("unused")
        override suspend fun unfollow(id: String) = error("unused")
        override suspend fun removeFollower(id: String) = error("unused")
        override suspend fun followers(id: String) = error("unused")
        override suspend fun following(id: String) = error("unused")
        override suspend fun privacy() = error("unused")
        override suspend fun changePrivacy(privacy: PrivacyDto) = error("unused")
    }
    private val news = NoticeNews(
        repo, settings,
        object : Notifier {
            override fun replace(nudges: List<Nudge>) = Unit
            override fun show(nudge: Nudge) { shown += nudge.title to nudge.text }
        },
        clock = object : Clock { override fun now() = this@NoticesTest.now }, zone = { TimeZone.UTC }, words = { it.english() },
    )

    /** The [n]th, each a millionth of a second after the one before. */
    private fun notice(n: Int, kind: NoticeKind, name: String, text: String? = null) =
        NoticeDto("$n", kind, PersonRowDto(name.lowercase(), name), Instant.parse("2026-12-23T11:00:00Z") + n.microseconds, run = "r", text = text, new = true)

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun eachOneIsToldOnce() = runTest(dispatcher) {
        notices = listOf(notice(1, NoticeKind.LIKE, "Ana"))
        repeat(2) { news.tell() }
        assertEquals(listOf("Ana liked your run" to ""), shown)
        notices = listOf(notice(3, NoticeKind.COMMENT, "Ben", "Well run"), notice(2, NoticeKind.ASK, "Cleo")) + notices
        repeat(2) { news.tell() }
        assertEquals("Ben commented on your run, and 1 more" to "Well run", shown.last())
        assertEquals(2, shown.size)
    }

    @Test
    fun nothingAtNightOrWhenOffOrSeenInTheApp() = runTest(dispatcher) {
        notices = listOf(notice(1, NoticeKind.FOLLOW, "Ana"))
        now = Instant.parse("2026-12-23T02:00:00Z")
        news.tell()
        now = Instant.parse("2026-12-23T12:00:00Z")
        on = false
        news.tell()
        on = true
        repo.noticesSeen(notices.first().at)
        news.tell()
        assertEquals(emptyList(), shown)
    }

    @Test
    fun openingTheListEmptiesTheBellAndKeepsWhatIsNewMarked() = runTest(dispatcher) {
        notices = listOf(notice(2, NoticeKind.ASK, "Ben"), notice(1, NoticeKind.LIKE, "Ana"))
        val home = HomeNews(repo, settings)
        home.look()
        assertEquals(2, home.unread.value)
        val vm = NoticesViewModel(repo, people, home)
        vm.refresh()
        runCurrent()
        assertEquals(0, home.unread.value)
        assertEquals(Instant.parse("2026-12-23T11:00:00Z") + 2.microseconds, seen)
        vm.answer("ben", true)
        runCurrent()
        assertEquals(listOf("1" to true), vm.state.value.notices!!.map { it.id to it.new })
        home.look()
        assertEquals(0, home.unread.value)
    }
}
