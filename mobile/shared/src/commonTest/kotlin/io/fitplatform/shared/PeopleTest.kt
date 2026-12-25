package io.fitplatform.shared

import io.fitplatform.contracts.api.activity.ActivitySource
import io.fitplatform.contracts.api.activity.NewActivityRequest
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.friends.Audience
import io.fitplatform.contracts.api.friends.FollowRule
import io.fitplatform.contracts.api.friends.FollowState
import io.fitplatform.contracts.api.friends.PeopleDto
import io.fitplatform.contracts.api.friends.PersonDto
import io.fitplatform.contracts.api.friends.PersonRowDto
import io.fitplatform.contracts.api.friends.PrivacyDto
import io.fitplatform.domain.ActivityStoryRepository
import io.fitplatform.domain.ActivitySummary
import io.fitplatform.domain.AppError
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.PeopleRepository
import io.fitplatform.shared.activities.AddActivityViewModel
import io.fitplatform.shared.film.WayEnds
import io.fitplatform.shared.friends.FindPeopleViewModel
import io.fitplatform.shared.friends.PersonViewModel
import io.fitplatform.shared.friends.PrivacyViewModel
import io.fitplatform.shared.friends.listOpens
import io.fitplatform.shared.rank.RankMath
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.TimeZone

@OptIn(ExperimentalCoroutinesApi::class)
class PeopleTest {
    private val dispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private val ana = PersonRowDto("ana", "Ana")
    private val asked = mutableListOf<String>()
    private val people = object : PeopleRepository {
        var privacy = PrivacyDto(Audience.FOLLOWERS, findable = false)
        var waiting = listOf(PersonRowDto("ben", "Ben"))
        override suspend fun find(name: String) = Outcome.Success(PeopleDto(listOf(ana))).also { asked += name }
        override suspend fun requests() = Outcome.Success(PeopleDto(waiting))
        override suspend fun answer(id: String, yes: Boolean): Outcome<PeopleDto> {
            waiting = waiting.filter { it.id != id }
            return requests()
        }
        override suspend fun person(id: String) = Outcome.Success(PersonDto(PersonRowDto(id, "Ben", followsYou = waiting.isEmpty()), asksYou = waiting.isNotEmpty()))
        override suspend fun follow(id: String) = Outcome.Success(PersonDto(ana.copy(follow = FollowState.ASKED)))
        override suspend fun unfollow(id: String) = error("unused")
        override suspend fun removeFollower(id: String) = error("unused")
        override suspend fun followers(id: String) = error("unused")
        override suspend fun following(id: String) = error("unused")
        override suspend fun privacy() = Outcome.Success(privacy)
        override suspend fun changePrivacy(privacy: PrivacyDto) = Outcome.Success(privacy).also { this.privacy = privacy }
    }

    @Test
    fun a_name_is_looked_for_once_the_typing_rests() = runTest(dispatcher) {
        val vm = FindPeopleViewModel(people)
        vm.name("a")
        advanceTimeBy(1000)
        assertTrue(asked.isEmpty(), "one letter is too little")
        vm.name("an")
        advanceTimeBy(100)
        vm.name("ana ")
        advanceTimeBy(1000)
        assertEquals(listOf("ana"), asked)
        vm.follow("ana")
        runCurrent()
        assertEquals(FollowState.ASKED, vm.state.value.found!!.single().follow)
        vm.name("")
        assertNull(vm.state.value.found)
    }

    @Test
    fun a_follower_is_let_in_and_a_name_opened_to_others() = runTest(dispatcher) {
        val vm = FindPeopleViewModel(people)
        vm.refresh()
        runCurrent()
        assertEquals(1, vm.state.value.requests.size)
        vm.findable()
        runCurrent()
        assertEquals(PrivacyDto(Audience.FOLLOWERS, findable = true), people.privacy)
        val page = PersonViewModel("ben", people, YearProfiles())
        page.refresh()
        runCurrent()
        assertTrue(page.state.value.page!!.asksYou)
        page.answer(true)
        runCurrent()
        assertTrue(page.state.value.page!!.person.followsYou)
    }

