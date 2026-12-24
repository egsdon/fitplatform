package io.fitplatform.shared.calendar

import io.fitplatform.contracts.api.plan.ComparisonNote
import io.fitplatform.contracts.api.plan.InputSource
import io.fitplatform.contracts.api.plan.PlanFocus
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
import io.fitplatform.shared.Dates
import io.fitplatform.shared.UiText
import io.fitplatform.shared.activities.ActivityFormat
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.alignment_durations
import io.fitplatform.shared.resources.alignment_laps
import io.fitplatform.shared.resources.alignment_none
import io.fitplatform.shared.resources.alignment_whole
import io.fitplatform.shared.resources.comparison_ended_early
import io.fitplatform.shared.resources.comparison_extra_lap
import io.fitplatform.shared.resources.comparison_no_distance
import io.fitplatform.shared.resources.comparison_no_samples
import io.fitplatform.shared.resources.duration_hours
import io.fitplatform.shared.resources.duration_hours_minutes
import io.fitplatform.shared.resources.duration_hours_minutes_short
import io.fitplatform.shared.resources.duration_minutes
import io.fitplatform.shared.resources.estimate_gap_no_max_hr
import io.fitplatform.shared.resources.estimate_gap_no_zone_paces
import io.fitplatform.shared.resources.estimate_gap_open_ended
import io.fitplatform.shared.resources.estimate_gap_unknown_intensity
import io.fitplatform.shared.resources.focus_comeback
import io.fitplatform.shared.resources.focus_endurance
import io.fitplatform.shared.resources.focus_maintain
import io.fitplatform.shared.resources.focus_speed
import io.fitplatform.shared.resources.focus_vo2max
import io.fitplatform.shared.resources.goal_10k
import io.fitplatform.shared.resources.goal_5k
import io.fitplatform.shared.resources.goal_first_5k
import io.fitplatform.shared.resources.goal_general_fitness
import io.fitplatform.shared.resources.input_activities
import io.fitplatform.shared.resources.input_entered
import io.fitplatform.shared.resources.input_profile
import io.fitplatform.shared.resources.phase_base
import io.fitplatform.shared.resources.phase_build
import io.fitplatform.shared.resources.phase_peak
import io.fitplatform.shared.resources.phase_race
import io.fitplatform.shared.resources.phase_recovery
import io.fitplatform.shared.resources.phase_taper
import io.fitplatform.shared.resources.plan_status_active
import io.fitplatform.shared.resources.plan_status_completed
import io.fitplatform.shared.resources.plan_status_draft
import io.fitplatform.shared.resources.plan_status_paused
import io.fitplatform.shared.resources.plan_status_stopped
import io.fitplatform.shared.resources.plan_title_for_goal
import io.fitplatform.shared.resources.race_half_marathon
import io.fitplatform.shared.resources.race_marathon
import io.fitplatform.shared.resources.role_easy
import io.fitplatform.shared.resources.role_intervals
import io.fitplatform.shared.resources.role_long
import io.fitplatform.shared.resources.role_race
import io.fitplatform.shared.resources.role_threshold
import io.fitplatform.shared.resources.target_gap_no_max_hr
import io.fitplatform.shared.resources.target_gap_too_few_readings
import io.fitplatform.shared.resources.workout_state_done
import io.fitplatform.shared.resources.workout_state_missed
import io.fitplatform.shared.resources.workout_state_planned
import io.fitplatform.shared.resources.workout_state_skipped
import io.fitplatform.shared.uiText
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlin.math.roundToInt

/** Words for plans, workouts and the calendar, as [UiText] in the phone's language (formats.xml). */
object TrainingFormat {

    fun focus(focus: PlanFocus): UiText = uiText(
        when (focus) {
            PlanFocus.VO2MAX -> Res.string.focus_vo2max
            PlanFocus.SPEED -> Res.string.focus_speed
            PlanFocus.ENDURANCE -> Res.string.focus_endurance
            PlanFocus.FITNESS -> Res.string.goal_general_fitness
            PlanFocus.MAINTAIN -> Res.string.focus_maintain
            PlanFocus.COMEBACK -> Res.string.focus_comeback
        },
    )

    /** What a plan is for: its race, or its purpose without one. */
    fun goal(goal: TrainingGoal, focus: PlanFocus? = null): UiText = if (focus != null && goal == TrainingGoal.GENERAL_FITNESS) focus(focus) else uiText(
        when (goal) {
            TrainingGoal.FIRST_FIVE_K -> Res.string.goal_first_5k
            TrainingGoal.FIVE_K -> Res.string.goal_5k
            TrainingGoal.TEN_K -> Res.string.goal_10k
            TrainingGoal.HALF_MARATHON -> Res.string.race_half_marathon
            TrainingGoal.MARATHON -> Res.string.race_marathon
            TrainingGoal.GENERAL_FITNESS -> Res.string.goal_general_fitness
        },
    )

