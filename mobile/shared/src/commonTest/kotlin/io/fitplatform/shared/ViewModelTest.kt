package io.fitplatform.shared

import io.fitplatform.contracts.api.profile.Sex
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.contracts.api.profile.ValueSource
import io.fitplatform.domain.Account
import io.fitplatform.domain.AccountRepository
import io.fitplatform.domain.AppError
import io.fitplatform.domain.LocalFile
import io.fitplatform.domain.AuthRepository
import io.fitplatform.domain.LoginUseCase
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.Profile
import io.fitplatform.domain.ProfileDraft
import io.fitplatform.domain.ProfileRepository
import io.fitplatform.domain.SaveProfileUseCase
import io.fitplatform.domain.SessionState
import io.fitplatform.shared.auth.LoginViewModel
import io.fitplatform.domain.ResetPasswordUseCase
import io.fitplatform.domain.RegisterUseCase
import io.fitplatform.shared.auth.RegisterViewModel
import io.fitplatform.shared.auth.ForgotViewModel
import io.fitplatform.shared.profile.MyAccountViewModel
import io.fitplatform.shared.profile.ProfileViewModel
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.account_password_changed
import io.fitplatform.shared.resources.account_password_same
import io.fitplatform.shared.resources.profile_enter_password
import io.fitplatform.shared.resources.profile_export_saved
import io.fitplatform.shared.resources.profile_saved
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.LocalDate
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class ViewModelTest {

    @BeforeTest
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private val saved = Profile(
        userId = "u1",
        email = "ada@example.com",
        displayName = "Ada",
        timezone = "Europe/Belgrade",
        unitSystem = UnitSystem.METRIC,
        birthDate = LocalDate(1990, 12, 10),
        sex = Sex.FEMALE,
        heightCm = 168.5,
        weightKg = 58.0,
        maxHr = 188,
        maxHrSource = ValueSource.USER_ENTERED,
        restingHr = null,
        restingHrSource = null,
        preferredRestDays = setOf(1),
        version = 3,
        updatedAt = Instant.parse("2026-12-13T06:31:00Z"),
    )

    /** In-memory repository that behaves like the cache-backed one. */
    private class FakeProfiles(initial: Profile?) : ProfileRepository {
        val cache = MutableStateFlow(initial)
        var nextUpdate: (ProfileDraft, Long) -> Outcome<Profile> = { _, _ -> error("unset") }
        var updates = 0
        override fun observe(): Flow<Profile?> = cache
        override suspend fun refresh(): Outcome<Profile> = cache.value?.let { Outcome.Success(it) } ?: Outcome.Failure(AppError.Network)
        override suspend fun update(draft: ProfileDraft, expectedVersion: Long): Outcome<Profile> {
            updates++
            return nextUpdate(draft, expectedVersion)
        }
    }

    private class FakeAuth : AuthRepository {
        var loggedOut = false
        var loginResult: Outcome<Unit> = Outcome.Success(Unit)
        var registerResult: Outcome<Unit> = Outcome.Success(Unit)
        var registerCode: String? = null
        var registered: String? = null
        var invitedBy: String? = null
        override val session: StateFlow<SessionState> = MutableStateFlow(SessionState.SignedIn("u1"))
        override suspend fun register(email: String, password: String, displayName: String, timezone: String, username: String, inviteCode: String?, emailCode: String?): Outcome<Unit> {
            registerCode = emailCode
            registered = username
            invitedBy = inviteCode
            return registerResult
        }
        override suspend fun forgotPassword(email: String): Outcome<Unit> = Outcome.Success(Unit)
        override suspend fun resetPassword(email: String, code: String, newPassword: String): Outcome<Unit> = Outcome.Success(Unit)
        override suspend fun login(email: String, password: String) = loginResult
        override suspend fun logout() { loggedOut = true }
    }

    private class FakeAccount : AccountRepository {
        var exportResult: Outcome<LocalFile> = Outcome.Success(LocalFile("/tmp/export.zip", "fitplatform-export-2026-12-15.zip", "application/zip"))
        var deleteResult: Outcome<Unit> = Outcome.Success(Unit)
        val deletedWith = mutableListOf<String>()
        var account = Account("ada@example.com", null, Instant.parse("2026-12-12T10:00:00Z"))
        var passwordResult: Outcome<Unit> = Outcome.Success(Unit)
        val passwords = mutableListOf<Pair<String, String>>()
        override suspend fun get() = Outcome.Success(account)
        override suspend fun agree(version: Int) = Outcome.Success(account.copy(termsVersion = version).also { account = it })
        override suspend fun setPhone(phone: String?) = Outcome.Success(account.copy(phone = phone).also { account = it })
        override suspend fun setUsername(username: String, phone: String?): Outcome<Account> =
            if (username == "taken") Outcome.Failure(AppError.Validation(mapOf("username" to "This username is taken")))
            else Outcome.Success(account.copy(username = username, phone = phone).also { account = it })
        override suspend fun changePassword(current: String, new: String): Outcome<Unit> {
            passwords += current to new
            return passwordResult
        }
        override suspend fun export() = exportResult
        override suspend fun delete(password: String): Outcome<Unit> {
            deletedWith += password
            return deleteResult
        }
    }

    private fun profileVm(repo: FakeProfiles, auth: FakeAuth = FakeAuth(), account: FakeAccount = FakeAccount()) =
        ProfileViewModel(repo, SaveProfileUseCase(repo), auth, account, FakeTraining())

    @Test
    fun anExportIsHandedToTheSaverOnceAndSayWhereItWent() = runTest {
        val account = FakeAccount()
        val vm = profileVm(FakeProfiles(saved), account = account)
        vm.exportData()
        val file = vm.state.value.data.export
        assertEquals("fitplatform-export-2026-12-15.zip", file?.name)
        vm.exportHandled(saved = true)
        assertNull(vm.state.value.data.export)
        assertEquals(uiText(Res.string.profile_export_saved, "fitplatform-export-2026-12-15.zip"), vm.state.value.data.exportMessage)

        account.exportResult = Outcome.Failure(AppError.Network)
        vm.exportData()
        assertTrue(vm.state.value.data.exportFailed)
        assertNull(vm.state.value.data.export)
    }

    @Test
    fun deletingNeedsThePasswordAndKeepsTheDialogOnAWrongOne() = runTest {
        val account = FakeAccount()
        val vm = profileVm(FakeProfiles(saved), account = account)
        vm.openDelete()
        vm.deleteAccount()
        assertEquals(uiText(Res.string.profile_enter_password), vm.state.value.data.deleteError)
        assertTrue(account.deletedWith.isEmpty(), "nothing sent without a password")

        account.deleteResult = Outcome.Failure(AppError.InvalidCredentials("That password isn't right"))
        vm.onDeletePassword("wrong")
        vm.deleteAccount()
        assertEquals(UiText.Plain("That password isn't right"), vm.state.value.data.deleteError)
        assertTrue(vm.state.value.data.deleteOpen)

        account.deleteResult = Outcome.Success(Unit)
        vm.onDeletePassword("right")
        vm.deleteAccount()
        assertEquals(listOf("wrong", "right"), account.deletedWith)
        assertFalse(vm.state.value.data.deleteOpen, "the session ends; the app goes back to sign-in")
    }

    @Test
    fun aPhoneNumberIsCheckedSavedAndTakenAway() = runTest {
        val vm = MyAccountViewModel(FakeAccount())
        vm.refresh()
        vm.openPhone()
        vm.onPhone("call me")
        vm.savePhone()
        assertEquals(UiText.Plain("Enter a valid phone number"), vm.state.value.phone?.error)
        vm.onPhone(" +383 44 123 456 ")
        vm.savePhone()
        assertNull(vm.state.value.phone)
        assertEquals("+383 44 123 456", vm.state.value.account?.phone)
        vm.openPhone()
        vm.savePhone("")
        assertNull(vm.state.value.account?.phone)
    }

    @Test
    fun aUsernameIsSetInItsSheetAndThePhoneNumberStays() = runTest {
        val account = FakeAccount()
        account.account = account.account.copy(phone = "+383 44 123 456")
        val vm = MyAccountViewModel(account)
        vm.refresh()
        vm.openName()
        assertEquals("", vm.state.value.name?.typed)
        vm.onName("A b")
        vm.saveName()
        assertEquals(UiText.Plain("Use 3 to 20 letters, numbers or _"), vm.state.value.name?.error)
        vm.onName("taken")
        vm.saveName()
        assertEquals(UiText.Plain("This username is taken"), vm.state.value.name?.error)
        vm.onName(" Ada_L ")
        vm.saveName()
        assertNull(vm.state.value.name)
        assertEquals("ada_l" to "+383 44 123 456", vm.state.value.account?.let { it.username to it.phone })
    }

    @Test
    fun changingThePasswordChecksBothBeforeSendingAndKeepsTheDialogOnAWrongOne() = runTest {
        val account = FakeAccount()
        val vm = MyAccountViewModel(account)
        vm.openPassword()
        vm.onNewPassword("short")
        vm.changePassword()
        assertEquals(uiText(Res.string.profile_enter_password), vm.state.value.password?.currentError)
        assertEquals(UiText.Plain("Use at least 8 characters"), vm.state.value.password?.newError)
        vm.onCurrentPassword("old password")
        vm.onNewPassword("old password")
        vm.changePassword()
        assertEquals(uiText(Res.string.account_password_same), vm.state.value.password?.newError)
        assertTrue(account.passwords.isEmpty())

        account.passwordResult = Outcome.Failure(AppError.InvalidCredentials("That password isn't right"))
        vm.onNewPassword("new password")
        vm.changePassword()
        assertEquals(UiText.Plain("That password isn't right"), vm.state.value.password?.currentError)
        assertFalse("new password" in vm.state.value.toString(), "passwords are never printed")

        account.passwordResult = Outcome.Success(Unit)
        vm.changePassword()
        assertNull(vm.state.value.password)
        assertEquals(uiText(Res.string.account_password_changed), vm.state.value.message)
    }

    @Test
    fun formIsFilledFromTheCachedProfile() = runTest {
        val vm = profileVm(FakeProfiles(saved))
        val form = vm.state.value.form!!
        assertEquals("Ada", form.displayName)
        assertEquals("168.5", form.heightCm)
        assertEquals("58", form.weightKg)
        assertEquals("1990-12-10", form.birthDate)
        assertEquals("", form.restingHr)
        assertFalse(vm.state.value.dirty)
    }

    @Test
    fun remoteChangesShowUpExceptWhereTheUserIsEditing() = runTest {
        val repo = FakeProfiles(saved)
        val vm = profileVm(repo)

        repo.cache.value = saved.copy(displayName = "Changed on tablet", version = 4)
        assertEquals("Changed on tablet", vm.state.value.form?.displayName)

        vm.edit { copy(weightKg = "57") }
        repo.cache.value = saved.copy(displayName = "Changed again", version = 5)
        assertEquals("57", vm.state.value.form?.weightKg, "typing is never overwritten")
        assertEquals("Changed again", vm.state.value.form?.displayName, "what they left alone follows along")
    }

    @Test
    fun unparseableNumbersAreFlaggedWithoutCallingTheServer() = runTest {
        val repo = FakeProfiles(saved)
        val vm = profileVm(repo)
        vm.edit { copy(heightCm = "tall", birthDate = "10/12/1990") }
        vm.save()
        assertEquals(setOf("heightCm", "birthDate"), vm.state.value.fieldErrors.keys)
        assertEquals(0, repo.updates)
    }

    @Test
    fun savingSendsTheDraftWithTheVersionBeingEdited() = runTest {
        val repo = FakeProfiles(saved)
        var sent: Pair<ProfileDraft, Long>? = null
        repo.nextUpdate = { draft, version ->
            sent = draft to version
            Outcome.Success(saved.copy(weightKg = draft.weightKg, version = version + 1))
        }
        val vm = profileVm(repo)
        vm.edit { copy(weightKg = "57,5") } // decimal comma accepted
        vm.save()
        assertEquals(57.5, sent?.first?.weightKg)
        assertEquals(3L, sent?.second)
        assertFalse(vm.state.value.dirty)
        assertEquals(uiText(Res.string.profile_saved), vm.state.value.message)
    }

    @Test
    fun whatIsPickedIsSavedAtOnceAndWhatChangesMeanwhileAfterIt() = runTest {
        val repo = FakeProfiles(saved)
        val sent = mutableListOf<Pair<ProfileDraft, Long>>()
        lateinit var vm: ProfileViewModel
        repo.nextUpdate = { draft, version ->
            sent += draft to version
            // Picked while the first one is on its way.
            if (sent.size == 1) vm.pick { copy(heightCm = "170") }
            Outcome.Success(saved.copy(weightKg = draft.weightKg, heightCm = draft.heightCm, version = version + 1))
        }
        vm = profileVm(repo)
        vm.pick { copy(weightKg = "57.5") }
        assertEquals(listOf(57.5 to 168.5, 57.5 to 170.0), sent.map { it.first.weightKg to it.first.heightCm })
        assertEquals(listOf(3L, 4L), sent.map { it.second }, "each on the version before it")
        assertEquals("170", vm.state.value.form?.heightCm)
        assertFalse(vm.state.value.dirty)
        assertEquals(uiText(Res.string.profile_saved), vm.state.value.message)
    }

    @Test
    fun whatIsntSavedYetKeepsUpWithChangesMadeElsewhere() = runTest {
        val repo = FakeProfiles(saved)
        val vm = profileVm(repo)
        vm.edit { copy(heightCm = "170") }
        // Garmin has a new weight, or the units were changed in Settings.
        repo.cache.value = saved.copy(weightKg = 60.0, version = 4)
        assertEquals("170" to "60", vm.state.value.form?.let { it.heightCm to it.weightKg })
        assertTrue(vm.state.value.dirty)
        assertEquals(0, repo.updates)

        // Put back by hand, there is nothing left to save.
        vm.edit { copy(heightCm = "168.5") }
        assertFalse(vm.state.value.dirty)
    }

    @Test
    fun aPickThatCouldNotBeSavedStaysToBeTriedAgain() = runTest {
        val repo = FakeProfiles(saved)
        repo.nextUpdate = { _, _ -> Outcome.Failure(AppError.Network) }
        val vm = profileVm(repo)
        vm.pick { copy(weightKg = "57.5") }
        assertTrue(vm.state.value.dirty)
        assertTrue(vm.state.value.messageIsError)
        assertEquals("57.5", vm.state.value.form?.weightKg)

        repo.nextUpdate = { draft, version -> Outcome.Success(saved.copy(weightKg = draft.weightKg, version = version + 1)) }
        vm.save()
        assertFalse(vm.state.value.dirty)
    }

    @Test
    fun conflictDiscardsLocalEditsAndShowsTheOtherDevicesVersion() = runTest {
        val repo = FakeProfiles(saved)
        repo.nextUpdate = { _, _ ->
            repo.cache.value = saved.copy(displayName = "Saved on tablet", version = 4)
            Outcome.Failure(AppError.Conflict("Changed on another device."))
        }
        val vm = profileVm(repo)
        vm.edit { copy(displayName = "Typed on phone") }
        vm.save()
        val s = vm.state.value
        assertEquals("Saved on tablet", s.form?.displayName)
        assertFalse(s.dirty)
        assertTrue(s.messageIsError)
    }

    @Test
    fun signOutDelegatesToAuth() = runTest {
        val auth = FakeAuth()
        profileVm(FakeProfiles(saved), auth).signOut()
        assertTrue(auth.loggedOut)
    }

    @Test
    fun loginShowsFieldErrorsAndServerMessages() = runTest {
        val auth = FakeAuth()
        val vm = LoginViewModel(LoginUseCase(auth))
        vm.submit()
        assertEquals(setOf("email", "password"), vm.state.value.fieldErrors.keys)

        auth.loginResult = Outcome.Failure(AppError.InvalidCredentials("Invalid email or password"))
        vm.onEmail("ada@example.com")
        vm.onPassword("wrong password")
        vm.submit()
        assertEquals("Invalid email or password", vm.state.value.message)
        assertFalse(vm.state.value.loading)

        vm.onPassword("another")
        assertNull(vm.state.value.message, "editing clears the error")
    }

    @Test
    fun aNewAccountWaitsForItsCodeAndGoesBackToTheFormForAnythingElse() = runTest {
        val auth = FakeAuth()
        auth.registerResult = Outcome.Failure(AppError.EmailCodeNeeded)
        val vm = filledIn(auth)
        vm.submit()
        assertTrue(vm.state.value.codeNeeded)
        assertNull(vm.state.value.message)
        assertTrue(vm.state.value.again > 0, "no second code for a minute")

        auth.registerResult = Outcome.Failure(AppError.Validation(mapOf("emailCode" to "wrong")))
        vm.onCode("12a34567")
        assertEquals("123456", vm.state.value.code)
        assertEquals("123456", auth.registerCode, "sent once it is whole")
        assertTrue(vm.state.value.codeNeeded)

        auth.registerResult = Outcome.Failure(AppError.Validation(mapOf("username" to "taken")))
        vm.submit()
        assertFalse(vm.state.value.codeNeeded, "its field is on the form")
        assertFalse(vm.state.value.second, "on its first page")
    }

    private fun filledIn(auth: FakeAuth) = RegisterViewModel(RegisterUseCase(auth), deviceTimezone = "UTC").also { vm ->
        vm.onDisplayName("Ada")
        vm.next()
        vm.onEmail("ada@example.com"); vm.onPassword("long enough"); vm.onRepeat("long enough")
    }

    @Test
    fun theSecondPageOfSigningUpComesOnceTheNamesAreRight() = runTest {
        val vm = RegisterViewModel(RegisterUseCase(FakeAuth()), deviceTimezone = "UTC")
        vm.next()
        assertEquals(setOf("displayName", "username"), vm.state.value.fieldErrors.keys)
        assertFalse(vm.state.value.second)
        vm.onDisplayName("Ada"); vm.onUsername("ada l")
        vm.next()
        assertEquals(setOf("username"), vm.state.value.fieldErrors.keys)
        vm.onUsername("ada_l")
        vm.next()
        assertTrue(vm.state.value.second)
        vm.back()
        assertEquals(false to "ada_l", vm.state.value.let { it.second to it.username })
    }

    @Test
    fun theUsernameFollowsTheNameUntilOneIsTyped() = runTest {
        val auth = FakeAuth()
        val vm = RegisterViewModel(RegisterUseCase(auth), deviceTimezone = "UTC")
        vm.onDisplayName("Zoë Quintessa-Berg the Third")
        assertEquals("zoequintessabergthet", vm.state.value.username)
        vm.onUsername("@Zoe"); vm.onDisplayName("Zoë")
        assertEquals("zoe", vm.state.value.username)
        vm.onUsername("quint"); vm.onDisplayName("Zoë Q")
        assertEquals("quint", vm.state.value.username)
        vm.onUsername(""); vm.onDisplayName("Zoë Qu")
        assertEquals("zoequ", vm.state.value.username, "an empty one follows again")
    }

    @Test
    fun aNewPasswordIsTypedTwice() = runTest {
        val auth = FakeAuth()
        val vm = filledIn(auth)
        vm.onRepeat("long enougj")
        vm.submit()
        assertTrue(vm.state.value.differ)
        assertNull(auth.registered, "not sent")
        vm.onRepeat("long enough")
        assertFalse(vm.state.value.differ)
        vm.submit()
        assertEquals("ada", auth.registered)

        val short = filledIn(FakeAuth())
        short.onPassword("short")
        short.submit()
        assertEquals(setOf("password") to false, short.state.value.let { it.fieldErrors.keys to it.differ }, "one thing at a time")
    }

    @Test
    fun anInviteGoesAlongAndOneThatNoLongerWorksIsLetGo() = runTest {
        val auth = FakeAuth()
        auth.registerResult = Outcome.Failure(AppError.Validation(mapOf("inviteCode" to "This invite no longer works")))
        val vm = filledIn(auth)
        vm.onInvite("ABCD-EFGH")
        vm.submit()
        assertEquals("ABCD-EFGH", auth.invitedBy)
        assertEquals("This invite no longer works" to "", vm.state.value.let { it.message to it.invite })
        vm.submit()
        assertNull(auth.invitedBy, "the next try goes without it")
    }

    @Test
    fun aForgottenPasswordIsAskedForInTwoSteps() = runTest {
        val vm = ForgotViewModel(ResetPasswordUseCase(FakeAuth()), "ada@example.com")
        vm.save()
        assertFalse(vm.state.value.asked)
        vm.send()
        assertTrue(vm.state.value.asked)
        vm.onCode("123 456"); vm.onPassword("short")
        vm.save()
        assertEquals(setOf("newPassword"), vm.state.value.fieldErrors.keys)
    }
}
