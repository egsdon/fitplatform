package io.fitplatform.shared.widget

import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.contracts.api.streets.AreaDto
import io.fitplatform.domain.ProfileRepository
import io.fitplatform.domain.ServerClock
import io.fitplatform.domain.StreetsRepository
import io.fitplatform.domain.TrainingRepository
import io.fitplatform.shared.Dates
import io.fitplatform.shared.UiText
import io.fitplatform.shared.activities.ActivityFormat
import io.fitplatform.shared.calendar.TrainingFormat
import io.fitplatform.shared.calendar.WorkoutState
import io.fitplatform.shared.calendar.WorkoutWords
import io.fitplatform.shared.calendar.matchedActivities
import io.fitplatform.shared.calendar.thisWeekWords
import io.fitplatform.shared.calendar.title
import io.fitplatform.shared.calendar.workoutLine
import io.fitplatform.shared.load
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.date_today
import io.fitplatform.shared.resources.home_next_run
import io.fitplatform.shared.resources.home_no_plan_title
import io.fitplatform.shared.resources.home_nothing_today_title
import io.fitplatform.shared.resources.home_rest_day_title
import io.fitplatform.shared.resources.widget_not_saved_text
import io.fitplatform.shared.resources.widget_not_saved_title
import io.fitplatform.shared.resources.widget_sign
import io.fitplatform.shared.uiText
import kotlin.time.Clock
import kotlinx.coroutines.flow.first
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.daysUntil
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import kotlinx.datetime.todayIn

/** What the home screen widget shows, in words: today large, then the week so far. */
data class TodayCard(
    /** "Today". */
    val heading: String,
    val title: String,
    val line: String?,
    /** "23 km"; null without a saved week, or nothing to say. */
    val week: String?,
    /** "22 to go", "45 km planned". */
    val weekNote: String?,
    /** How much of the week's planned distance is run, from 0 to 1; null when no distance is planned. */
    val progress: Float?,
    /** A street of yours that is about to go; null when none is. */
    val sign: String? = null,
    /** The same for a screen reader. */
    val signSpoken: String? = null,
)

/** The phone's home screen widgets: drawn again when what they show may have changed. */
fun interface HomeWidgets {
    fun update()
}

/**
 * The widget's card, from the calendar saved on this phone: what the Today screen says, so it works offline and
 * matches the app. Nothing saved (signed out, or this week never opened): it says to open the app.
 */
class TodayWidget(
    private val training: TrainingRepository,
    private val profiles: ProfileRepository? = null,
    private val streets: StreetsRepository? = null,
    private val clock: Clock = ServerClock,
    private val zone: () -> TimeZone = { TimeZone.currentSystemDefault() },
    private val words: suspend (UiText) -> String = { it.load() },
) {
    suspend fun card(): TodayCard {
        val today = clock.todayIn(zone())
        val sign = sign(today)
        return card(today).copy(sign = sign, signSpoken = sign?.let { words(uiText(Res.string.widget_sign, it)) })
    }

    /** As last saved, the days since then taken off. Who is one run away is only known on the day itself. */
    private suspend fun sign(today: LocalDate): String? {
        val gone = (streets?.savedAt() ?: return null).toLocalDateTime(zone()).date.daysUntil(today)
        return streets.observe().first()?.territory?.loose?.firstOrNull { it.daysLeft >= gone && (gone == 0 || it.daysLeft < AreaDto.SOON) }?.name
    }

    private suspend fun card(today: LocalDate): TodayCard {
        val monday = TrainingFormat.monday(today)
        val heading = words(uiText(Res.string.date_today))
        val saved = training.cachedCalendar(monday, monday.plus(DatePeriod(days = 13)))
        val week = saved?.weeks?.firstOrNull { it.startsOn == monday }
            ?: return TodayCard(heading, words(uiText(Res.string.widget_not_saved_title)), words(uiText(Res.string.widget_not_saved_text)), null, null, null)
        val units = profiles?.observe()?.first()?.unitSystem ?: UnitSystem.METRIC
        val day = week.days.firstOrNull { it.date == today }
        val workouts = day?.workouts.orEmpty()
        val toDo = workouts.firstOrNull { TrainingFormat.state(it, today) == WorkoutState.PLANNED }
        val done = workouts.firstOrNull { TrainingFormat.state(it, today) == WorkoutState.DONE }
        val matched = week.matchedActivities()
        val run = day?.activities.orEmpty().firstOrNull { it.id !in matched }
        val next = saved.weeks.flatMap { it.days }.filter { it.date > today }.sortedBy { it.date }.flatMap { it.workouts }
            .firstOrNull { TrainingFormat.state(it, today) == WorkoutState.PLANNED }
        val nextLine = next?.let { uiText(Res.string.home_next_run, Dates.comingWords(it.scheduledOn, today), WorkoutWords.nameAndSize(it, units)) }
        val (title, line) = when {
            toDo != null -> words(toDo.title) to words(WorkoutWords.line(toDo, units)).replaceFirstChar { it.uppercase() }
            done != null -> words(done.title) to words(workoutLine(done, units))
            run != null -> run.name to words(ActivityFormat.lineWithSize(run, units))
            saved.currentPlan == null && next == null -> words(uiText(Res.string.home_no_plan_title)) to null
            else -> words(uiText(if (day?.restDay == true) Res.string.home_rest_day_title else Res.string.home_nothing_today_title)) to nextLine?.let { words(it) }
        }
        // As on the Today screen: "23 km", "22 to go"; before the first run only "45 km planned".
        val (ran, note) = thisWeekWords(week, today, units)
        val progress = if (week.planned.meters > 0) (week.actual.meters.toFloat() / week.planned.meters).coerceIn(0f, 1f) else null
        return TodayCard(heading, title, line, ran?.let { words(it) }, note?.let { words(it) }, progress)
    }
}