    fun planTitle(goal: TrainingGoal, focus: PlanFocus? = null): UiText = uiText(Res.string.plan_title_for_goal, goal(goal, focus))

    fun isRace(goal: TrainingGoal) = goal.isRace

    /** Race distance in meters, for a race goal. */
    fun raceMeters(goal: TrainingGoal): Int? = when (goal) {
        TrainingGoal.FIVE_K -> 5_000
        TrainingGoal.TEN_K -> 10_000
        TrainingGoal.HALF_MARATHON -> 21_097
        TrainingGoal.MARATHON -> 42_195
        TrainingGoal.GENERAL_FITNESS, TrainingGoal.FIRST_FIVE_K -> null
    }

    fun planStatus(status: PlanStatus): UiText = uiText(
        when (status) {
            PlanStatus.DRAFT -> Res.string.plan_status_draft
            PlanStatus.ACTIVE -> Res.string.plan_status_active
            PlanStatus.PAUSED -> Res.string.plan_status_paused
            PlanStatus.COMPLETED -> Res.string.plan_status_completed
            PlanStatus.ABANDONED -> Res.string.plan_status_stopped
        },
    )

    fun phase(phase: TrainingPhase): UiText = uiText(
        when (phase) {
            TrainingPhase.BASE -> Res.string.phase_base
            TrainingPhase.BUILD -> Res.string.phase_build
            TrainingPhase.PEAK -> Res.string.phase_peak
            TrainingPhase.TAPER -> Res.string.phase_taper
            TrainingPhase.RECOVERY -> Res.string.phase_recovery
            TrainingPhase.RACE -> Res.string.phase_race
        },
    )

    /**
     * The workout's role, unless its name already starts with it ("Long run" is not "Long run · Long run"). Only plan
     * workouts have a role, and the server names those in English (its WorkoutLibrary), so the name is checked
     * against the role's English word whatever the phone's language.
     */
    fun roleUnlessNamed(w: PlannedWorkout): UiText? =
        w.role?.takeUnless { w.definition.name.startsWith(ENGLISH_ROLES.getValue(it), ignoreCase = true) }?.let { role(it) }

    private val ENGLISH_ROLES = mapOf(
        WorkoutRole.EASY to "Easy",
        WorkoutRole.LONG to "Long run",
        WorkoutRole.THRESHOLD to "Threshold",
        WorkoutRole.INTERVALS to "Intervals",
        WorkoutRole.RACE to "Race",
    )

    fun role(role: WorkoutRole?): UiText? = when (role) {
        WorkoutRole.EASY -> uiText(Res.string.role_easy)
        WorkoutRole.LONG -> uiText(Res.string.role_long)
        WorkoutRole.THRESHOLD -> uiText(Res.string.role_threshold)
        WorkoutRole.INTERVALS -> uiText(Res.string.role_intervals)
        WorkoutRole.RACE -> uiText(Res.string.role_race)
        null -> null
    }

    /** What happened to a workout, as of [today]: a planned workout from an earlier day was missed. */
    fun state(workout: PlannedWorkout, today: LocalDate): WorkoutState = when (workout.status) {
        ScheduledWorkoutStatus.COMPLETED -> WorkoutState.DONE
        ScheduledWorkoutStatus.SKIPPED -> WorkoutState.SKIPPED
        ScheduledWorkoutStatus.PLANNED -> if (workout.scheduledOn < today) WorkoutState.MISSED else WorkoutState.PLANNED
    }

    fun stateLabel(state: WorkoutState): UiText = uiText(
        when (state) {
            WorkoutState.PLANNED -> Res.string.workout_state_planned
            WorkoutState.DONE -> Res.string.workout_state_done
            WorkoutState.SKIPPED -> Res.string.workout_state_skipped
            WorkoutState.MISSED -> Res.string.workout_state_missed
        },
    )

    fun dayName(day: DayOfWeek): UiText = Dates.weekday(day)

    fun shortDayName(day: DayOfWeek): UiText = Dates.shortWeekday(day)

    /** ISO day number (1 = Monday) to "Monday". */
    fun dayName(isoDay: Int): UiText = dayName(DayOfWeek(isoDay))

    /** ISO day number (1 = Monday) to "Mon". */
    fun shortDayName(isoDay: Int): UiText = shortDayName(DayOfWeek(isoDay))

    /** "Wed 9 Dec", with the year when it isn't [thisYear]. */
    fun date(date: LocalDate, thisYear: Int? = null): UiText = Dates.date(date, thisYear)

    /** "7–13 Dec", "29 Dec – 4 Jan", or with years when they differ. */
    fun range(start: LocalDate, end: LocalDate): UiText = Dates.range(start, end)

    fun monday(date: LocalDate): LocalDate = date.minus(DatePeriod(days = date.dayOfWeek.isoDayNumber - 1))

