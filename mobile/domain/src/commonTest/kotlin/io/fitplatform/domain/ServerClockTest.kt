package io.fitplatform.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

class ServerClockTest {
    private val real = Instant.parse("2026-12-22T18:00:00Z")
    private var phoneSays = real + 3.hours
    private val clock = CorrectedClock(object : Clock {
        override fun now() = phoneSays
    })
    private val saved = mutableListOf<Duration>()

    @Test
    fun aFastPhoneIsPutRightAndItsAlarmsAreSetByItsOwnClock() {
        clock.onChange = { saved += it }
        assertEquals(phoneSays, clock.now(), "nothing heard yet")
        clock.heard(real)
        assertEquals(real, clock.now())
        assertEquals(phoneSays + 1.hours, clock.phoneTime(real + 1.hours))

        // Later answers that take a moment longer change nothing and save nothing.
        phoneSays += 40.seconds
        clock.heard(real + 35.seconds)
        assertEquals(listOf(-3.hours), saved)

        // The phone's clock is put right: the next answer says so.
        phoneSays = real + 60.seconds
        clock.heard(real + 58.seconds)
        assertEquals(phoneSays, clock.now())
        assertEquals(listOf(-3.hours, Duration.ZERO), saved)
    }

    @Test
    fun aRightPhoneKeepsItsOwnTime() {
        phoneSays = real + 20.seconds
        clock.heard(real)
        assertEquals(phoneSays, clock.now())
    }

    @Test
    fun aClockThatWasSetIsBelievedUntilTheServerAnswers() {
        clock.heard(real)
        phoneSays = real
        clock.forget()
        assertEquals(real, clock.now())
    }
}
