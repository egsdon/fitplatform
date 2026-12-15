package io.fitplatform.shared.calendar

import io.fitplatform.contracts.api.plan.ComparisonNote
import io.fitplatform.contracts.api.plan.InputSource
import io.fitplatform.contracts.api.plan.PlanStatus
import io.fitplatform.contracts.api.plan.ScheduledWorkoutStatus
import io.fitplatform.contracts.api.plan.StepAlignment
import io.fitplatform.contracts.api.plan.TargetCheckGap
import io.fitplatform.contracts.api.plan.TrainingGoal
import io.fitplatform.contracts.api.plan.TrainingPhase
import io.fitplatform.contracts.api.plan.WorkoutRole
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.contracts.units.Units
import io.fitplatform.contracts.workout.EstimateGap
import io.fitplatform.domain.PlannedWorkout
import io.fitplatform.domain.Volume
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlin.math.roundToInt

/** Words for plans, workouts and the calendar. */
object TrainingFormat {

    fun goal(goal: TrainingGoal): String = when (goal) {
        TrainingGoal.FIVE_K -> "5K"
        TrainingGoal.TEN_K -> "10K"
        TrainingGoal.HALF_MARATHON -> "Half marathon"
        TrainingGoal.MARATHON -> "Marathon"
        TrainingGoal.GENERAL_FITNESS -> "General fitness"
    }

    fun planTitle(goal: TrainingGoal): String = "${goal(goal)} plan"

    fun isRace(goal: TrainingGoal) = goal != TrainingGoal.GENERAL_FITNESS

    /** Race distance in meters, for a race goal. */
    fun raceMeters(goal: TrainingGoal): Int? = when (goal) {
        TrainingGoal.FIVE_K -> 5_000
        TrainingGoal.TEN_K -> 10_000
        TrainingGoal.HALF_MARATHON -> 21_097
        TrainingGoal.MARATHON -> 42_195
        TrainingGoal.GENERAL_FITNESS -> null
    }

    fun planStatus(status: PlanStatus): String = when (status) {
        PlanStatus.DRAFT -> "Draft"
        PlanStatus.ACTIVE -> "Active"
        PlanStatus.PAUSED -> "Paused"
        PlanStatus.COMPLETED -> "Completed"
        PlanStatus.ABANDONED -> "Stopped"
    }

    fun phase(phase: TrainingPhase): String = when (phase) {
        TrainingPhase.BASE -> "Base"
        TrainingPhase.BUILD -> "Build"
        TrainingPhase.PEAK -> "Peak"
        TrainingPhase.TAPER -> "Taper"
        TrainingPhase.RECOVERY -> "Recovery"
        TrainingPhase.RACE -> "Race week"
    }

    /** The workout's role, unless its name already starts with it ("Long run" is not "Long run · Long run"). */
    fun roleUnlessNamed(w: PlannedWorkout): String? =
        role(w.role)?.takeUnless { w.definition.name.startsWith(it, ignoreCase = true) }

    fun role(role: WorkoutRole?): String? = when (role) {
        WorkoutRole.EASY -> "Easy"
        WorkoutRole.LONG -> "Long run"
        WorkoutRole.THRESHOLD -> "Threshold"
        WorkoutRole.INTERVALS -> "Intervals"
        WorkoutRole.RACE -> "Race"
        null -> null
    }

    /** What happened to a workout, as of [today]: a planned workout from an earlier day was missed. */
    fun state(workout: PlannedWorkout, today: LocalDate): WorkoutState = when (workout.status) {
        ScheduledWorkoutStatus.COMPLETED -> WorkoutState.DONE
        ScheduledWorkoutStatus.SKIPPED -> WorkoutState.SKIPPED
        ScheduledWorkoutStatus.PLANNED -> if (workout.scheduledOn < today) WorkoutState.MISSED else WorkoutState.PLANNED
    }

    fun stateLabel(state: WorkoutState): String = when (state) {
        WorkoutState.PLANNED -> "Planned"
        WorkoutState.DONE -> "Done"
        WorkoutState.SKIPPED -> "Skipped"
        WorkoutState.MISSED -> "Missed"
    }

    fun dayName(day: DayOfWeek): String = day.name.lowercase().replaceFirstChar { it.uppercase() }

    fun shortDayName(day: DayOfWeek): String = dayName(day).take(3)

    /** ISO day number (1 = Monday) to "Monday". */
    fun dayName(isoDay: Int): String = dayName(DayOfWeek(isoDay))

    /** "Wed 9 Dec", with the year when it isn't [thisYear]. */
    fun date(date: LocalDate, thisYear: Int? = null): String {
        val base = "${shortDayName(date.dayOfWeek)} ${date.day} ${month(date)}"
        return if (thisYear != null && date.year != thisYear) "$base ${date.year}" else base
    }

    /** "7–13 Dec", "29 Dec – 4 Jan", or with years when they differ. */
    fun range(start: LocalDate, end: LocalDate): String = when {
        start.year != end.year -> "${start.day} ${month(start)} ${start.year} – ${end.day} ${month(end)} ${end.year}"
        start.month != end.month -> "${start.day} ${month(start)} – ${end.day} ${month(end)}"
        else -> "${start.day}–${end.day} ${month(end)}"
    }

    fun monday(date: LocalDate): LocalDate = date.minus(DatePeriod(days = date.dayOfWeek.isoDayNumber - 1))

    fun firstOfMonth(date: LocalDate): LocalDate = LocalDate(date.year, date.month, 1)

    fun lastOfMonth(date: LocalDate): LocalDate = firstOfMonth(date).plus(DatePeriod(months = 1)).minus(DatePeriod(days = 1))

