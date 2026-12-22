package io.fitplatform.shared

import androidx.compose.ui.unit.IntSize
import io.fitplatform.domain.ActivitySummary
import io.fitplatform.domain.NoteStyle
import io.fitplatform.shared.activities.sentSize
import io.fitplatform.shared.reminders.Jokes
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.datetime.TimeZone

class RunStoryTest {
    @Test
    fun aPhotoIsSentNoLargerThanItNeedsToBeAndNeverStretched() {
        assertEquals(IntSize(1280, 960), sentSize(4000, 3000))
        assertEquals(IntSize(960, 1280), sentSize(1200, 1600))
        assertEquals(IntSize(800, 600), sentSize(800, 600))
        assertEquals(IntSize(1280, 1), sentSize(9000, 3))
    }

    @Test
    fun aJokeFitsTheRunAndStaysTheSame() {
        val zone = TimeZone.UTC
        // Ids are tried until one gets a joke of its own kind: some runs get one that fits any.
        fun kinds(change: ActivitySummary.() -> ActivitySummary) =
            (1..30).mapNotNull { Jokes.after(NoteStyle.ROAST, aRun("r$it", "2026-12-15T10:00:00Z").change(), zone) }.map { (it as UiText.OneOf).res.key }.toSet()
        assertEquals(setOf("joke_after_roast", "joke_treadmill_roast"), kinds { copy(distanceM = 6000.0, subSport = "TREADMILL") })
        assertEquals(setOf("joke_after_roast", "joke_long_roast"), kinds { copy(distanceM = 21_000.0) })
        assertEquals(setOf("joke_after_roast", "joke_short_roast"), kinds { copy(distanceM = 3000.0) })
        assertEquals(setOf("joke_after_roast"), kinds { copy(distanceM = 8000.0) })

        val run = aRun("r", "2026-12-15T10:00:00Z")
        assertNull(Jokes.after(NoteStyle.PLAIN, run, zone))
        assertEquals(assertNotNull(Jokes.after(NoteStyle.FUNNY, run, zone)).english(), Jokes.after(NoteStyle.FUNNY, run, zone)?.english())
        // Every list has words, and none is so long that a phone cuts it off.
        EnglishStrings.arrays.forEach { (name, jokes) -> assertTrue(jokes.isNotEmpty() && jokes.all { it.length in 5..60 }, name) }
    }
}
