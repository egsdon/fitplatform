package io.fitplatform.shared

import io.fitplatform.contracts.api.progress.ConsistencyDto
import io.fitplatform.contracts.api.progress.NightDto
import io.fitplatform.contracts.api.progress.ProgressDto
import io.fitplatform.contracts.api.progress.RecoveryDto
import io.fitplatform.contracts.api.progress.RecoveryWeekDto
import io.fitplatform.shared.home.Insight
import io.fitplatform.shared.home.InsightMark
import io.fitplatform.shared.home.Insights
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.insight_stress_high
import io.fitplatform.shared.resources.insight_stress_low
import io.fitplatform.shared.resources.insight_stress_medium
import io.fitplatform.shared.resources.insight_stress_rest
import io.fitplatform.shared.resources.recovery_hrv_balanced
import io.fitplatform.shared.resources.recovery_sleep_score
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class InsightsTest {
    private val today = LocalDate(2026, 12, 22)

    private fun progress(r: RecoveryDto?) = ProgressDto(
        asOf = today, weeks = emptyList(), consistency = ConsistencyDto(0, 0, 0, 0), load = emptyList(), vo2max = emptyList(), records = emptyList(), recovery = r,
    )

    @Test
    fun aCardOnlyForWhatThereIs() {
        assertTrue(Insights.of(progress(null), today).isEmpty())
        val cards = Insights.of(progress(RecoveryDto(bodyBattery = 64, steps = 12_000, stepGoal = 9_000)), today)
        assertEquals(listOf(Insight.BATTERY, Insight.STEPS), cards.map { it.insight })
        assertNull(cards.first().note, "no highest: nothing said of it")
        assertEquals(InsightMark.Level(1f), cards.last().mark, "past the goal is full")
    }

    @Test
    fun lastNightSaysItsScoreAndAnEarlierOneItsDay() {
        val night = NightDto(today, sleepSeconds = 26_100, deepSeconds = 5_000, sleepScore = 82, hrv = 52, hrvStatus = "BALANCED", hrvLow = 45, hrvHigh = 62)
        val (sleep, hrv) = Insights.of(progress(RecoveryDto(lastNight = night)), today)
        assertEquals(uiText(Res.string.recovery_sleep_score, 82), sleep.note)
        assertEquals(InsightMark.Stages(listOf(5_000, 0, 0, 0)), sleep.mark)
        assertEquals(uiText(Res.string.recovery_hrv_balanced), hrv.note)
        assertEquals(InsightMark.Between(52, 45, 62), hrv.mark)

        val yesterday = LocalDate(2026, 12, 21)
        val old = Insights.of(progress(RecoveryDto(lastNight = night.copy(date = yesterday))), today)
        assertEquals(listOf(Dates.dayWords(yesterday, today), Dates.dayWords(yesterday, today)), old.map { it.note })
    }

    @Test
    fun aTrendNeedsTwoWeeks() {
        val weeks = listOf(RecoveryWeekDto(LocalDate(2026, 12, 14), restingHr = 49), RecoveryWeekDto(LocalDate(2026, 12, 21), restingHr = 48))
        assertEquals(InsightMark.Trend(listOf(49.0, 48.0)), Insights.of(progress(RecoveryDto(restingHr = 48, weeks = weeks)), today).single().mark)
        assertNull(Insights.of(progress(RecoveryDto(restingHr = 48, weeks = weeks.take(1))), today).single().mark)
    }

    @Test
    fun stressInGarminsWords() {
        val words = listOf(25 to Res.string.insight_stress_rest, 26 to Res.string.insight_stress_low, 51 to Res.string.insight_stress_medium, 76 to Res.string.insight_stress_high)
        words.forEach { (level, word) -> assertEquals(uiText(word), Insights.stressWord(level), "$level") }
    }
}
