package io.fitplatform.backend.training

import io.fitplatform.backend.common.ApiException
import io.fitplatform.backend.training.matching.MatchSuggestions
import io.fitplatform.contracts.api.error.FieldError
import io.fitplatform.contracts.api.plan.CalendarDayDto
import io.fitplatform.contracts.api.plan.CalendarDto
import io.fitplatform.contracts.api.plan.CalendarWeekDto
import io.fitplatform.contracts.api.plan.PlanStatus
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

/** Whole weeks of planned workouts, rest days, activities and weekly volume. */
@Service
class CalendarService(
    private val plans: PlanRepository,
    private val support: TrainingSupport,
    private val suggestions: MatchSuggestions,
) {

    @Transactional(readOnly = true)
    fun calendar(userId: UUID, fromText: String?, toText: String?): CalendarDto {
        val errors = mutableListOf<FieldError>()
        val from = date("from", fromText, errors)
        val to = date("to", toText, errors)
        if (from != null && to != null) {
            if (to < from) errors += FieldError("to", "BEFORE_FROM", "Use a date on or after from")
            else if (from.daysUntil(to) >= MAX_DAYS) errors += FieldError("to", "TOO_FAR", "Ask for at most $MAX_DAYS days at a time")
        }
        if (errors.isNotEmpty()) throw ApiException.validation(errors)

        val time = support.userTime(userId)
        val first = monday(from!!)
        val last = monday(to!!).plus(6, DateTimeUnit.DAY)
        // A day either side, for suggestions.
        val activities = support.activitiesByDay(userId, time.zone, first.minus(1, DateTimeUnit.DAY), last.plus(1, DateTimeUnit.DAY))
        val workouts = suggestions.apply(userId, time.today, plans.workoutsBetween(userId, first, last, stopped = false), activities).groupBy { it.scheduledOn }
        val planWeeks = plans.weeksBetween(userId, first, last).groupBy { it.startsOn }
        val current = plans.currentPlan(userId)
            ?.takeIf { effectiveStatus(it, time.today) == PlanStatus.ACTIVE || effectiveStatus(it, time.today) == PlanStatus.PAUSED }

        val weeks = generateSequence(first) { it.plus(7, DateTimeUnit.DAY) }.takeWhile { it <= last }.map { start ->
            val days = generateSequence(start) { it.plus(1, DateTimeUnit.DAY) }.take(7).map { day ->
                val planned = workouts[day].orEmpty()
                CalendarDayDto(
                    date = day,
                    workouts = planned,
                    activities = activities[day].orEmpty().map { it.summary },
                    restDay = planned.isEmpty() && current != null && day >= current.startDate && day <= current.endDate,
                )
            }.toList()
            // The newest plan's week, when an abandoned plan and a new one share it.
            val week = planWeeks[start]?.firstOrNull()
            CalendarWeekDto(
                startsOn = start,
                planId = week?.planId?.toString(),
                phase = week?.phase,
                planned = plannedVolume(days.flatMap { it.workouts }),
                actual = actualVolume(days.flatMap { activities[it.date].orEmpty() }),
                days = days,
            )
        }.toList()
        return CalendarDto(first, last, time.today, current?.summaryOn(time.today), weeks)
    }

    private fun date(field: String, text: String?, errors: MutableList<FieldError>): LocalDate? {
        if (text.isNullOrBlank()) return null.also { errors += FieldError(field, "REQUIRED", "Give a date, e.g. 2026-12-14") }
        return runCatching { LocalDate.parse(text) }.getOrNull()
            ?: null.also { errors += FieldError(field, "INVALID_DATE", "Use an ISO date, e.g. 2026-12-14") }
    }

    companion object {
        /** From the first to the last date asked for: about three months. */
        const val MAX_DAYS = 100
    }
}
