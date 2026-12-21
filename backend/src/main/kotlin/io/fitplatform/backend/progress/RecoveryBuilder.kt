package io.fitplatform.backend.progress

import io.fitplatform.backend.integration.garmin.GarminHealthDay
import io.fitplatform.contracts.api.progress.NightDto
import io.fitplatform.contracts.api.progress.RecoveryDto
import io.fitplatform.contracts.api.progress.RecoveryWeekDto
import kotlin.math.roundToInt
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toKotlinLocalDate

/**
 * Garmin's health days as Progress shows them: last night, today's Body Battery and resting heart rate, the newest
 * weight, and week by week averages of the days Garmin has. Nothing is filled in where Garmin sent nothing.
 */
object RecoveryBuilder {
    /** [days] are Garmin's from [first] (a Monday) to [today], and [newestWeight] its newest weight at all. */
    fun build(today: LocalDate, first: LocalDate, days: List<GarminHealthDay>, newestWeight: Pair<LocalDate, Double>?): RecoveryDto? {
        val byDay = days.associateBy { it.day.toKotlinLocalDate() }
        if (byDay.isEmpty() && newestWeight == null) return null
        val yesterday = today.minus(1, DateTimeUnit.DAY)
        val night = listOf(today, yesterday).firstNotNullOfOrNull { d -> byDay[d]?.takeIf { it.sleepSeconds != null || it.hrvNight != null }?.let { d to it } }
        val todays = byDay[today]
        val weeks = generateSequence(first) { it.plus(7, DateTimeUnit.DAY) }.takeWhile { it <= today }.map { start ->
            val week = (0..6).mapNotNull { byDay[start.plus(it, DateTimeUnit.DAY)] }
            RecoveryWeekDto(
                startsOn = start,
                sleepSeconds = week.average { it.sleepSeconds },
                sleepScore = week.average { it.sleepScore },
                hrv = week.average { it.hrvNight },
                restingHr = week.average { it.restingHr },
                bodyBatteryHigh = week.average { it.bodyBatteryHigh },
                weightKg = week.lastOrNull { it.weightKg != null }?.weightKg,
                steps = week.average { it.steps },
                stress = week.average { it.stressAvg },
            )
        }.toList()
        return RecoveryDto(
            lastNight = night?.let { (date, n) ->
                NightDto(
                    date = date, sleepSeconds = n.sleepSeconds, deepSeconds = n.deepSeconds, lightSeconds = n.lightSeconds,
                    remSeconds = n.remSeconds, awakeSeconds = n.awakeSeconds, sleepScore = n.sleepScore,
                    hrv = n.hrvNight, hrvStatus = n.hrvStatus, hrvLow = n.hrvBalancedLow, hrvHigh = n.hrvBalancedHigh,
                )
            },
            bodyBattery = todays?.bodyBatteryLatest,
            bodyBatteryHigh = todays?.bodyBatteryHigh,
            restingHr = todays?.restingHr ?: byDay[yesterday]?.restingHr,
            weightKg = newestWeight?.second,
            weightOn = newestWeight?.first,
            steps = todays?.steps,
            stepGoal = todays?.stepGoal,
            stress = todays?.stressAvg,
            weeks = weeks,
        )
    }

    private fun List<GarminHealthDay>.average(value: (GarminHealthDay) -> Int?): Int? =
        mapNotNull(value).takeIf { it.isNotEmpty() }?.average()?.roundToInt()
}
