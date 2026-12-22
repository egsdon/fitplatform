package io.fitplatform.shared.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.fitplatform.contracts.api.plan.PlanStatus
import io.fitplatform.contracts.api.plan.WorkoutRole
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.designsystem.FitBar
import io.fitplatform.designsystem.FitCard
import io.fitplatform.designsystem.FitColors
import io.fitplatform.domain.CalendarWeek
import io.fitplatform.domain.PlanSummary
import io.fitplatform.shared.calendar.TrainingFormat
import io.fitplatform.shared.calendar.WeekCircles
import io.fitplatform.shared.calendar.WorkoutState
import io.fitplatform.shared.calendar.isStrength
import io.fitplatform.shared.calendar.volumeWords
import io.fitplatform.shared.calendar.weekWords
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.first_week
import io.fitplatform.shared.resources.week_done_runs
import io.fitplatform.shared.resources.week_done_title
import io.fitplatform.shared.resources.week_tip_all
import io.fitplatform.shared.resources.week_tip_easy
import io.fitplatform.shared.resources.week_tip_long
import io.fitplatform.shared.resources.week_tip_missed
import io.fitplatform.shared.resources.week_tip_too_much
import io.fitplatform.shared.ui.TestTags
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.minus
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** The one thing to take from a finished week into the next. */
enum class WeekTip { LONG_RUN, MISSED, TOO_MUCH, EASY_PACE, ALL_DONE }

/** A finished week of the plan, looked back on. Everything in it was planned or recorded. */
class WeekDone(val number: Int, val week: CalendarWeek, val done: Int, val runs: Int, val tip: WeekTip) {
    companion object {
        /** Last week, until Wednesday; null when the plan had no runs in it. */
        fun of(week: CalendarWeek?, plan: PlanSummary?, today: LocalDate): WeekDone? {
            if (week == null || plan?.status != PlanStatus.ACTIVE || !looksBack(today)) return null
            if (week.startsOn != TrainingFormat.monday(today).minus(DatePeriod(days = 7))) return null
            val runs = week.days.flatMap { it.workouts }.filter { it.planId == plan.id && !it.isStrength }
            if (runs.isEmpty()) return null
            val done = runs.filter { TrainingFormat.state(it, today) == WorkoutState.DONE }
            val easy = done.filter { it.role == WorkoutRole.EASY || it.role == WorkoutRole.LONG }.mapNotNull { it.compliance?.inTargetPercent }
            val tip = when {
                runs.any { it.role == WorkoutRole.LONG && it !in done } -> WeekTip.LONG_RUN
                done.size < runs.size -> WeekTip.MISSED
                week.planned.complete && week.planned.meters > 0 && week.actual.meters > week.planned.meters * TOO_MUCH -> WeekTip.TOO_MUCH
                easy.isNotEmpty() && easy.average() < HALF -> WeekTip.EASY_PACE
                else -> WeekTip.ALL_DONE
            }
            return WeekDone(TrainingFormat.monday(plan.startDate).daysUntil(week.startsOn) / 7 + 1, week, done.size, runs.size, tip)
        }

        fun looksBack(today: LocalDate): Boolean = today.dayOfWeek <= DayOfWeek.WEDNESDAY

        private const val TOO_MUCH = 1.2
        private const val HALF = 50
    }
}

/** "Week 3 done": how much of it was run, and one thing for the next. */
@Composable
internal fun WeekDoneCard(w: WeekDone, today: LocalDate, units: UnitSystem, withTip: Boolean, onClick: () -> Unit) {
    val (ran, remark) = weekWords(w.week, today, units)
    FitCard(Modifier.testTag(TestTags.HOME_WEEK_DONE), onClick = onClick) {
        CardTitle(stringResource(Res.string.week_done_title, w.number), listOfNotNull(ran, remark).map { it.resolve() }.joinToString(" "))
        FitBar(w.done.toFloat() / w.runs, Modifier.padding(top = 14.dp), color = FitColors.Accent)
        Text(pluralStringResource(Res.plurals.week_done_runs, w.runs, w.done, w.runs), Modifier.padding(top = 10.dp), style = MaterialTheme.typography.bodyMedium, color = FitColors.Muted)
        if (withTip) Text(
            stringResource(
                when (w.tip) {
                    WeekTip.LONG_RUN -> Res.string.week_tip_long
                    WeekTip.MISSED -> Res.string.week_tip_missed
                    WeekTip.TOO_MUCH -> Res.string.week_tip_too_much
                    WeekTip.EASY_PACE -> Res.string.week_tip_easy
                    WeekTip.ALL_DONE -> Res.string.week_tip_all
                },
            ),
            Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodyLarge,
        )
    }
}

/** The plan's first week, while it is still to come. */
@Composable
internal fun FirstWeekCard(week: CalendarWeek, today: LocalDate, units: UnitSystem, onClick: () -> Unit) {
    FitCard(Modifier.testTag(TestTags.HOME_FIRST_WEEK), onClick = onClick) {
        CardTitle(stringResource(Res.string.first_week), volumeWords(week.planned, units)?.resolve().orEmpty())
        WeekCircles(week, today, units, Modifier.padding(top = 14.dp))
    }
}

@Composable
private fun CardTitle(title: String, end: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(title, Modifier.weight(1f).alignByBaseline(), style = MaterialTheme.typography.titleLarge, maxLines = 1)
        Text(end, Modifier.alignByBaseline(), style = MaterialTheme.typography.bodyMedium, color = FitColors.Muted, maxLines = 1)
    }
}