    @Test
    fun who_may_follow_is_kept_on_the_server() = runTest(dispatcher) {
        people.privacy = PrivacyDto(Audience.FOLLOWERS, findable = true, follow = FollowRule.ASK)
        val vm = PrivacyViewModel(people)
        vm.refresh()
        runCurrent()
        vm.change(vm.state.value.privacy!!.copy(follow = FollowRule.NOBODY))
        runCurrent()
        assertEquals(FollowRule.NOBODY, people.privacy.follow)
    }

    @Test
    fun an_activity_by_hand_is_sent_as_told() = runTest(dispatcher) {
        val sent = mutableListOf<NewActivityRequest>()
        val story = object : ActivityStoryRepository {
            override suspend fun add(activity: NewActivityRequest): Outcome<ActivitySummary> {
                sent += activity
                return if (sent.size == 1) Outcome.Failure(AppError.Conflict("Taken")) else Outcome.Success(aRun("new", "${activity.startAt}", activity.sport))
            }
            override suspend fun change(id: String, name: String, note: String?, hidden: Boolean?) = error("unused")
            override suspend fun addPhoto(id: String, jpeg: ByteArray) = error("unused")
            override suspend fun removePhoto(id: String, photo: String) = error("unused")
            override suspend fun photo(id: String, photo: String) = null
        }
        val clock = object : Clock { override fun now() = Instant.parse("2026-12-23T09:08:00Z") }
        val vm = AddActivityViewModel(story, YearProfiles(), clock, TimeZone.of("Europe/Rome"))
        assertEquals(9 * 60 + 5, vm.state.value.minute)
        vm.set { copy(minute = 7 * 60 + 30, seconds = 1500, meters = 5000, note = " Treadmill ") }
        vm.save()
        runCurrent()
        assertNotNull(vm.state.value.error)
        assertEquals(NewActivityRequest(Sport.RUNNING, Instant.parse("2026-12-23T06:30:00Z"), 3600, 1500, 5000.0, note = "Treadmill"), sent.single())
        vm.set { copy(sport = Sport.STRENGTH) }
        vm.save()
        runCurrent()
        assertNull(sent.last().distanceM)
        assertEquals("new", vm.state.value.added)
    }

    @Test
    fun one_added_by_hand_gives_no_points() {
        val run = aRun("a", "2026-12-20T08:00:00Z", Sport.RUNNING).copy(movingS = 1800.0, elapsedS = 1800.0, avgSpeedMps = 2.5)
        assertEquals(1, RankMath.counted(listOf(run), TimeZone.UTC).size)
        assertEquals(0, RankMath.counted(listOf(run.copy(source = ActivitySource.MANUAL)), TimeZone.UTC).size)
    }

    @Test
    fun a_shared_way_leaves_out_its_ends() {
        // 100 m north a point.
        val way = (0..30).map { 40 + it * 100 / 111_195.0 to 20.0 }
        assertTrue(assertNotNull(WayEnds.shown(way)).let { it.first in 4..5 && it.last in 25..26 })
        assertNull(WayEnds.shown(way.take(4)), "never far from home")
        // There and back: both ends are the same place.
        val loop = way + way.reversed()
        val shown = assertNotNull(WayEnds.shown(loop))
        assertTrue(shown.first in 4..5 && shown.last in loop.size - 6..loop.size - 5)
        assertNull(WayEnds.shown(listOf(null, null)))
    }

    @Test
    fun an_empty_list_of_people_does_not_open() {
        val robin = PersonDto(PersonRowDto("robin", "Robin"), followers = 0, following = 3, open = true)
        assertEquals(false to true, robin.listOpens(followers = true) to robin.listOpens(followers = false))
        assertEquals(false, robin.copy(open = false).listOpens(followers = false), "nor one that isn't for you")
    }
}
