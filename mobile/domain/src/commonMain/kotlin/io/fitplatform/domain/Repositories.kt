package io.fitplatform.domain

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

interface AuthRepository {
    val session: StateFlow<SessionState>

    suspend fun register(email: String, password: String, displayName: String, timezone: String): Outcome<Unit>

    suspend fun login(email: String, password: String): Outcome<Unit>

    /** Ends the session locally even when the server can't be reached. */
    suspend fun logout()
}

interface ProfileRepository {
    /** The cached profile of the signed-in user; emits null until it has been loaded once. */
    fun observe(): Flow<Profile?>

    /** Fetches from the server and updates the cache. */
    suspend fun refresh(): Outcome<Profile>

    /** Replaces the editable fields; fails with [AppError.Conflict] if [expectedVersion] is stale. */
    suspend fun update(draft: ProfileDraft, expectedVersion: Long): Outcome<Profile>
}

interface PreferencesRepository {
    val themeMode: StateFlow<ThemeMode>

    fun setThemeMode(mode: ThemeMode)
}
