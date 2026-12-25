package io.fitplatform.contracts.rank

import kotlin.math.roundToInt
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.minus
import kotlinx.datetime.plus

/** What of a run counts for points: the day it began where it was run, its whole minutes, and what those are worth. */
data class PointRun(val day: LocalDate, val minutes: Int, val points: Int = minutes) {
    companion object {
        /** World records are run at less, whatever the distance from 5 km on: anything faster was a ride or a drive. */
        const val FASTEST_MPS = 6.7

        /** 6:30 a kilometre: up to here a minute is a point, so that easy runs keep theirs. */
        const val EASY_MPS = 1000.0 / 390
        const val MOST_A_MINUTE = 2.0

        /** Faster than [EASY_MPS], a minute is worth as much more as it goes further, up to double at 3:15 a kilometre. */
        fun worth(minutes: Int, avgSpeedMps: Double?): Int = (minutes * ((avgSpeedMps ?: 0.0) / EASY_MPS).coerceIn(1.0, MOST_A_MINUTE)).roundToInt()

        /** Null for one that counts for nothing. */
        fun of(start: LocalDateTime, movingS: Double?, elapsedS: Double?, avgSpeedMps: Double?): PointRun? {
            val minutes = ((movingS ?: elapsedS ?: 0.0) / 60).toInt()
            if (minutes <= 0 || (avgSpeedMps ?: 0.0) > FASTEST_MPS) return null
            return PointRun(start.date, minutes, worth(minutes, avgSpeedMps))
        }
    }
}

/**
 * A point or more for each whole minute run, see [PointRun.worth], each for [DAYS] days. The phone and the server both
 * count here, so that a rank and its place in town always agree.
 */
class Points(runs: List<PointRun>) {
    private val byDay: Map<LocalDate, Int> = runs.groupingBy { it.day }.fold(0) { sum, run -> sum + run.points }

    /** Those of the last [DAYS] days. */
    fun on(day: LocalDate): Int = (0 until DAYS).sumOf { byDay[day.minus(DatePeriod(days = it))] ?: 0 }

    /**
     * What a rank goes by: with a run in the last [HOLDS_DAYS] days, the most there were on any of the last [DAYS]. So a
     * rank doesn't fall on the day an old run stops counting, but after a week without running; and it doesn't stay for
     * ever with a few minutes a week.
     */
    fun held(day: LocalDate): Int {
        val runs = (0..HOLDS_DAYS).any { day.minus(DatePeriod(days = it)) in byDay }
        return if (runs) (0 until DAYS).maxOf { on(day.minus(DatePeriod(days = it))) } else on(day)
    }

    /** The most there ever were on a day; null without a run. */
    fun most(): Int? = byDay.keys.maxOfOrNull(::on)

    /** The first day with at least [points]. */
    fun firstWith(points: Int): LocalDate? = byDay.keys.sorted().firstOrNull { on(it) >= points }

    /** Those of [day]'s week up to it, Monday first. */
    fun week(day: LocalDate): Int {
        val monday = monday(day)
        return byDay.entries.sumOf { (on, points) -> if (on in monday..day) points else 0 }
    }

    companion object {
        const val DAYS = 28

        /** So long without a run, and a rank stays. */
        const val HOLDS_DAYS = 7

        /** Runs older than this change nothing about today's points and rank, nor about the points of the four weeks before this one. */
        const val LOOKS_BACK_DAYS = 2 * DAYS

        fun monday(day: LocalDate): LocalDate = day.minus(DatePeriod(days = day.dayOfWeek.isoDayNumber - 1))
    }
}
