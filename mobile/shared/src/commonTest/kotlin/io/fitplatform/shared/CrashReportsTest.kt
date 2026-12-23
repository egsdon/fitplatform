package io.fitplatform.shared

import io.fitplatform.contracts.api.CrashReportRequest
import io.fitplatform.domain.AppError
import io.fitplatform.domain.CrashRepository
import io.fitplatform.domain.CrashSettings
import io.fitplatform.domain.Outcome
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest

class CrashReportsTest {
    private val file = object : CrashFile {
        var text: String? = null
        override fun read() = text
        override fun write(text: String) { this.text = text }
        override fun delete() { text = null }
    }
    private val settings = object : CrashSettings { override var send = true }
    private val got = mutableListOf<CrashReportRequest>()
    private var answer: Outcome<Unit> = Outcome.Success(Unit)
    private val server = object : CrashRepository {
        override suspend fun send(report: CrashReportRequest) = answer.also { got += report }
    }

    private fun TestScope.reports() = CrashReports(file, settings, server, StandardTestDispatcher(testScheduler))
    private fun crash() = file.write(CrashReports.words(IllegalStateException("for ana@example.com", NullPointerException("secret")), "ANDROID", "0.3.0", "Android 14", "Pixel 8") { listOf("a.b(C.kt:1)") })

    @Test
    fun it_says_where_and_never_what_was_in_it() = runTest {
        crash()
        assertFalse("ana@example.com" in assertNotNull(file.text) || "secret" in file.text!!)
        reports().send()
        val r = got.single()
        assertEquals("NullPointerException", r.error, "what began it")
        assertTrue("a.b(C.kt:1)" in r.stack && "IllegalStateException" in r.stack)
        assertNull(file.text)
        reports().send()
        assertEquals(1, got.size)
    }

    @Test
    fun it_waits_for_a_connection_and_goes_away_when_not_wanted() = runTest {
        crash()
        answer = Outcome.Failure(AppError.Network)
        reports().send()
        assertNotNull(file.text)
        settings.send = false
        reports().send()
        assertEquals(1, got.size)
        assertNull(file.text)
    }
}
