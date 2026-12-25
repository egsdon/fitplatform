package io.streethold.data.repository

import io.streethold.contracts.api.account.AccountDto
import io.streethold.contracts.api.account.AccountExportDto
import io.streethold.contracts.api.account.ChangePasswordRequest
import io.streethold.contracts.api.account.UpdateAccountRequest
import io.streethold.data.api.FitApi
import io.streethold.data.auth.SessionManager
import io.streethold.domain.Account
import io.streethold.domain.AccountRepository
import io.streethold.domain.AppError
import io.streethold.domain.LocalFile
import io.streethold.domain.Outcome
import io.streethold.domain.ServerClock
import io.streethold.domain.map
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlinx.datetime.TimeZone
import kotlinx.datetime.todayIn
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.files.SystemTemporaryDirectory
import kotlin.time.Clock

class AccountRepositoryImpl(
    private val api: FitApi,
    private val session: SessionManager,
    private val io: CoroutineDispatcher,
    private val folder: Path = SystemTemporaryDirectory,
    private val clock: Clock = ServerClock,
    /** Forgets what signing out alone keeps on the phone. */
    private val forget: (userId: String) -> Unit = {},
) : AccountRepository {
    override suspend fun get(): Outcome<Account> = apiCall { api.account() }.map { it.toDomain() }

    override suspend fun setPhone(phone: String?): Outcome<Account> = apiCall { api.updateAccount(UpdateAccountRequest(phone)) }.map { it.toDomain() }

    override suspend fun setUsername(username: String, phone: String?): Outcome<Account> =
        apiCall { api.updateAccount(UpdateAccountRequest(phone, username)) }.map { it.toDomain() }

    override suspend fun agree(version: Int): Outcome<Account> = apiCall { api.agree(version) }.map { it.toDomain() }

    override suspend fun changePassword(current: String, new: String): Outcome<Unit> =
        apiCall { api.changePassword(ChangePasswordRequest(current, new, session.tokens()?.refreshToken)) }

    private fun AccountDto.toDomain() = Account(email, phone, createdAt, termsVersion, username)

    override suspend fun export(): Outcome<LocalFile> = withContext(io) {
        val name = "streethold-export-${clock.todayIn(TimeZone.currentSystemDefault())}.zip"
        val path = Path(folder, name)
        val result = apiCall { api.exportAccount(path) }
        if (result is Outcome.Failure) runCatching { SystemFileSystem.delete(path, mustExist = false) }
        result.map { LocalFile(path.toString(), name, AccountExportDto.MEDIA_TYPE) }
    }

    override suspend fun delete(password: String): Outcome<Unit> {
        val user = session.currentUserId
        val result = apiCall { api.deleteAccount(password) }
        // Not found: the account is already gone (an earlier answer was lost on the way), which is what was asked.
        if (result is Outcome.Success || (result as Outcome.Failure).error == AppError.NotFound) {
            // The server revoked every token with the account: sign out here, which also clears the offline copy.
            if (user != null) withContext(io) { forget(user) }
            session.signedOut()
            api.resetAuthCache()
            return Outcome.Success(Unit)
        }
        return result
    }
}
