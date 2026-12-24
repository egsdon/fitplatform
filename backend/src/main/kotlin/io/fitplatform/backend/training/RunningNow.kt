package io.fitplatform.backend.training

import io.fitplatform.backend.activity.ActivityRepository
import io.fitplatform.backend.activity.TimedActivity
import io.fitplatform.backend.integration.garmin.GarminHealthRepository
import io.fitplatform.backend.training.engine.EasyPace
import io.fitplatform.backend.training.engine.PaceSamples
import io.fitplatform.backend.training.engine.Paces
import io.fitplatform.backend.training.engine.PlanGenerator
import io.fitplatform.backend.training.engine.RunningFitness
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.activity.StreamMetric
import io.fitplatform.contracts.api.plan.PlanPacesDto
import io.fitplatform.contracts.api.plan.RunningHabitsDto
import io.fitplatform.contracts.api.plan.RunningZonesDto
import io.fitplatform.contracts.api.progress.EasyPaceDto
import io.fitplatform.contracts.api.progress.EasyPaceMonthDto
import java.util.UUID
import kotlin.math.roundToInt
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.daysUntil
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.minus
import kotlinx.datetime.toLocalDateTime
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

/** How someone runs now, by the last [DAYS] days. Older runs and records say how fast they were, not how fast they are. */
@Service
class RunningNow(
    private val support: TrainingSupport,
    private val activities: ActivityRepository,
    private val garminHealth: GarminHealthRepository,
    private val easyPaces: EasyPaceRepository,
) {
    /** The fitness their best recent effort shows; null without one. */
    fun best(userId: UUID, time: TrainingSupport.UserTime): RunningFitness? =
        activities.bestEffortsBetween(userId, since(time), time.now)
            .mapNotNull { RunningFitness.fromPerformance(it.type.distanceM, it.elapsedS) }.maxByOrNull { it.vo2max }

    @Transactional(readOnly = true)
    fun zones(userId: UUID): RunningZonesDto {
        val time = support.userTime(userId)
        val hr = garminHealth.hrZones(userId) ?: time.profile.maxHr?.let(HrZones::ofMax)
        return RunningZonesDto(hr?.ranges().orEmpty(), paces(userId, time, hr), habits(userId, time))
    }

    /** How much and when they ran in the [HABIT_WEEKS] weeks up to yesterday; null without a run. */
    fun habits(userId: UUID, time: TrainingSupport.UserTime): RunningHabitsDto? {
        val yesterday = time.today.minus(1, DateTimeUnit.DAY)
        val runs = support.activitiesByDay(userId, time.zone, time.today.minus(HABIT_WEEKS * 7, DateTimeUnit.DAY), yesterday)
            .mapValues { (_, day) -> day.filter { it.summary.sport == Sport.RUNNING }.map(::seconds) }.filterValues { it.isNotEmpty() }
        if (runs.isEmpty()) return null
        fun week(day: LocalDate) = day.daysUntil(yesterday) / 7
        val longest = runs.entries.groupBy { week(it.key) }.values.map { week -> week.maxBy { it.value.max() }.key.dayOfWeek.isoDayNumber }.groupingBy { it }.eachCount()
        return RunningHabitsDto(
            weeklySeconds = (runs.values.sumOf { it.sum() } / HABIT_WEEKS).roundToInt(),
            longestRunSeconds = runs.values.maxOf { it.max() }.roundToInt(),
            runsPerWeek = (runs.values.sumOf { it.size } / HABIT_WEEKS.toDouble()).roundToInt(),
            runDays = runs.keys.groupBy({ it.dayOfWeek.isoDayNumber }, ::week).filterValues { it.distinct().size >= 2 }.keys.sorted(),
            // A day it was in one week only is chance, not a habit.
            longRunDay = longest.filterValues { it >= 2 }.entries.sortedByDescending { it.key }.maxByOrNull { it.value }?.key,
        )
    }

    /** Running time in each of the [weeks] whole weeks before this one, the oldest first. */
    fun weeks(userId: UUID, time: TrainingSupport.UserTime, weeks: Int): List<Int> {
        val monday = PlanGenerator.monday(time.today)
        val from = monday.minus(weeks * 7, DateTimeUnit.DAY)
        val runs = support.activitiesByDay(userId, time.zone, from, monday.minus(1, DateTimeUnit.DAY))
        return (0 until weeks).map { w ->
            runs.filterKeys { from.daysUntil(it) / 7 == w }.values.flatten().filter { it.summary.sport == Sport.RUNNING }.sumOf(::seconds).roundToInt()
        }
    }

    private fun seconds(run: TimedActivity): Double = run.timerS ?: run.summary.elapsedS ?: 0.0

    /**
     * Tempo and intervals from the best recent effort. Easy is what easy runs were run at, by heart rate; where those
     * don't show it, or it isn't slower than tempo, it comes from the effort too. To five seconds: closer would only look exact.
     */
    private fun paces(userId: UUID, time: TrainingSupport.UserTime, hr: HrZones?): PlanPacesDto? {
        val fromEffort = Paces.of(best(userId, time) ?: return null)
        val easy = hr?.let { zones ->
            EasyPace.of(activities.outdoorRunIds(userId, since(time), time.now).mapNotNull(::samples), zones.low(2), zones.low(3))
        }?.takeIf { it >= fromEffort.tempo + EASY_SLOWER }
        fun rounded(seconds: Double) = ((seconds / 5).roundToInt() * 5).coerceIn(Paces.RANGE)
        return PlanPacesDto(rounded(easy ?: fromEffort.easy.toDouble()), rounded(fromEffort.tempo.toDouble()), rounded(fromEffort.interval.toDouble()))
    }

    /**
     * The pace of easy running in each of the last [MONTHS] months, all at the heart rate that is zone 2 now, so that
     * they compare. A month with too little easy running is left out; null without two months to compare. Each run is
     * read once and its pace kept.
     */
    @Transactional
    fun easyPace(userId: UUID, time: TrainingSupport.UserTime): EasyPaceDto? {
        val zones = garminHealth.hrZones(userId) ?: time.profile.maxHr?.let(HrZones::ofMax) ?: return null
        val (from, until) = zones.low(2) to zones.low(3)
        val thisMonth = LocalDate(time.today.year, time.today.month, 1)
        val runs = activities.outdoorRuns(userId, thisMonth.minus(MONTHS - 1, DateTimeUnit.MONTH).atStartOfDayIn(time.zone), time.now)
        val kept = easyPaces.kept(userId, from, until)
        val easy = runs.mapNotNull { (id, startAt) ->
            val run = if (id in kept) kept[id] else samples(id)?.let { EasyPace.run(it, from, until) }.also { easyPaces.keep(id, from, until, it) }
            run?.let { startAt.toLocalDateTime(time.zone).date to it }
        }
        val months = easy.groupBy({ (day, _) -> LocalDate(day.year, day.month, 1) }, { it.second }).toSortedMap().mapNotNull { (month, all) ->
            EasyPace.middle(all)?.let { EasyPaceMonthDto(month, it.roundToInt(), all.size) }
        }
        return if (months.size < 2) null else EasyPaceDto(from, until - 1, months)
    }

    private fun samples(run: UUID): PaceSamples? {
        val s = activities.streams(run, setOf(StreamMetric.TIME_OFFSET, StreamMetric.HR, StreamMetric.SPEED)).associate { it.metric to it.values }
        return PaceSamples(s[StreamMetric.TIME_OFFSET] ?: return null, s[StreamMetric.HR] ?: return null, s[StreamMetric.SPEED] ?: return null)
    }

    private fun since(time: TrainingSupport.UserTime) = time.today.minus(DAYS, DateTimeUnit.DAY).atStartOfDayIn(time.zone)

    companion object {
        const val DAYS = 42

        /** What someone does in a usual week shows in the last four. */
        const val HABIT_WEEKS = 4

        /** How far back easy running is compared, this month included. */
        const val MONTHS = 12

        /** Seconds per km that easy has to be slower than tempo to be believed. */
        const val EASY_SLOWER = 20
    }
}
