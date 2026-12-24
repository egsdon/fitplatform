package io.fitplatform.shared

import io.fitplatform.contracts.api.account.Terms
import io.fitplatform.domain.Account
import io.fitplatform.domain.AccountRepository
import io.fitplatform.domain.AppError
import io.fitplatform.domain.LocalFile
import io.fitplatform.domain.MorningReminder
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.ReminderSettings
import io.fitplatform.shared.legal.TermsBook
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.coroutines.test.runTest

class TermsTest {
    private class Settings : ReminderSettings {
        var agreed = 0
        override fun read() = MorningReminder()
        override fun save(reminder: MorningReminder) = Unit
        override fun termsAgreed() = agreed
        override fun setTermsAgreed(version: Int) { agreed = version }
    }

    private class Server(var version: Int = 0, var there: Boolean = true) : AccountRepository {
        var asked = 0
        private fun answer(): Outcome<Account> = if (there) Outcome.Success(Account("ada@example.com", null, Instant.DISTANT_PAST, version)) else Outcome.Failure(AppError.Network)
        override suspend fun get(): Outcome<Account> { asked++; return answer() }
        override suspend fun agree(version: Int): Outcome<Account> { if (there) this.version = version; return answer() }
        override suspend fun setPhone(phone: String?) = answer()
        override suspend fun setUsername(username: String, phone: String?) = answer()
        override suspend fun changePassword(current: String, new: String): Outcome<Unit> = Outcome.Success(Unit)
        override suspend fun export(): Outcome<LocalFile> = error("not here")
        override suspend fun delete(password: String): Outcome<Unit> = Outcome.Success(Unit)
    }

    @Test
    fun everyoneIsAskedOnce() = runTest {
        val settings = Settings()
        val server = Server()
        val book = TermsBook(settings, server)
        book.check(new = false)
        assertTrue(book.due.value)
        assertTrue(book.agree() is Outcome.Success)
        assertFalse(book.due.value)
        assertEquals(Terms.VERSION, server.version)
        val asked = server.asked
        book.check(new = false)
        assertEquals(asked, server.asked, "this phone knows by now")
        // Someone else signs in here, who agreed on another phone.
        book.forget()
        book.check(new = false)
        assertFalse(book.due.value)
        assertEquals(Terms.VERSION, settings.agreed)
    }

    @Test
    fun withoutTheServerNobodyIsHeldUpOrWavedThrough() = runTest {
        val book = TermsBook(Settings(), Server(there = false))
        book.check(new = false)
        assertFalse(book.due.value, "a run can start without a connection")
        book.check(new = true)
        assertTrue(book.due.value)
        assertTrue(book.agree() is Outcome.Failure)
        assertTrue(book.due.value)
    }
}
