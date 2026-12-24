package io.fitplatform.domain

import io.fitplatform.contracts.api.profile.Sex
import io.fitplatform.contracts.api.profile.UnitSystem
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant

class UseCasesTest {
    private class RecordingAuth : AuthRepository {
        val calls = mutableListOf<String>()
        override val session: StateFlow<SessionState> = MutableStateFlow(SessionState.SignedOut)
        override suspend fun register(email: String, password: String, displayName: String, timezone: String, username: String, inviteCode: String?, emailCode: String?): Outcome<Unit> {
            calls += "register:$email:$displayName:$username"
            return Outcome.Success(Unit)
        }
        override suspend fun login(email: String, password: String): Outcome<Unit> {
            calls += "login:$email"
            return Outcome.Success(Unit)
        }
        override suspend fun forgotPassword(email: String): Outcome<Unit> {
            calls += "forgot:$email"
            return Outcome.Success(Unit)
        }
        override suspend fun resetPassword(email: String, code: String, newPassword: String): Outcome<Unit> {
            calls += "reset:$email:$code"
            return Outcome.Success(Unit)
        }
        override suspend fun logout() {}
    }

    private class RecordingProfiles : ProfileRepository {
        var updated: ProfileDraft? = null
        override fun observe(): Flow<Profile?> = flowOf(null)
        override suspend fun refresh(): Outcome<Profile> = error("not used")
        override suspend fun update(draft: ProfileDraft, expectedVersion: Long): Outcome<Profile> {
            updated = draft
            return Outcome.Failure(AppError.Network)
        }
    }

    @Test
    fun aNewPasswordNeedsAnEmailThenSixDigitsAndALongEnoughPassword() = runTest {
        val auth = RecordingAuth()
        val reset = ResetPasswordUseCase(auth)
        assertTrue(reset.sendCode("nope") is Outcome.Failure)
        reset.sendCode(" Ada@Example.com ")
        val wrong = (reset("ada@example.com", "12345", "short") as Outcome.Failure).error as AppError.Validation
        assertEquals(setOf("code", "newPassword"), wrong.fieldErrors.keys)
        reset("Ada@example.com", "123456", "long enough")
        assertEquals(listOf("forgot:ada@example.com", "reset:ada@example.com:123456"), auth.calls)
    }

    private val fixedClock = object : Clock {
        override fun now() = Instant.parse("2026-12-13T10:00:00Z")
    }

    private val draft = ProfileDraft(
        displayName = " Ada ",
        timezone = "Europe/Belgrade",
        unitSystem = UnitSystem.METRIC,
        birthDate = LocalDate(1990, 1, 1),
        sex = Sex.FEMALE,
        heightCm = 170.0,
        weightKg = 60.0,
        maxHr = 190,
        restingHr = 50,
        preferredRestDays = setOf(1),
    )

    @Test
    fun invalidRegistrationNeverReachesTheNetwork() = runTest {
        val auth = RecordingAuth()
        val result = RegisterUseCase(auth)("bad", "short", "", "Nope/Nope", "a b")
        val error = assertIs<AppError.Validation>(assertIs<Outcome.Failure>(result).error)
        assertEquals(setOf("email", "password", "displayName", "timezone", "username"), error.fieldErrors.keys)
        assertTrue(auth.calls.isEmpty())
    }

    @Test
    fun registrationNormalizesInput() = runTest {
        val auth = RecordingAuth()
        RegisterUseCase(auth)(" Ada@Example.com ", "long enough pw", "  Ada ", "UTC", " Ada_L ")
        assertEquals(listOf("register:ada@example.com:Ada:ada_l"), auth.calls)
    }

    @Test
    fun loginRequiresBothFields() = runTest {
        val auth = RecordingAuth()
        val result = LoginUseCase(auth)("", "")
        assertEquals("Enter your username or email", (assertIs<Outcome.Failure>(result).error as AppError.Validation).fieldErrors["email"])
        assertEquals(setOf("email", "password"), (assertIs<Outcome.Failure>(result).error as AppError.Validation).fieldErrors.keys)
        assertTrue(auth.calls.isEmpty())
    }

    @Test
    fun saveProfileValidatesLocallyThenTrimsAndSaves() = runTest {
        val profiles = RecordingProfiles()
        val save = SaveProfileUseCase(profiles, fixedClock)

        val invalid = save(draft.copy(restingHr = 200), expectedVersion = 1)
        assertIs<AppError.Validation>(assertIs<Outcome.Failure>(invalid).error)
        assertEquals(null, profiles.updated)

        save(draft, expectedVersion = 1)
        assertEquals("Ada", profiles.updated?.displayName)
    }
}
