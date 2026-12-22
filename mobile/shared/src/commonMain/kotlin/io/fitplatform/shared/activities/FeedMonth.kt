package io.fitplatform.shared.activities

import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.domain.ActivitySummary
import io.fitplatform.shared.Dates
import io.fitplatform.shared.UiText
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.activities_in_month
import io.fitplatform.shared.resources.activities_none_in_month
import io.fitplatform.shared.resources.runs_count
import io.fitplatform.shared.uiText
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.daysUntil
import kotlinx.datetime.plus

/** A day of the month with a run, at [at] of the month's length; [size] is 1 for the month's longest day. */
data class FeedDay(val at: Float, val size: Float)

/** This month so far, for the top of the feed: how far, how many, and on which days. */
data class FeedMonth(val title: UiText, val line: UiText, val days: List<FeedDay>, val today: Float) {
    companion object {
        /** Of [sport], or the runs when everything shows. */
        fun of(activities: List<ActivitySummary>, sport: Sport?, today: LocalDate, zone: TimeZone, units: UnitSystem): FeedMonth {
            val first = LocalDate(today.year, today.month, 1)
            val length = first.daysUntil(first.plus(DatePeriod(months = 1)))
            fun at(day: Int) = (day - 0.5f) / length
            val kind = sport ?: Sport.RUNNING
            val mine = activities.filter { it.sport == kind }.map { ActivityFormat.localStart(it.startAt, it.utcOffsetS, zone).date to it }
                .filter { (day, _) -> day.year == today.year && day.month == today.month }
            val month = Dates.month(today.month)
            if (mine.isEmpty()) return FeedMonth(month, if (kind == Sport.RUNNING) uiText(Res.string.activities_none_in_month) else uiText(Res.string.activities_in_month, "0", month), emptyList(), at(today.day))
            val far = mine.any { (_, a) -> (a.distanceM ?: 0.0) > 0 }
            fun much(a: ActivitySummary) = (if (far) a.distanceM else a.movingS ?: a.elapsedS) ?: 0.0
            val total = mine.sumOf { (_, a) -> much(a) }
            val byDay = mine.groupBy({ it.first.day }, { much(it.second) }).mapValues { it.value.sum() }
            val most = byDay.values.max().coerceAtLeast(1.0)
            val count = if (kind == Sport.RUNNING) UiText.Counted(Res.plurals.runs_count, mine.size) else UiText.Plain(mine.size.toString())
            return FeedMonth(
                title = (if (far) ActivityFormat.distanceRound(total, units) else ActivityFormat.duration(total)?.let { UiText.Plain(it) }) ?: month,
                line = uiText(Res.string.activities_in_month, count, month),
                days = byDay.entries.sortedBy { it.key }.map { (day, m) -> FeedDay(at(day), (m / most).toFloat()) },
                today = at(today.day),
            )
        }
    }
}