    fun firstOfMonth(date: LocalDate): LocalDate = LocalDate(date.year, date.month, 1)

    fun lastOfMonth(date: LocalDate): LocalDate = firstOfMonth(date).plus(DatePeriod(months = 1)).minus(DatePeriod(days = 1))

    /** The Mondays of the weeks that hold the month of [date]: 4 to 6 of them. */
    fun monthMondays(date: LocalDate): List<LocalDate> {
        val last = monday(lastOfMonth(date))
        return generateSequence(monday(firstOfMonth(date))) { it.plus(DatePeriod(days = 7)) }.takeWhile { it <= last }.toList()
    }

    /** "December 2026". */
    fun monthTitle(date: LocalDate): UiText = Dates.monthYear(date)

    /**
     * A week's time, or null when none of it is known. The server counts a missing value as 0 and marks the
     * total incomplete; a total of 0 that is incomplete is unknown, never shown as 0.
     */
    fun volumeTime(v: Volume): UiText? = if (v.seconds == 0 && !v.complete) null else hoursMinutes(v.seconds)

    /** "3 h 20 min", "45 min": to the minute, for volumes and estimates. */
    fun hoursMinutes(seconds: Int): UiText {
        val minutes = (seconds / 60.0).roundToInt()
        return when {
            minutes < 60 -> uiText(Res.string.duration_minutes, minutes)
            minutes % 60 == 0 -> uiText(Res.string.duration_hours, minutes / 60)
            else -> uiText(Res.string.duration_hours_minutes, minutes / 60, minutes % 60)
        }
    }

    /** "1 h 25", "45 min": [hoursMinutes] for a column of a week. */
    fun hoursMinutesShort(seconds: Int): UiText {
        val minutes = (seconds / 60.0).roundToInt()
        return if (minutes > 60 && minutes % 60 != 0) uiText(Res.string.duration_hours_minutes_short, minutes / 60, minutes % 60) else hoursMinutes(seconds)
    }

    /** "38.5 km" / "23.9 mi". */
    fun distance(meters: Number, units: UnitSystem): UiText {
        val value = if (units == UnitSystem.IMPERIAL) meters.toDouble() / Units.METERS_PER_MILE else meters.toDouble() / Units.METERS_PER_KM
        val tenths = (value * 10).roundToInt()
        return ActivityFormat.distanceUnit(UiText.Number("${tenths / 10}.${tenths % 10}"), units)
    }

    /** A race time: "45:00", "1:45:00". */
    fun clock(seconds: Int): String = Units.formatDuration(seconds.toDouble())

    /** "4:30 /km" or "7:14 /mi". */
    fun pace(secondsPerKm: Int, units: UnitSystem): UiText {
        val perUnit = if (units == UnitSystem.IMPERIAL) secondsPerKm * Units.METERS_PER_MILE / 1000 else secondsPerKm.toDouble()
        return ActivityFormat.perUnit(Units.formatDuration(perUnit), units)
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

    fun source(source: InputSource): UiText = uiText(
        when (source) {
            InputSource.ENTERED -> Res.string.input_entered
            InputSource.PROFILE -> Res.string.input_profile
            InputSource.ACTIVITIES -> Res.string.input_activities
        },
    )

    fun estimateGap(gap: EstimateGap): UiText = uiText(
        when (gap) {
            EstimateGap.OPEN_ENDED_STEP -> Res.string.estimate_gap_open_ended
            EstimateGap.NO_ZONE_PACES -> Res.string.estimate_gap_no_zone_paces
            EstimateGap.NO_MAX_HR -> Res.string.estimate_gap_no_max_hr
            EstimateGap.UNKNOWN_INTENSITY -> Res.string.estimate_gap_unknown_intensity
        },
    )

    fun alignment(alignment: StepAlignment): UiText = uiText(
        when (alignment) {
            StepAlignment.WHOLE -> Res.string.alignment_whole
            StepAlignment.LAPS -> Res.string.alignment_laps
            StepAlignment.DURATIONS -> Res.string.alignment_durations
            StepAlignment.NONE -> Res.string.alignment_none
        },
    )

    fun note(note: ComparisonNote): UiText = uiText(
        when (note) {
            ComparisonNote.EXTRA_LAP -> Res.string.comparison_extra_lap
            ComparisonNote.ENDED_EARLY -> Res.string.comparison_ended_early
            ComparisonNote.NO_DISTANCE -> Res.string.comparison_no_distance
            ComparisonNote.NO_SAMPLES -> Res.string.comparison_no_samples
        },
    )

    fun targetGap(gap: TargetCheckGap): UiText = uiText(
        when (gap) {
            TargetCheckGap.NO_MAX_HR -> Res.string.target_gap_no_max_hr
            TargetCheckGap.TOO_FEW_READINGS -> Res.string.target_gap_too_few_readings
        },
    )
}

enum class WorkoutState { PLANNED, DONE, SKIPPED, MISSED }
