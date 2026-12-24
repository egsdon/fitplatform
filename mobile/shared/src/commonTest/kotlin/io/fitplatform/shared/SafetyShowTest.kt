package io.fitplatform.shared

import io.fitplatform.contracts.api.safety.ReportReason
import io.fitplatform.contracts.api.safety.SafetyRunRequest
import io.fitplatform.domain.AppError
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.RecordSettings
import io.fitplatform.domain.RunCue
import io.fitplatform.domain.SafetyRepository
import io.fitplatform.domain.Strap
import io.fitplatform.shared.record.SafetyShow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class SafetyShowTest {
    private val start = Instant.parse("2026-12-23T07:00:00Z")
    private val done = Instant.parse("2026-12-23T07:30:00Z")
    private var error: AppError? = null
    private val told = mutableListOf<SafetyRunRequest>()
    private val safety = object : SafetyRepository {
        override suspend fun blocked() = error("unused")
        override suspend fun block(person: String) = error("unused")
        override suspend fun unblock(person: String) = error("unused")
        override suspend fun report(person: String, comment: String?, reason: ReportReason) = error("unused")
        override suspend fun tell(run: SafetyRunRequest): Outcome<Unit> = error?.let { Outcome.Failure(it) } ?: Outcome.Success(Unit).also { told += run }
    }
    private val settings = object : RecordSettings {
        override var cue = RunCue.OFF
        override var strap: Strap? = null
        override var live = false
        override var autoPause = false
        override var safetyOwed: SafetyRunRequest? = null
    }

    @Test
    fun theEndIsToldOnceThereIsAConnectionAndWithoutAPlace() = runTest {
        val show = SafetyShow(safety, settings, backgroundScope) { SafetyRunRequest(start, 3000.0, 1000, 44.8, 10.3) }
        runCurrent()
        advanceTimeBy(61_000)
        assertEquals(2, told.size)
        error = AppError.Network
        show.end(done)
        runCurrent()
        assertEquals(done, settings.safetyOwed?.doneAt)
        error = null
        advanceTimeBy(61_000)
        assertNull(settings.safetyOwed)
        assertEquals(SafetyRunRequest(start, 3000.0, 1000, doneAt = done), told.last())
        assertEquals(3, told.size)
    }

    @Test
    fun anEndIsOwedUntilTheServerAnswers() = runTest {
        settings.safetyOwed = SafetyRunRequest(start, 1.0, 1, doneAt = done)
        error = AppError.Server(503, null)
        assertFalse(SafetyShow.settle(safety, settings))
        // The link is gone: nobody to tell.
        error = AppError.NotFound
        assertTrue(SafetyShow.settle(safety, settings))
        assertNull(settings.safetyOwed)
    }
}
