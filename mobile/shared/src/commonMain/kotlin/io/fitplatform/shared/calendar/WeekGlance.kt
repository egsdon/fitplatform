package io.fitplatform.shared.calendar

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.contracts.units.Units
import io.fitplatform.designsystem.DayCircle
import io.fitplatform.designsystem.DayState
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.TightText
import io.fitplatform.domain.CalendarDay
import io.fitplatform.domain.CalendarWeek
import io.fitplatform.domain.PlannedWorkout
import io.fitplatform.domain.Volume
import io.fitplatform.shared.UiText
import io.fitplatform.shared.activities.ActivityFormat
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.home_planned_week
import io.fitplatform.shared.resources.home_rest_short
import io.fitplatform.shared.resources.home_this_week_small
import io.fitplatform.shared.resources.home_to_go
import io.fitplatform.shared.resources.home_week_done
import io.fitplatform.shared.resources.week_of_planned
import io.fitplatform.shared.resources.week_planned
import io.fitplatform.shared.resources.week_planned_time
import io.fitplatform.shared.resources.week_ran
import io.fitplatform.shared.resources.week_ran_past
import io.fitplatform.shared.uiText
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import kotlin.math.roundToInt

/** A day of a week at a glance: how it stands, and how far it went or is meant to go. */
internal data class DayGlance(
    val date: LocalDate,
    val state: DayState,
    /** "8.2", "48 min"; null when there is nothing to say. */
    val value: UiText?,
    /** How long it took, or is planned to take. */
    val seconds: Int,
    /** Whether nothing was done and nothing is planned. */
    val empty: Boolean,
)

internal fun dayGlance(day: CalendarDay, today: LocalDate, units: UnitSystem): DayGlance {
    val states = day.workouts.map { it to TrainingFormat.state(it, today) }
    val toDo = states.filter { it.second == WorkoutState.PLANNED }.map { it.first }
    val done = states.filter { it.second == WorkoutState.DONE }.map { it.first }
    // A week counts running; a day without any shows what else was done.
    val activities = day.activities.filter { it.sport == Sport.RUNNING }.ifEmpty { day.activities }
    val did = activities.isNotEmpty() || done.isNotEmpty()
    val state = when {
        day.date == today && (toDo.isNotEmpty() || !did) -> DayState.TODAY
        did -> DayState.DONE
        states.any { it.second == WorkoutState.MISSED } -> DayState.MISSED
        states.any { it.second == WorkoutState.SKIPPED } -> DayState.SKIPPED
        else -> DayState.PLANNED
    }
    val (meters, seconds) = when {
        toDo.isNotEmpty() -> planned(toDo)
        activities.isNotEmpty() -> activities.sumOf { it.distanceM ?: 0.0 } to activities.sumOf { it.movingS ?: it.elapsedS ?: 0.0 }.roundToInt()
        // Done by a run of the day before or after.
        done.isNotEmpty() -> done.sumOf { it.compliance?.distanceMeters ?: 0.0 } to done.sumOf { it.compliance?.durationSeconds ?: 0.0 }.roundToInt()
        else -> planned(day.workouts)
    }
    val value = when {
        meters > 0 -> ActivityFormat.distanceNumber(meters, units)
        seconds > 0 -> TrainingFormat.hoursMinutesShort(seconds)
        day.date == today && !did && day.workouts.isEmpty() && day.restDay -> uiText(Res.string.home_rest_short)
        else -> null
    }
    return DayGlance(day.date, state, value, seconds, empty = !did && day.workouts.isEmpty())
}

/** The workouts' estimated meters (0 unless known for all of them) and seconds. */
private fun planned(workouts: List<PlannedWorkout>): Pair<Double, Int> {
    val meters = workouts.map { it.estimate.distanceMeters?.toDouble() }
    return (if (meters.any { it == null }) 0.0 else meters.sumOf { it ?: 0.0 }) to workouts.sumOf { it.estimate.durationSeconds ?: 0 }
}

/** "23", "8.4": a week's distance without its unit, whole from ten on. */
internal fun weekNumber(meters: Double, units: UnitSystem): UiText {
    val value = meters / if (units == UnitSystem.IMPERIAL) Units.METERS_PER_MILE else Units.METERS_PER_KM
    return if (value < 10) ActivityFormat.distanceNumber(meters, units) else UiText.Number(value.roundToInt().toString())
}

