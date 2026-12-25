package io.fitplatform.data.repository

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToOneOrNull
import io.fitplatform.contracts.api.ContractsJson
import io.fitplatform.contracts.api.auth.ForgotPasswordRequest
import io.fitplatform.contracts.api.auth.LoginRequest
import io.fitplatform.contracts.api.auth.RegisterRequest
import io.fitplatform.contracts.api.auth.ResetPasswordRequest
import io.fitplatform.contracts.api.auth.TokenResponse
import io.fitplatform.contracts.api.profile.ProfileDto
import io.fitplatform.data.api.FitApi
import io.fitplatform.data.auth.SessionManager
import io.fitplatform.data.auth.StoredTokens
import io.fitplatform.data.db.FitDatabase
import io.fitplatform.data.push.PushTokens
import io.fitplatform.domain.AppError
import io.fitplatform.domain.AuthRepository
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.Profile
import io.fitplatform.domain.ProfileDraft
import io.fitplatform.domain.ProfileRepository
import io.fitplatform.domain.ServerClock
import io.fitplatform.domain.SessionState
import io.fitplatform.domain.map
import io.fitplatform.domain.toRequest
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlin.time.Clock

class AuthRepositoryImpl(
    private val api: FitApi,
    private val sessionManager: SessionManager,
    private val pushTokens: PushTokens = PushTokens(),
) : AuthRepository {
    override val session: StateFlow<SessionState> get() = sessionManager.state

    override suspend fun register(email: String, password: String, displayName: String, timezone: String, username: String, inviteCode: String?, emailCode: String?): Outcome<Unit> =
        apiCall { api.register(RegisterRequest(email, password, displayName, timezone, inviteCode, emailCode, username)) }.map(::signIn)

    override suspend fun forgotPassword(email: String): Outcome<Unit> = apiCall { api.forgotPassword(ForgotPasswordRequest(email, sessionManager.deviceKey)) }

    override suspend fun resetPassword(email: String, code: String, newPassword: String): Outcome<Unit> =
        apiCall { api.resetPassword(ResetPasswordRequest(email, code, newPassword)) }.map(::signIn)

    override suspend fun login(email: String, password: String): Outcome<Unit> =
        apiCall { api.login(LoginRequest(email, password, sessionManager.deviceKey)) }.map(::signIn)

    override suspend fun logout() {
        val refresh = sessionManager.tokens()?.refreshToken
        // Sign out locally first: the user's intent wins even when offline.
        sessionManager.signedOut()
        api.resetAuthCache()
        if (refresh != null) {
            // Best effort. With this phone's push address, which stops pushes to it for this account.
            withContext(NonCancellable) { apiCall { api.logout(refresh, pushTokens.token.value) } }
        }
    }

    private fun signIn(t: TokenResponse) {
        sessionManager.signedIn(StoredTokens(t.userId, t.accessToken, t.refreshToken))
        sessionManager.remember(t.deviceKey)
        api.resetAuthCache()
    }
}

class ProfileRepositoryImpl(
    private val api: FitApi,
    private val db: FitDatabase,
    private val session: SessionManager,
    private val io: CoroutineDispatcher,
    private val clock: Clock = ServerClock,
) : ProfileRepository {

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observe(): Flow<Profile?> = session.state.flatMapLatest { state ->
        if (state !is SessionState.SignedIn) {
            flowOf(null)
        } else {
            db.cachedProfileQueries.selectByUser(state.userId).asFlow().mapToOneOrNull(io)
                .map { json -> json?.let { ContractsJson.decodeFromString(ProfileDto.serializer(), it).toDomain() } }
        }
    }

    override suspend fun refresh(): Outcome<Profile> = apiCall { api.getProfile() }.map { cache(it) }

    override suspend fun update(draft: ProfileDraft, expectedVersion: Long): Outcome<Profile> {
        val result = apiCall { api.putProfile(draft.toRequest(), expectedVersion) }.map { cache(it) }
        if (result is Outcome.Failure && result.error is AppError.Conflict) {
            refresh() // load what the other device saved, so the user edits the latest version
        }
        return result
    }

    private suspend fun cache(dto: ProfileDto): Profile = withContext(io) {
        // Ignore a late response for a user who has since signed out.
        if (session.currentUserId == dto.userId) {
            db.cachedProfileQueries.upsert(
                user_id = dto.userId,
                json = ContractsJson.encodeToString(ProfileDto.serializer(), dto),
                version = dto.version,
                cached_at_epoch_ms = clock.now().toEpochMilliseconds(),
            )
        }
        dto.toDomain()
    }
}

internal fun ProfileDto.toDomain() = Profile(
    userId = userId,
    email = email,
    displayName = displayName,
    timezone = timezone,
    unitSystem = unitSystem,
    birthDate = birthDate,
    sex = sex,
    heightCm = heightCm,
    weightKg = weightKg,
    maxHr = maxHr,
    maxHrSource = maxHrSource,
    restingHr = restingHr,
    restingHrSource = restingHrSource,
    preferredRestDays = preferredRestDays.toSet(),
    version = version,
    updatedAt = updatedAt,
)
