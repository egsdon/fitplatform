package io.fitplatform.domain

import kotlin.time.Instant
import kotlinx.coroutines.flow.Flow

/** Who is signed in. */
data class Account(val email: String, val phone: String?, val createdAt: Instant, /** Of the terms, as agreed to last; 0 for none. */ val termsVersion: Int = 0, /** Null until one is chosen. */ val username: String? = null)

/** A file on this device, ready to be saved or shared. */
class LocalFile(val path: String, val name: String, val mimeType: String)

interface AccountRepository {
    suspend fun get(): Outcome<Account>

    /** Null takes the number away. */
    suspend fun setPhone(phone: String?): Outcome<Account>

    /** [phone] is the number that stays. [AppError.Validation] with "username" if someone else has it. */
    suspend fun setUsername(username: String, phone: String?): Outcome<Account>

    /** To the terms, and to the use of health data. */
    suspend fun agree(version: Int): Outcome<Account>

    /** Signs the other devices out; this one stays signed in. [AppError.InvalidCredentials] if [current] isn't right. */
    suspend fun changePassword(current: String, new: String): Outcome<Unit>

    /** Downloads the export ZIP (everything stored about you) to a temporary file on this device. */
    suspend fun export(): Outcome<LocalFile>

    /**
     * Deletes the account and everything in it, then signs out and clears this device's copy.
     * [AppError.InvalidCredentials] if [password] isn't right; nothing is deleted then.
     */
    suspend fun delete(password: String): Outcome<Unit>
}

/** Your profile picture, kept on this phone so it is there at once and offline. */
interface PhotoRepository {
    /** The JPEG, or null without one. */
    fun observe(): Flow<ByteArray?>

    /** Fetches it if it was changed on another device. */
    suspend fun refresh(): Outcome<Unit>

    suspend fun set(jpeg: ByteArray): Outcome<Unit>

    suspend fun remove(): Outcome<Unit>
}
