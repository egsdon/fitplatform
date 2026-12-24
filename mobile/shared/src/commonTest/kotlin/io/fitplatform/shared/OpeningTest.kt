package io.fitplatform.shared

import io.fitplatform.shared.ui.OpeningFrame
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class OpeningTest {
    private val runs = (0..20).map { OpeningFrame(run = it / 20f, into = 0f) }
    private val goes = (0..20).map { OpeningFrame(run = 1f, into = it / 20f) }

    @Test
    fun itStartsAsTheBlankSignThePhoneShows() = runs.first().let {
        assertEquals(listOf(0f, 0f, 0f, 0f, 0f), listOf(it.road, it.dash(0), it.dash(1), it.dash(2), it.name))
        assertEquals(1f to 1f, it.size to it.shade)
    }

    @Test
    fun theRoadComesFirstAndItsDashesOneAfterAnother() {
        assertEquals(listOf(1f, 1f, 1f, 1f, 1f), runs.last().let { listOf(it.road, it.dash(0), it.dash(1), it.dash(2), it.name) })
        runs.forEach { assertTrue(it.road >= it.dash(0) && it.dash(0) >= it.dash(1) && it.dash(1) >= it.dash(2), "at ${it.run}") }
        runs.zipWithNext().forEach { (a, b) -> assertTrue(b.road >= a.road && b.name >= a.name && b.size == 1f && b.shade == 1f) }
    }

    @Test
    fun thenYouRunIntoTheRoadUntilOnlyTheAppIsLeft() {
        goes.zipWithNext().forEach { (a, b) -> assertTrue(b.size > a.size && b.shade <= a.shade && b.name <= a.name) }
        assertTrue(goes.first { it.shade < 1f }.name == 0f, "no name over the page")
        // The road is 13 of the sign's 108 parts wide where you run into it, and the sign 288 dp: wider than a phone.
        assertTrue(goes.first { it.shade < 0.5f }.size * 288 / 108 * 13 > 480)
        assertEquals(0f, goes.last().shade)
    }
}
