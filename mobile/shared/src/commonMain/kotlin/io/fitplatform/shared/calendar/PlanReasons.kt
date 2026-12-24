package io.fitplatform.shared.calendar

import io.fitplatform.contracts.api.plan.PlanFocus
import io.fitplatform.contracts.api.plan.ReshapePlanRequest
import io.fitplatform.contracts.api.plan.ScheduledWorkoutStatus
import io.fitplatform.contracts.api.plan.TrainingGoal
import io.fitplatform.contracts.api.plan.TrainingPhase
import io.fitplatform.contracts.api.plan.WorkoutRole
import io.fitplatform.domain.Plan
import io.fitplatform.domain.PlannedWorkout
import io.fitplatform.shared.Dates
import io.fitplatform.shared.UiText
import io.fitplatform.shared.joinedBy
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.plan_easier_weeks
import io.fitplatform.shared.resources.plan_easy_runs
import io.fitplatform.shared.resources.plan_first_hard
import io.fitplatform.shared.resources.plan_harder_runs
import io.fitplatform.shared.resources.plan_kind_fast
import io.fitplatform.shared.resources.plan_kind_hills
import io.fitplatform.shared.resources.plan_kind_intervals
import io.fitplatform.shared.resources.plan_kind_race
import io.fitplatform.shared.resources.plan_kind_tempo
import io.fitplatform.shared.resources.plan_kind_times
import io.fitplatform.shared.resources.plan_long_run
import io.fitplatform.shared.resources.plan_now_to
import io.fitplatform.shared.resources.plan_now_to_week
import io.fitplatform.shared.resources.plan_running_a_week
import io.fitplatform.shared.resources.plan_up_to
import io.fitplatform.shared.resources.plan_why_comeback
import io.fitplatform.shared.resources.plan_why_endurance
import io.fitplatform.shared.resources.plan_why_fitness
import io.fitplatform.shared.resources.plan_why_maintain
import io.fitplatform.shared.resources.plan_why_race
import io.fitplatform.shared.resources.plan_why_speed
import io.fitplatform.shared.resources.plan_why_vo2max
import io.fitplatform.shared.resources.workout_steps_of
import io.fitplatform.shared.uiText
import org.jetbrains.compose.resources.StringResource

/** Why the plan looks the way it does, in a sentence. */
internal fun planWhy(plan: Plan): UiText = uiText(
    if (plan.summary.goal.isRace) Res.string.plan_why_race else when (plan.summary.focus) {
        PlanFocus.VO2MAX -> Res.string.plan_why_vo2max
        PlanFocus.SPEED -> Res.string.plan_why_speed
        PlanFocus.ENDURANCE -> Res.string.plan_why_endurance
        PlanFocus.MAINTAIN -> Res.string.plan_why_maintain
        PlanFocus.COMEBACK -> Res.string.plan_why_comeback
        PlanFocus.FITNESS, null -> Res.string.plan_why_fitness
    },
)

