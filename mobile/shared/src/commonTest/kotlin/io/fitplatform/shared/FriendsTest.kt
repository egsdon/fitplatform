package io.fitplatform.shared

import io.fitplatform.contracts.api.friends.CrewDto
import io.fitplatform.contracts.api.friends.FriendDto
import io.fitplatform.contracts.api.friends.FriendsDto
import io.fitplatform.contracts.api.friends.InviteDto
import io.fitplatform.domain.AppError
import io.fitplatform.domain.FriendsRepository
import io.fitplatform.domain.MorningReminder
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.ReminderSettings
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain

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
        override suspend fun rival(id: String?) = get()
        override suspend fun shareRuns(on: Boolean) = get()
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
    fun aCodeThatFailsStaysInItsSheetWithTheReason() = runTest {
        val repo = Fake()
        val vm = FriendsViewModel(repo)
        vm.refresh()
        vm.adding(true)
        vm.code("ABCDEFGH")
        repo.added = Outcome.Failure(AppError.Validation(mapOf("code" to "This code was used or has ended")))
        vm.add()
        assertTrue(vm.state.value.adding)
        assertEquals("This code was used or has ended", vm.state.value.codeError)
        repo.added = Outcome.Success(FriendsDto(listOf(ana, you), opensAccounts = false))
        vm.add()
        assertFalse(vm.state.value.adding)
        assertEquals(2, vm.state.value.friends?.runners?.size)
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