    /** The Mondays of the weeks that hold the month of [date]: 4 to 6 of them. */
    fun monthMondays(date: LocalDate): List<LocalDate> {
        val last = monday(lastOfMonth(date))
        return generateSequence(monday(firstOfMonth(date))) { it.plus(DatePeriod(days = 7)) }.takeWhile { it <= last }.toList()
    }

    /** "December 2026". */
    fun monthTitle(date: LocalDate): String = date.month.name.lowercase().replaceFirstChar { it.uppercase() } + " ${date.year}"

    /**
     * A week's time, or null when none of it is known. The server counts a missing value as 0 and marks the
     * total incomplete; a total of 0 that is incomplete is unknown, never shown as 0.
     */
    fun volumeTime(v: Volume): String? = if (v.seconds == 0 && !v.complete) null else hoursMinutes(v.seconds)

    /** A week's distance, or null when none of it is known (planned workouts without paces have no distance). */
    fun volumeDistance(v: Volume, units: UnitSystem): String? = if (v.meters == 0 && !v.complete) null else distance(v.meters, units)

    /** "3 h 20 min", "45 min": to the minute, for volumes and estimates. */
    fun hoursMinutes(seconds: Int): String {
        val minutes = (seconds / 60.0).roundToInt()
        return when {
            minutes < 60 -> "$minutes min"
            minutes % 60 == 0 -> "${minutes / 60} h"
            else -> "${minutes / 60} h ${minutes % 60} min"
        }
    }

    /** "38.5 km" / "23.9 mi". */
    fun distance(meters: Number, units: UnitSystem): String {
        val value = if (units == UnitSystem.IMPERIAL) meters.toDouble() / Units.METERS_PER_MILE else meters.toDouble() / Units.METERS_PER_KM
        val tenths = (value * 10).roundToInt()
        return "${tenths / 10}.${tenths % 10} ${if (units == UnitSystem.IMPERIAL) "mi" else "km"}"
    }

    /** A race time: "45:00", "1:45:00". */
    fun clock(seconds: Int): String = Units.formatDuration(seconds.toDouble())

    /** "4:30 /km" or "7:14 /mi". */
    fun pace(secondsPerKm: Int, units: UnitSystem): String {
        val perUnit = if (units == UnitSystem.IMPERIAL) secondsPerKm * Units.METERS_PER_MILE / 1000 else secondsPerKm.toDouble()
        return "${Units.formatDuration(perUnit)} ${if (units == UnitSystem.IMPERIAL) "/mi" else "/km"}"
    }

    /**
     * A time typed by the user: "1:45:00" (hours, minutes, seconds), "45:30" (minutes, seconds) or "45" (minutes).
     * Null when it isn't one.
     */
    fun parseTime(text: String): Int? {
        val parts = text.trim().split(':')
        if (parts.any { p -> p.isEmpty() || p.any { !it.isDigit() } || p.length > 3 }) return null
        val n = parts.map { it.toInt() }
        return when (n.size) {
            1 -> n[0] * 60
            2 -> if (n[1] < 60) n[0] * 60 + n[1] else null
            3 -> if (n[1] < 60 && n[2] < 60) n[0] * 3600 + n[1] * 60 + n[2] else null
            else -> null
        }?.takeIf { it > 0 }
    }

    fun source(source: InputSource): String = when (source) {
        InputSource.ENTERED -> "You entered this"
        InputSource.PROFILE -> "From your profile"
        InputSource.ACTIVITIES -> "Measured from your runs in the last 4 weeks"
    }

    fun estimateGap(gap: EstimateGap): String = when (gap) {
        EstimateGap.OPEN_ENDED_STEP -> "A step ends on the lap button, a heart rate or a rep count, so its length is unknown."
        EstimateGap.NO_ZONE_PACES -> "Turning heart-rate zones into paces needs a recent race result."
        EstimateGap.NO_MAX_HR -> "Placing a heart-rate range in a zone needs your max heart rate (Profile)."
        EstimateGap.UNKNOWN_INTENSITY -> "A work step has no pace or heart-rate target, so its effort is unknown."
    }

    fun alignment(alignment: StepAlignment): String = when (alignment) {
        StepAlignment.WHOLE -> "A one-step workout: compared with the whole run."
        StepAlignment.LAPS -> "Compared lap by lap: one lap per step, from the watch running the workout or a lap pressed at each step."
        StepAlignment.DURATIONS -> "Each step cut from the recording by its planned time or distance, in order."
        StepAlignment.NONE -> "A step ends on the lap button, a heart rate or reps, and the laps aren't one per step, so only the whole run is compared."
    }

    fun note(note: ComparisonNote): String = when (note) {
        ComparisonNote.EXTRA_LAP -> "The run has a lap after the last step (running on after the workout). It isn't compared."
        ComparisonNote.ENDED_EARLY -> "The run ended before the last step did."
        ComparisonNote.NO_DISTANCE -> "Some steps are distances, but the run has no distance, so the steps couldn't be lined up."
        ComparisonNote.NO_SAMPLES -> "The run has no recorded samples, so the steps couldn't be lined up and time on target is unknown."
    }

    fun targetGap(gap: TargetCheckGap): String = when (gap) {
        TargetCheckGap.NO_MAX_HR -> "needs max HR"
        TargetCheckGap.TOO_FEW_READINGS -> "too few readings"
    }
}

enum class WorkoutState { PLANNED, DONE, SKIPPED, MISSED }

internal fun month(date: LocalDate) = date.month.name.take(3).lowercase().replaceFirstChar { it.uppercase() }
