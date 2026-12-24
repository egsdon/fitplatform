package io.fitplatform.shared.calendar

import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.contracts.units.Units
import io.fitplatform.designsystem.HouseTime
import io.fitplatform.domain.CalendarDay
import io.fitplatform.domain.CalendarWeek
import io.fitplatform.domain.PlanSummary
import io.fitplatform.domain.PlannedWorkout
import io.fitplatform.shared.UiText
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.plan_run_of
import io.fitplatform.shared.resources.plan_week_planned
import io.fitplatform.shared.resources.plan_week_run
import io.fitplatform.shared.resources.plan_week_run_of
import io.fitplatform.shared.uiText
import kotlin.math.roundToInt
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.plus

/** What stands on a day of the week's street. */
internal sealed interface Plot {
    /** A run: a window for each kilometre of [plannedM], lit as far as [ranM]. */
    data class Run(val plannedM: Double?, val ranM: Double) : Plot

    /** A run whose distance isn't known. */
    data class Timed(val seconds: Int, val done: Boolean) : Plot
    data class Other(val sport: Sport, val done: Boolean) : Plot
    data object Rest : Plot
    data object Nothing : Plot
}

internal data class StreetDay(val date: LocalDate, val plot: Plot, val time: HouseTime, val day: CalendarDay?)

/** The seven days from [monday] as a street. Only days of the [plan] can be days of rest. */
internal fun weekStreet(monday: LocalDate, week: CalendarWeek?, today: LocalDate, plan: PlanSummary?): List<StreetDay> {
    // A run that did another day's workout stands there, not on its own day too.
    val doneBy = week?.days.orEmpty().flatMap { d -> d.workouts.mapNotNull { w -> w.completedActivityId?.let { it to d.date } } }.toMap()
    return (0 until 7).map { i ->
        val date = monday.plus(DatePeriod(days = i))
        val day = week?.days?.firstOrNull { it.date == date }
        val time = if (date < today) HouseTime.PAST else if (date == today) HouseTime.TODAY else HouseTime.COMING
        StreetDay(date, day?.let { d -> plot(d.copy(activities = d.activities.filter { (doneBy[it.id] ?: date) == date }), today, plan) } ?: Plot.Nothing, time, day)
    }
}

private fun plot(day: CalendarDay, today: LocalDate, plan: PlanSummary?): Plot {
    fun done(w: PlannedWorkout) = TrainingFormat.state(w, today) == WorkoutState.DONE
    val (asked, others) = day.workouts.partition { it.definition.sport == Sport.RUNNING }
    val runs = day.activities.filter { it.sport == Sport.RUNNING }
    val here = runs.map { it.id }.toSet()
    val elsewhere = asked.filter { done(it) && it.completedActivityId !in here }.mapNotNull { it.compliance }.takeIf { runs.isEmpty() }.orEmpty()
    val ranM = runs.sumOf { it.distanceM ?: 0.0 } + elsewhere.sumOf { it.distanceMeters ?: 0.0 }
    val ranS = (runs.sumOf { it.movingS ?: it.elapsedS ?: 0.0 } + elsewhere.sumOf { it.durationSeconds ?: 0.0 }).roundToInt()
    val meters = asked.map { it.estimate.distanceMeters ?: 0 }
    val plannedM = if (meters.isEmpty() || 0 in meters) null else meters.sum().toDouble()
    val did = day.activities.firstOrNull()
    return when {
        ranM > 0 -> Plot.Run(plannedM, ranM)
        ranS > 0 -> Plot.Timed(ranS, true)
        plannedM != null -> Plot.Run(plannedM, 0.0)
        asked.isNotEmpty() -> Plot.Timed(asked.sumOf { it.estimate.durationSeconds ?: 0 }, asked.all(::done))
        did != null -> Plot.Other(did.sport, true)
        others.isNotEmpty() -> others.first().let { Plot.Other(it.definition.sport, done(it)) }
        day.restDay || plan != null && day.date in plan.startDate..plan.endDate -> Plot.Rest
        else -> Plot.Nothing
    }
}

/** "6", "6.2": a day's distance without its unit. */
internal fun dayNumber(meters: Double, units: UnitSystem): String {
    val tenths = (meters / (if (units == UnitSystem.IMPERIAL) Units.METERS_PER_MILE else Units.METERS_PER_KM) * 10).roundToInt()
    return if (tenths % 10 == 0 || tenths >= 100) "${(tenths / 10.0).roundToInt()}" else "${tenths / 10}.${tenths % 10}"
}

/** "14 of 34 km this week"; "34 km planned" for a week still to come. Null when nothing is planned and nothing was run. */
internal fun weekLine(week: CalendarWeek, today: LocalDate, units: UnitSystem): UiText? {
    val (planned, actual) = week.planned to week.actual
    val all = if (planned.seconds > 0 || planned.meters > 0) volumeWords(planned, units) else null
    if (week.startsOn > today) return all?.let { uiText(Res.string.plan_week_planned, it) }
    val now = week.startsOn.daysUntil(today) < 7
    if (all == null) return if (actual.seconds > 0 || actual.meters > 0) volumeWords(actual, units)?.let { if (now) uiText(Res.string.plan_week_run, it) else it } else null
    // Kilometres of kilometres, hours of hours.
    val run = if (planned.meters > 0) UiText.Plain(dayNumber(actual.meters.toDouble(), units)) else TrainingFormat.hoursMinutes(actual.seconds)
    return uiText(if (now) Res.string.plan_week_run_of else Res.string.plan_run_of, run, all)
}

/** A week still to come: how big each day is next to the biggest of them all, and the day of the race. */
internal data class AheadWeek(val monday: LocalDate, val days: List<Float>, val race: Int?, val volume: UiText?)

/** How many weeks are seen up the road. */
internal const val AHEAD = 4

/** The plan's weeks after the one on screen, as far as they are known. */
internal fun upTheRoad(s: CalendarUiState): List<AheadWeek> {
    val plan = s.currentPlan ?: return emptyList()
    val weeks = aheadMondays(s.weekStart, plan).mapNotNull { s.weeks[it] }
    val sizes = weeks.map { w -> w.days.map { d -> d.workouts.sumOf { it.estimate.durationSeconds ?: 0 } } }
    val most = sizes.maxOfOrNull { it.max() }?.coerceAtLeast(1) ?: return emptyList()
    return weeks.mapIndexed { i, w ->
        AheadWeek(w.startsOn, sizes[i].map { it.toFloat() / most }, plan.raceDate?.let { w.startsOn.daysUntil(it) }?.takeIf { it in 0..6 }, volumeWords(w.planned, s.units).takeIf { w.planned.seconds > 0 || w.planned.meters > 0 })
    }
}

internal fun aheadMondays(monday: LocalDate, plan: PlanSummary): List<LocalDate> = (1..AHEAD).map { monday.plus(DatePeriod(days = 7 * it)) }.filter { it <= plan.endDate }
