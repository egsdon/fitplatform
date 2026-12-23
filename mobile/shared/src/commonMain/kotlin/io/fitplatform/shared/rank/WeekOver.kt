package io.fitplatform.shared.rank

import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.rank.Points
import io.fitplatform.domain.ActivityRepository
import io.fitplatform.domain.ActivitySummary
import io.fitplatform.domain.ReminderSettings
import io.fitplatform.domain.ServerClock
import io.fitplatform.shared.activities.ActivityFormat
import io.fitplatform.shared.calendar.TrainingFormat
import kotlin.time.Clock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.todayIn

/** A week that is over: what was run on each of its days, and what the week before had. */
data class WeekOver(val monday: LocalDate, val days: List<Double>, val runs: Int, val seconds: Double, val points: Int, val longest: ActivitySummary, val before: Double) {
    val meters: Double get() = days.sum()

    companion object {
        /** Home speaks of it from Monday to Wednesday. */
        const val NEWS_DAYS = 3

        /** Null for a week without a run. */
        fun of(all: List<ActivitySummary>, monday: LocalDate, zone: TimeZone): WeekOver? {
            fun day(a: ActivitySummary) = ActivityFormat.localStart(a.startAt, a.utcOffsetS, zone).date
            val runs = all.filter { it.sport == Sport.RUNNING }
            val its = runs.filter { TrainingFormat.monday(day(it)) == monday }.ifEmpty { return null }
            val sunday = monday.plus(DatePeriod(days = 6))
            val last = monday.minus(DatePeriod(days = 7))
            return WeekOver(
                monday, (0..6).map { d -> its.filter { day(it) == monday.plus(DatePeriod(days = d)) }.sumOf { it.distanceM ?: 0.0 } }, its.size, its.sumOf { it.movingS ?: it.elapsedS ?: 0.0 },
                Points(RankMath.counted(runs, zone), sunday).week(sunday), its.maxBy { it.distanceM ?: 0.0 }, runs.filter { TrainingFormat.monday(day(it)) == last }.sumOf { it.distanceM ?: 0.0 },
            )
        }
    }
}

/** The week that ended last, news until its page was opened. */
class WeekBook(
    private val activities: ActivityRepository,
    private val settings: ReminderSettings,
    private val clock: Clock = ServerClock,
    private val zone: () -> TimeZone = { TimeZone.currentSystemDefault() },
) {
    private val seen = MutableStateFlow(settings.weekSeen())
    private fun thisMonday() = TrainingFormat.monday(clock.todayIn(zone()))

    /** The Monday of the week that ended last. */
    fun last(): LocalDate = thisMonday().minus(DatePeriod(days = 7))

    fun observe(monday: LocalDate): Flow<WeekOver?> = activities.observe(Sport.RUNNING).map { WeekOver.of(it, monday, zone()) }.distinctUntilChanged().flowOn(Dispatchers.Default)

    fun news(): Flow<WeekOver?> = combine(activities.observe(Sport.RUNNING), seen) { runs, seen ->
        val last = last()
        if (seen == last || clock.todayIn(zone()) >= thisMonday().plus(DatePeriod(days = WeekOver.NEWS_DAYS))) null else WeekOver.of(runs, last, zone())
    }.distinctUntilChanged().flowOn(Dispatchers.Default)

    fun see(monday: LocalDate) {
        if (monday == last()) keep(monday)
    }

    /** Signed out. */
    fun forget() = keep(null)

    private fun keep(monday: LocalDate?) {
        seen.value = monday
        settings.seeWeek(monday)
    }
}