/** What a week comes to, as "23 km", or its time when the distance isn't known; null when neither is. */
internal fun volumeWords(v: Volume, units: UnitSystem): UiText? =
    if (v.meters == 0 && !v.complete) TrainingFormat.volumeTime(v) else ActivityFormat.distanceUnit(weekNumber(v.meters.toDouble(), units), units)

/** Whether the number shown for [v] leaves something out; a time shown for want of any distance doesn't. */
internal fun leavesOut(v: Volume): Boolean = !v.complete && v.meters > 0

/** The week's running so far, and what is still to come: "23 km", "22 to go this week". */
internal fun thisWeekWords(week: CalendarWeek, today: LocalDate, units: UnitSystem): Pair<UiText?, UiText> {
    val toDo = week.days.flatMap { it.workouts }.filter { it.definition.sport == Sport.RUNNING && TrainingFormat.state(it, today) == WorkoutState.PLANNED }
    val (meters, seconds) = planned(toDo)
    val left = when {
        meters > 0 -> weekNumber(meters, units)
        seconds > 0 -> TrainingFormat.hoursMinutes(seconds)
        else -> null
    }
    val began = week.actual.seconds > 0 || week.actual.meters > 0
    val remark = when {
        left != null -> uiText(if (began) Res.string.home_to_go else Res.string.home_planned_week, left)
        began && week.planned.seconds > 0 && toDo.isEmpty() -> uiText(Res.string.home_week_done)
        else -> uiText(Res.string.home_this_week_small)
    }
    return volumeWords(week.actual, units) to remark
}

/** Any week's running against its plan: "23 km", "of 45 planned"; "47 km", "planned" for one still to come. */
internal fun weekWords(week: CalendarWeek, today: LocalDate, units: UnitSystem): Pair<UiText?, UiText> {
    val hasPlan = week.planned.seconds > 0 || week.planned.meters > 0
    if (week.startsOn > today) return volumeWords(week.planned, units) to uiText(Res.string.week_planned)
    val done = volumeWords(week.actual, units)
    if (!hasPlan) {
        return done to uiText(if (week.startsOn.plus(DatePeriod(days = 6)) < today) Res.string.week_ran_past else Res.string.week_ran)
    }
    // "23 km of 3 h" would compare two different things.
    if (week.planned.meters == 0 && !week.planned.complete) {
        val time = TrainingFormat.hoursMinutes(week.planned.seconds)
        return done to uiText(if (week.actual.meters > 0) Res.string.week_planned_time else Res.string.week_of_planned, time)
    }
    return done to uiText(Res.string.week_of_planned, weekNumber(week.planned.meters.toDouble(), units))
}

/** The activities that completed a workout: they show on it, not again on their own. */
internal fun CalendarWeek?.matchedActivities(): Set<String> =
    this?.days.orEmpty().flatMap { d -> d.workouts.mapNotNull { it.completedActivityId } }.toSet()

/** The seven days as circles: done in white, today in orange, how far under each. */
@Composable
internal fun WeekCircles(week: CalendarWeek, today: LocalDate, units: UnitSystem, modifier: Modifier = Modifier) {
    val matched = week.matchedActivities()
    Row(modifier.fillMaxWidth()) {
        week.days.forEach { day ->
            val g = dayGlance(day, today, units)
            val description = dayDescription(day.date, day, today, matched).resolve()
            Column(
                Modifier.weight(1f).clearAndSetSemantics { contentDescription = description },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                DayCircle(TrainingFormat.shortDayName(day.date.dayOfWeek).resolve().take(1), g.state, size = 38.dp, muted = g.state == DayState.PLANNED)
                TightText(
                    g.value?.resolve().orEmpty(),
                    Modifier.padding(top = 5.dp),
                    color = when (g.state) {
                        DayState.DONE -> FitColors.White
                        DayState.TODAY -> if (g.empty) FitColors.Muted else FitColors.Accent
                        else -> FitColors.Muted
                    },
                )
            }
        }
    }
}
