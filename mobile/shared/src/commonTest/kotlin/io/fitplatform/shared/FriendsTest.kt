package io.fitplatform.shared

import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.friends.CrewDto
import io.fitplatform.contracts.api.friends.FriendDto
import io.fitplatform.contracts.api.friends.FriendRunDto
import io.fitplatform.contracts.api.friends.FriendsDto
import io.fitplatform.contracts.api.friends.GhostDto
import io.fitplatform.contracts.api.friends.InviteDto
import io.fitplatform.contracts.api.streets.StreetRunDto
import io.fitplatform.contracts.api.streets.StreetsStatus
import io.fitplatform.contracts.api.streets.TerritoryDto
import io.fitplatform.contracts.api.streets.TerritoryNewsDto
import io.fitplatform.contracts.api.streets.TownStreetsDto
import io.fitplatform.contracts.api.streets.WonAreaDto
import io.fitplatform.domain.ActivitySummary
import io.fitplatform.domain.AppError
import io.fitplatform.domain.FriendsRepository
import io.fitplatform.domain.MorningReminder
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.ReminderSettings
import io.fitplatform.shared.activities.Feed
import io.fitplatform.shared.activities.Won
import io.fitplatform.shared.auth.WelcomeBook
import io.fitplatform.shared.auth.WelcomeChoice
import io.fitplatform.shared.friends.FriendsViewModel
import io.fitplatform.shared.friends.placeOf
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone

@OptIn(ExperimentalCoroutinesApi::class)
class FriendsTest {
    @BeforeTest
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private val you = FriendDto("1", "You", 900, 40, you = true)
    private val ana = FriendDto("2", "Ana", 500, 60)
    private val ben = FriendDto("3", "Ben", 100, 40)

    private inner class Fake : FriendsRepository {
        var added: Outcome<FriendsDto> = Outcome.Success(FriendsDto(listOf(ana, you), opensAccounts = false))
        override suspend fun get() = Outcome.Success(FriendsDto(listOf(you), opensAccounts = false))
        override suspend fun invite(): Outcome<InviteDto> = Outcome.Failure(AppError.Network)
        override suspend fun add(code: String) = added
        override suspend fun remove(id: String) = get()
        override suspend fun shareRuns(on: Boolean, racing: Boolean?) = get()
        override suspend fun say(runId: String, text: String): Outcome<FriendsDto> =
            if (text == "Nice one") get() else Outcome.Failure(AppError.Validation(mapOf("text" to "Write a few words")))
        override suspend fun unsay(commentId: String) = get()
        override suspend fun ghost(runId: String): Outcome<GhostDto> = Outcome.Failure(AppError.Network)
        override suspend fun cheer(runId: String, on: Boolean) = get()
        override suspend fun crew(id: String?) = get()
        override suspend fun startCrew(name: String): Outcome<FriendsDto> =
            if (name == "Night owls") Outcome.Success(FriendsDto(listOf(you), crew = CrewDto("c", name, 5_000.0, 0.0, emptyList())))
            else Outcome.Failure(AppError.Validation(mapOf("name" to "Give it a name")))
    }

    @Test
    fun theSamePointsShareAPlace() {
        val all = listOf(ana, you, ben)
        assertEquals(listOf(1, 2, 2), all.map { placeOf(it, all) })
    }

    @Test
    fun anInviteThatFailsStaysInItsSheetWithTheReason() = runTest {
        val repo = Fake()
        val vm = FriendsViewModel(repo)
        vm.refresh()
        vm.invited("ABCDEFGH")
        repo.added = Outcome.Failure(AppError.Validation(mapOf("code" to "This invite no longer works")))
        vm.add()
        assertEquals("ABCDEFGH", vm.state.value.invited)
        assertEquals("This invite no longer works", vm.state.value.invitedError)
        repo.added = Outcome.Success(FriendsDto(listOf(ana, you), opensAccounts = false))
        vm.add()
        assertNull(vm.state.value.invited)
        assertEquals(2, vm.state.value.friends?.runners?.size)
    }

    @Test
    fun lookingForNewsHoldsUpNoButton() = runTest {
        val news = CompletableDeferred<Outcome<FriendsDto>>()
        var asked = 0
        val vm = FriendsViewModel(object : FriendsRepository by Fake() {
            override suspend fun get() = if (asked++ == 0) Outcome.Success(FriendsDto(listOf(you))) else news.await()
            override suspend fun cheer(runId: String, on: Boolean) = Outcome.Success(FriendsDto(listOf(you, ana)))
        })
        vm.refresh()
        vm.refresh()
        assertFalse(vm.state.value.busy)
        vm.cheer(FriendRunDto("run", "Ana", Instant.parse("2026-12-23T07:00:00Z")))
        assertEquals(2, vm.state.value.friends?.runners?.size)
        news.complete(Outcome.Success(FriendsDto(listOf(you))))
        assertEquals(2, vm.state.value.friends?.runners?.size, "what was asked for before the cheer knows less")
    }

