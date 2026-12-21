package io.fitplatform.backend.progress

import io.fitplatform.backend.integration.garmin.GarminHealthDay
import io.fitplatform.contracts.api.progress.NightDto
import io.fitplatform.contracts.api.progress.RecoveryDto
import io.fitplatform.contracts.api.progress.RecoveryWeekDto
import java.time.DayOfWeek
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
    /**
     * [days] are Garmin's from [first] (a Monday) to [today], and [newestWeight] its newest weight at all. This week's
     * intensity minutes count from [weekStartsOn], the first day of Garmin's week, as the watch counts them.
     */
    fun build(
        today: LocalDate,
        first: LocalDate,
        days: List<GarminHealthDay>,
        newestWeight: Pair<LocalDate, Double>?,
        weekStartsOn: DayOfWeek? = null,
    ): RecoveryDto? {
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
                intensityMinutes = week.sum { it.intensityMinutes },
            )
        }.toList()
        val garminWeekStart = today.minus((today.dayOfWeek.ordinal - (weekStartsOn ?: DayOfWeek.MONDAY).ordinal + 7) % 7, DateTimeUnit.DAY)
        val garminWeek = generateSequence(garminWeekStart) { it.plus(1, DateTimeUnit.DAY) }.takeWhile { it <= today }.mapNotNull { byDay[it] }.toList()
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
            intensityMinutes = garminWeek.sum { it.intensityMinutes },
            intensityGoal = garminWeek.lastOrNull { it.intensityGoal != null }?.intensityGoal,
            weeks = weeks,
        )
    }

    private fun List<GarminHealthDay>.sum(value: (GarminHealthDay) -> Int?): Int? =
        mapNotNull(value).takeIf { it.isNotEmpty() }?.sum()

    private fun List<GarminHealthDay>.average(value: (GarminHealthDay) -> Int?): Int? =
        mapNotNull(value).takeIf { it.isNotEmpty() }?.average()?.roundToInt()
}
