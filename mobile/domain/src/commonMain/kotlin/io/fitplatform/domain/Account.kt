package io.fitplatform.domain

/** A file on this device, ready to be saved or shared. */
class LocalFile(val path: String, val name: String, val mimeType: String)

interface AccountRepository {
    /** Downloads the export ZIP (everything stored about you) to a temporary file on this device. */
    suspend fun export(): Outcome<LocalFile>

    /**
     * Deletes the account and everything in it, then signs out and clears this device's copy.
     * [AppError.InvalidCredentials] if [password] isn't right; nothing is deleted then.
     */
    suspend fun delete(password: String): Outcome<Unit>
}
