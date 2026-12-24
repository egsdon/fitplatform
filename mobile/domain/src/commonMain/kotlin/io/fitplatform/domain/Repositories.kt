package io.fitplatform.domain

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

interface AuthRepository {
    val session: StateFlow<SessionState>

    suspend fun register(email: String, password: String, displayName: String, timezone: String, username: String, inviteCode: String? = null, emailCode: String? = null): Outcome<Unit>

    /** Emails a code for a new password, if [email] has an account. */
    suspend fun forgotPassword(email: String): Outcome<Unit>

    /** Sets a new password with that code, and signs in. */
    suspend fun resetPassword(email: String, code: String, newPassword: String): Outcome<Unit>

    /** [email]: or the username. */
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
