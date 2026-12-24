package io.fitplatform.shared

import io.fitplatform.shared.calendar.PlanWords
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertIsNot

class PlanWordsTest {
    /** One of each name and note the server's planner writes. */
    private val names = listOf(
        "Easy run", "Easy run + strides", "Long run", "Long run, last 20 min at half marathon effort", "Tempo 20 min", "Threshold 3 × 10 min",
        "Intervals 5 × 3 min", "Hills 8 × 45 s", "Fast repeats 10 × 30 s", "4 × 5 min at race pace", "Sharpen 4 × 1:30", "5K race", "10K race", "Half marathon", "Marathon",
        "Run 25 min", "Walk and run 6 × 1 min", "Your first 5K", "Strength: squats", "Strength: lunges",
    )
    private val notes = listOf(
        "Quick and relaxed, not a sprint", "Walk or jog", "Uphill, strong and upright. No hill: run it quick on the flat", "Jog back down",
        "Move, no weights", "Squats", "Romanian deadlifts", "Calf raises", "Plank", "Pogo jumps", "Split squats, each leg", "Hip thrusts",
        "Side plank, change sides halfway", "Pick a weight you could lift two more times. Run first if there is a run that day.",
    )

    @Test
    fun whatTheServerWritesIsKnownAndReadsTheSameInEnglish() {
        for (n in names) assertIs<UiText.Of>(PlanWords.name(n), n)
        for (n in notes) assertIsNot<UiText.Plain>(PlanWords.note(n), n)
        assertEquals(names, names.map { PlanWords.name(it).english() })
        assertEquals(notes, notes.map { PlanWords.note(it).english() })
    }

    @Test
    fun yourOwnWordsStayAsTheyAre() {
        for (n in listOf("Tempo with Ana", "Runs", "Hills at home", "easy")) assertEquals(UiText.Plain(n), PlanWords.name(n))
        assertEquals(UiText.Plain("Squats, slowly"), PlanWords.note("Squats, slowly"))
    }
}