/** What the plan comes to, read off its own weeks: from what you run now up to its biggest week, and which runs are hard. */
internal fun planFacts(plan: Plan): List<Pair<StringResource, UiText>> {
    // The race is what it is all for, not a run of a week's training; strength has no role.
    val weeks = plan.weeks.map { w -> w.workouts.filter { it.role != null && it.role != WorkoutRole.RACE } }
    val runs = weeks.flatten()
    if (runs.isEmpty()) return emptyList()
    val seconds = weeks.map { w -> w.sumOf { it.estimate.durationSeconds ?: 0 } }
    val most = seconds.max()
    val long = runs.filter { it.role == WorkoutRole.LONG }.maxOfOrNull { it.estimate.durationSeconds ?: 0 } ?: 0
    val hard = runs.filter { it.hard }
    val careful = plan.summary.focus == PlanFocus.COMEBACK || plan.inputs.wishes.hurts
    return buildList {
        add(Res.string.plan_running_a_week to upTo(plan.inputs.currentWeeklySeconds, most, seconds.indexOf(most) + 1))
        if (long > 0) add(Res.string.plan_long_run to upTo(plan.inputs.longestRecentRunSeconds, long))
        if (hard.isNotEmpty()) {
            val kinds = hard.groupingBy { it.hardKind }.eachCount().entries.sortedByDescending { it.value }
            add(Res.string.plan_harder_runs to kinds.map { (kind, n) -> uiText(Res.string.plan_kind_times, n, uiText(kind)) }.joinedBy(", "))
        }
        add(Res.string.plan_easy_runs to uiText(Res.string.workout_steps_of, runs.size - hard.size, runs.size))
        plan.weeks.count { it.phase == TrainingPhase.RECOVERY }.takeIf { it > 0 }?.let { add(Res.string.plan_easier_weeks to UiText.Plain("$it")) }
        if (careful) hard.minOfOrNull { it.scheduledOn }?.let { add(Res.string.plan_first_hard to Dates.fullDate(it, plan.summary.startDate.year)) }
    }
}

/** "3 h now, up to 4 h 10 min in week 9"; a plan that doesn't go beyond what you run now only says how much it is. */
private fun upTo(now: Int, most: Int, week: Int? = null): UiText {
    val top = TrainingFormat.hoursMinutes(most)
    // Less than five minutes more is no more.
    if (now <= 0 || most < now + 300) return uiText(Res.string.plan_up_to, top)
    val from = TrainingFormat.hoursMinutes(now)
    return if (week != null) uiText(Res.string.plan_now_to_week, from, top, week) else uiText(Res.string.plan_now_to, from, top)
}

private val PlannedWorkout.hard: Boolean get() = role == WorkoutRole.THRESHOLD || role == WorkoutRole.INTERVALS

/** Which hard run it is, by the name the server's planner gave it. */
private val PlannedWorkout.hardKind: StringResource
    get() = when {
        definition.name.startsWith("Hills ") -> Res.string.plan_kind_hills
        definition.name.startsWith("Fast repeats ") -> Res.string.plan_kind_fast
        definition.name.startsWith("Sharpen ") || " at " in definition.name -> Res.string.plan_kind_race
        role == WorkoutRole.THRESHOLD -> Res.string.plan_kind_tempo
        else -> Res.string.plan_kind_intervals
    }

/** The builder's answers as the plan has them, to change some. */
internal fun changeForm(plan: Plan): PlanFormState = plan.inputs.let { i ->
    PlanFormState(
        goal = plan.summary.goal, focus = plan.summary.focus, runDaysPerWeek = i.runDaysPerWeek, restDays = i.restDays.toSet(), longRunDay = i.longRunDay,
        hurts = i.wishes.hurts, effort = i.wishes.effort, weakSpot = i.wishes.weakSpot, hills = i.wishes.hills, maxRunMinutes = i.wishes.maxRunSeconds?.div(60),
    )
}

/** What to ask the server for: only what is different now. Null while nothing is, or while the days don't fit. */
internal fun PlanFormState.changeOf(plan: Plan): ReshapePlanRequest? {
    val i = plan.inputs
    if (7 - shownRestDays.size < runDaysPerWeek || longRunDay in shownRestDays) return null
    val change = ReshapePlanRequest(
        runDaysPerWeek = runDaysPerWeek.takeIf { it != i.runDaysPerWeek },
        restDays = shownRestDays.sorted().takeIf { it != i.restDays.sorted() },
        longRunDay = longRunDay.takeIf { it != i.longRunDay },
        wishes = wishes.takeIf { it != i.wishes },
    )
    return change.takeIf { it != ReshapePlanRequest() }
}

/** A plan's run that could be too hard or too easy, once it's done: how the next ones should be hangs on that. */
internal val PlannedWorkout.asksFeeling: Boolean
    get() = planId != null && status == ScheduledWorkoutStatus.COMPLETED && (hard || role == WorkoutRole.LONG)
