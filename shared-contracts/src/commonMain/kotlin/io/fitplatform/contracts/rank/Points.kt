package io.fitplatform.contracts.rank

import kotlin.math.roundToInt
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.minus
import kotlinx.datetime.plus

/** What of a run counts for points: the day and hour it began where it was run, its whole minutes, and what those are worth. */
data class PointRun(val day: LocalDate, val hour: Int, val minutes: Int, val points: Int = minutes) {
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
            return PointRun(start.date, start.hour, minutes, worth(minutes, avgSpeedMps))
        }
    }
}

enum class ChallengeKind {
    /** Run on so many days. */
    DAYS,
    /** So many minutes in the whole week. */
    MINUTES,
    /** One run of so many minutes. */
    LONG,
    /** A run begun before [Challenges.EARLY] in the morning. */
    EARLY,
    /** A run on Saturday or Sunday. */
    WEEKEND,
    /** A run begun after [Challenges.LATE] in the evening. */
    LATE,
}

/** [done] of [goal]; [doneOn] is the day it was reached. */
data class Challenge(val kind: ChallengeKind, val goal: Int, val done: Int, val doneOn: LocalDate?)

/**
 * Three a week, Monday to Sunday, worked out from the runs alone. How much they ask for comes from the four weeks
 * before, so they fit whoever is running, and never more than that person's usual week.
 */
object Challenges {
    const val POINTS = 15
    const val EARLY = 8
    const val LATE = 18

    /** The first week with any: earlier runs keep the points they had. */
    val START = LocalDate(2026, 12, 21)

    private val THIRD = listOf(ChallengeKind.EARLY, ChallengeKind.WEEKEND, ChallengeKind.LATE)

    fun monday(day: LocalDate): LocalDate = day.minus(DatePeriod(days = day.dayOfWeek.isoDayNumber - 1))

    /** Those of the week that begins on [monday]. */
    fun of(runs: List<PointRun>, monday: LocalDate): List<Challenge> {
        val from = monday.minus(DatePeriod(days = WEEKS * 7))
        val before = runs.filter { it.day >= from && it.day < monday }
        val end = monday.plus(DatePeriod(days = 7))
        val week = runs.filter { it.day >= monday && it.day < end }.sortedWith(compareBy({ it.day }, { it.hour }))
        val number = (monday.toEpochDays() / 7).toInt()
        val second = if (number % 2 == 0) ChallengeKind.MINUTES else ChallengeKind.LONG
        return listOf(ChallengeKind.DAYS, second, THIRD[number % THIRD.size]).map { kind ->
            when (kind) {
                ChallengeKind.DAYS -> {
                    val days = week.map { it.day }.distinct()
                    reached(kind, (before.distinctBy { it.day }.size / WEEKS).coerceIn(2, 5), days.size) { goal -> days[goal - 1] }
                }
                ChallengeKind.MINUTES -> {
                    var sum = 0
                    val sums = week.map { r -> sum += r.minutes; r.day to sum }
                    reached(kind, (before.sumOf { it.minutes } / WEEKS / 10 * 10).coerceIn(40, 400), sum) { goal -> sums.first { it.second >= goal }.first }
                }
                ChallengeKind.LONG -> reached(kind, ((before.maxOfOrNull { it.minutes } ?: 0) * 9 / 10 / 5 * 5).coerceIn(20, 90), week.maxOfOrNull { it.minutes } ?: 0) { goal ->
                    week.first { it.minutes >= goal }.day
                }
                ChallengeKind.EARLY -> once(kind, week.firstOrNull { it.hour in 4 until EARLY })
                ChallengeKind.LATE -> once(kind, week.firstOrNull { it.hour >= LATE })
                ChallengeKind.WEEKEND -> once(kind, week.firstOrNull { it.day.dayOfWeek == DayOfWeek.SATURDAY || it.day.dayOfWeek == DayOfWeek.SUNDAY })
            }
        }
    }

    private fun once(kind: ChallengeKind, run: PointRun?) = Challenge(kind, 1, if (run == null) 0 else 1, run?.day)

    private fun reached(kind: ChallengeKind, goal: Int, done: Int, on: (Int) -> LocalDate) =
        Challenge(kind, goal, done.coerceAtMost(goal), if (done >= goal) on(goal) else null)

    private const val WEEKS = 4
}

/**
 * A point or more for each whole minute run, see [PointRun.worth], and [Challenges.POINTS] for each challenge done, each for [DAYS] days or until its season ends. The phone and
 * the server both count here, so that a rank and its place in town always agree.
 */
class Points(runs: List<PointRun>, today: LocalDate) {
    private val byDay = HashMap<LocalDate, Int>()

    init {
        for (r in runs) add(r.day, r.points)
        var monday = Challenges.START
        while (monday <= today) {
            for (c in Challenges.of(runs, monday)) c.doneOn?.let { add(it, Challenges.POINTS) }
            monday = monday.plus(DatePeriod(days = 7))
        }
    }

    private fun add(day: LocalDate, points: Int) {
        byDay[day] = (byDay[day] ?: 0) + points
    }

    /** Those of the last [DAYS] days, of [day]'s own [Season] only. */
    fun on(day: LocalDate): Int {
        val start = Season.of(day).start
        return (0 until DAYS).map { day.minus(DatePeriod(days = it)) }.sumOf { if (it < start) 0 else byDay[it] ?: 0 }
    }

    /** The most there were on any day of each season with a run, the newest first. */
    fun bySeason(): List<Pair<Season, Int>> = byDay.keys.groupBy(Season::of).map { (season, days) -> season to days.maxOf(::on) }.sortedByDescending { it.first.start }

    /** Those of [day]'s week up to it, Monday first. */
    fun week(day: LocalDate): Int {
        val monday = Challenges.monday(day)
        return byDay.entries.sumOf { (on, points) -> if (on in monday..day) points else 0 }
    }

    companion object {
        const val DAYS = 28

        /** Runs older than this change nothing about today's points. */
        const val LOOKS_BACK_DAYS = 70
    }
}