    @Test
    fun wordsUnderARunStayInTheFieldUntilTheyAreThere() = runTest {
        val vm = FriendsViewModel(Fake())
        var sent = 0
        vm.say("run", "?") { sent++ }
        assertEquals("Write a few words" to 0, vm.state.value.sayError to sent)
        vm.say("run", " Nice one ") { sent++ }
        assertEquals(null to 1, vm.state.value.sayError to sent)
        vm.race(FriendRunDto("run", "Ana", Instant.parse("2026-12-23T07:00:00Z")))
        assertFalse(vm.state.value.raceReady, "nothing to race without a connection")
    }

    @Test
    fun theFeedHasEveryonesRunsByWeek() {
        fun own(day: String) = ActivitySummary(
            id = day, sport = Sport.RUNNING, subSport = null, name = "Run", startAt = Instant.parse("${day}T07:00:00Z"), utcOffsetS = 0,
            elapsedS = 1800.0, movingS = 1800.0, distanceM = 5000.0, avgSpeedMps = null, avgHr = null, totalAscentM = null, trainingLoad = null, polyline = null,
        )
        fun theirs(day: String) = FriendRunDto("ana $day", "Ana", Instant.parse("${day}T18:00:00Z"), 0, 6000.0, 2000.0)
        val mine = listOf(own("2026-12-22"), own("2026-12-16"), own("2026-12-09"))
        val anas = listOf(theirs("2026-12-22"), theirs("2026-12-21"), theirs("2026-12-11"))
        val all = Feed.weeks(mine, more = false, anas, TimeZone.UTC)
        assertEquals(listOf("2026-12-21", "2026-12-14", "2026-12-07"), all.map { "${it.first}" })
        assertEquals(listOf("ana 2026-12-22", "2026-12-22", "ana 2026-12-21"), all.first().second.map { it.id })
        // The last week may lack some of yours: it waits, and hers of it too.
        assertEquals(listOf(3, 1), Feed.weeks(mine, more = true, anas, TimeZone.UTC).map { it.second.size })
        assertEquals(3, Feed.weeks(emptyList(), more = false, anas, TimeZone.UTC).sumOf { it.second.size })
        // What was taken from you comes before that day's runs; your own is on your run's card.
        fun taken(day: String, by: String?) = TerritoryNewsDto(LocalDate.parse(day), by, "2026-12-22".takeIf { by == null }, listOf(WonAreaDto("0_1", "Main Street")))
        val now = Instant.parse("2026-12-22T19:00:00Z")
        val news = Feed.weeks(mine, more = false, anas, TimeZone.UTC, listOf(taken("2026-12-22", "Ben"), taken("2026-12-21", "Ben"), taken("2026-12-22", null)), now)
        assertEquals(listOf("Ben", null, null, "Ben", null), news.first().second.map { it.taken?.by })
    }

    @Test
    fun whatARunBroughtIsItsPointsNewStreetsAndAreas() {
        val run = aRun("r", "2026-12-22T10:00:00Z")
        val area = WonAreaDto("0_1", "Main Street", "Ben")
        val town = TownStreetsDto(
            StreetsStatus.READY, runs = listOf(StreetRunDto("r", run.startAt, 700)),
            territory = TerritoryDto(news = listOf(TerritoryNewsDto(LocalDate(2026, 12, 22), runId = "r", areas = listOf(area)), TerritoryNewsDto(LocalDate(2026, 12, 21), "Ben", areas = listOf(area)))),
        )
        val won = Won.of(run, town)
        assertEquals(700 to listOf(area), won.streets?.newM to won.areas)
        assertEquals(Won(won.points), Won.of(run, null), "the points don't wait for the town")
    }

    @Test
    fun aCrewsNameIsAskedUntilItWorks() = runTest {
        val vm = FriendsViewModel(Fake())
        vm.naming(true)
        vm.startCrew("?")
        assertEquals("Give it a name", vm.state.value.nameError)
        assertTrue(vm.state.value.naming)
        vm.startCrew(" Night owls ")
        assertFalse(vm.state.value.naming)
        assertEquals("Night owls", vm.state.value.friends?.crew?.name)
    }

    @Test
    fun aNewAccountIsWelcomedOnceAndItsChoiceOpensOnce() {
        val settings = object : ReminderSettings {
            var due = false
            override fun read() = MorningReminder()
            override fun save(reminder: MorningReminder) = Unit
            override fun welcomeDue() = due
            override fun setWelcomeDue(due: Boolean) { this.due = due }
        }
        WelcomeBook(settings).expect(true)
        val book = WelcomeBook(settings)
        assertTrue(book.due.value, "still due after the app was closed")
        book.choose(WelcomeChoice.BEGIN)
        assertFalse(book.due.value || settings.due)
        assertEquals(WelcomeChoice.BEGIN, book.take())
        assertNull(book.take())
    }
}
