package io.fitplatform.shared.reminders

import androidx.compose.runtime.Composable
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.contracts.rank.Birthday
import io.fitplatform.contracts.rank.Season
import io.fitplatform.domain.ActivityRepository
import io.fitplatform.domain.ActivitySummary
import io.fitplatform.domain.MorningReminder
import io.fitplatform.domain.NoteStyle
import io.fitplatform.domain.ProfileRepository
import io.fitplatform.domain.ReminderSettings
import io.fitplatform.domain.RunNewsSettings
import io.fitplatform.domain.ServerClock
import io.fitplatform.domain.SkySettings
import io.fitplatform.domain.TrainingRepository
import io.fitplatform.shared.AppPage
import io.fitplatform.shared.Dates
import io.fitplatform.shared.UiText
import io.fitplatform.shared.calendar.TrainingFormat
import io.fitplatform.shared.calendar.WorkoutState
import io.fitplatform.shared.calendar.WorkoutWords
import io.fitplatform.shared.calendar.title
import io.fitplatform.shared.load
import io.fitplatform.shared.rank.RankWords
import io.fitplatform.shared.rank.SeasonOver
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.birthday_happy
import io.fitplatform.shared.resources.birthday_own
import io.fitplatform.shared.resources.birthday_own_plain
import io.fitplatform.shared.resources.notify_evening
import io.fitplatform.shared.resources.notify_quiet
import io.fitplatform.shared.resources.plus_trial_cancel
import io.fitplatform.shared.resources.plus_trial_ends
import io.fitplatform.shared.resources.reminder_best
import io.fitplatform.shared.resources.reminder_title
import io.fitplatform.shared.resources.season_finished
import io.fitplatform.shared.resources.season_over
import io.fitplatform.shared.sky.BestTime
import io.fitplatform.shared.sky.clock
import io.fitplatform.shared.uiText
import kotlin.time.Clock
import kotlin.time.Instant
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlinx.datetime.todayIn

/** A notification at [at], with its words. A run day's [id] is the day's, so a day has one at most. */
data class Nudge(val id: Int, val at: Instant, val title: String, val text: String, /** What a tap opens; null for Home. */ val page: AppPage? = null)

/** The phone's own notifications. */
interface Notifier {
    /** Replaces every nudge this app scheduled before with [nudges]. */
    fun replace(nudges: List<Nudge>)

    /** Shows [nudge] now, as a note about a run: apart from the scheduled ones. */
    fun show(nudge: Nudge)
}

/** Asks to show notifications, if not asked before; [onResult] says whether they may be shown. */
@Composable
expect fun rememberAskToNotify(onResult: (Boolean) -> Unit): () -> Unit

/**
 * The scheduled notifications. The morning reminder: on each of the next [DAYS] days with a workout planned, a
 * notification at the chosen time saying what it is; nothing for rest days. And Monday's look back at last week, when
 * on. Worked out from what is saved on this phone, each time the app reads it and at each [BackgroundCheck], so a
 * moved workout moves its reminder.
 */
class MorningReminders(
    private val training: TrainingRepository,
    private val settings: ReminderSettings,
    private val notifier: Notifier,
    private val profiles: ProfileRepository? = null,
    private val activities: ActivityRepository? = null,
    /** Where the last forecast is kept, to say when it is best to go. */
    private val sky: SkySettings? = null,
    private val clock: Clock = ServerClock,
    private val zone: () -> TimeZone = { TimeZone.currentSystemDefault() },
    private val words: suspend (UiText) -> String = { it.load() },
) {
    private val one = Mutex()

    suspend fun refresh() = one.withLock {
        val reminder = settings.read()
        val news = settings.readNews()
        val weekly = news.weekly && activities != null
        val skipped = news.skipped && activities != null
        val tz = zone()
        val now = clock.now()
        val any = reminder.on || news.copy(style = RunNewsSettings().style) != RunNewsSettings()
        val dates = listOfNotNull(trialEnd(tz, now), if (news.birthdays) birthday(news.style, tz, now) else null, if (any) seasonEnd(tz, now) else null)
        if (!reminder.on && !weekly && !skipped) return@withLock notifier.replace(dates.sortedBy { it.at })
        val units = profiles?.observe()?.first()?.unitSystem ?: UnitSystem.METRIC
        val runDays = if (reminder.on) runDays(reminder, news.style, tz, now, units) else emptyList()
        val recap = if (weekly) NewsWords.recap(activities.observe().first(), now, tz, units)?.let {
            Nudge(RECAP_ID + it.monday.toEpochDays().toInt(), it.at, words(it.title), told(it.text, Jokes.week(news.style, it.monday.toEpochDays().toInt())), AppPage(AppPage.Kind.WEEK, "${it.monday.minus(DatePeriod(days = 7))}"))
        } else null
        val nudges = if (skipped) skipped(activities.observe().first(), news.style, tz, now) else emptyList()
        notifier.replace((runDays + nudges + dates + listOfNotNull(recap)).sortedBy { it.at })
    }

    /** Two days before a free trial turns into a paid one: nobody should pay by forgetting. Always, whatever else is on. */
    private suspend fun trialEnd(tz: TimeZone, now: Instant): Nudge? {
        val last = settings.trialEnds()?.toLocalDateTime(tz)?.date ?: return null
        val at = LocalDateTime(last.minus(DatePeriod(days = TRIAL_NOTICE_DAYS)), LocalTime(TRIAL_HOUR, 0)).toInstant(tz)
        return if (at <= now) null else Nudge(TRIAL_ID, at, words(uiText(Res.string.plus_trial_ends, Dates.dayMonth(last))), words(uiText(Res.string.plus_trial_cancel)), AppPage(AppPage.Kind.PLUS))
    }

    private fun soon(day: LocalDate, tz: TimeZone, now: Instant): Instant? =
        LocalDateTime(day, LocalTime(DATE_HOUR, 0)).toInstant(tz).takeIf { it > now && day < clock.todayIn(tz).plus(DatePeriod(days = DAYS)) }

    /** Your own. */
    private suspend fun birthday(style: NoteStyle, tz: TimeZone, now: Instant): Nudge? {
        val p = profiles?.observe()?.first() ?: return null
        val born = p.birthDate ?: return null
        val year = clock.todayIn(tz).year
        val at = listOf(year, year + 1).firstNotNullOfOrNull { soon(Birthday.inYear(born, it), tz, now) } ?: return null
        return Nudge(BIRTHDAY_ID, at, words(uiText(Res.string.birthday_happy, p.displayName.substringBefore(' '))), words(uiText(if (style == NoteStyle.PLAIN) Res.string.birthday_own_plain else Res.string.birthday_own)))
    }

    /** The first morning of a new season: how the last one went, as far as it is known by now. */
    private suspend fun seasonEnd(tz: TimeZone, now: Instant): Nudge? {
        val today = clock.todayIn(tz)
        val season = Season.of(today)
        val (over, at) = listOf(SeasonOver.before(season), season).firstNotNullOfOrNull { s -> soon(s.next.start, tz, now)?.let { s to it } } ?: return null
        val end = SeasonOver.of(activities?.observe()?.first() ?: return null, over, today, tz) ?: return null
        return Nudge(SEASON_ID, at, words(uiText(Res.string.season_over)), words(uiText(Res.string.season_finished, RankWords.name(end.rank))) + ".", AppPage(AppPage.Kind.SEASON, "${over.start}"))
    }

    /** "10 km. Snack unlocked." */
    private suspend fun told(facts: UiText, joke: UiText?): String = listOfNotNull(words(facts), joke?.let { words(it) }).joinToString(". ")

    /**
     * The evening of a run day, today's and tomorrow's, unless it is done by then: only what was read since knows. And
     * after some days without a run.
     */
    private suspend fun skipped(all: List<ActivitySummary>, style: NoteStyle, tz: TimeZone, now: Instant): List<Nudge> {
        val today = clock.todayIn(tz)
        val tomorrow = today.plus(DatePeriod(days = 1))
        fun evening(day: LocalDate) = LocalDateTime(day, LocalTime(EVENING_HOUR, 0)).toInstant(tz)
        val runs = all.filter { it.sport == Sport.RUNNING }.map { it.startAt.toLocalDateTime(tz).date }
        val evenings = training.cachedCalendar(today, tomorrow)?.weeks.orEmpty().flatMap { it.days }.filter { it.date in today..tomorrow && it.date !in runs }.mapNotNull { day ->
            val workout = day.workouts.firstOrNull { it.definition.sport == Sport.RUNNING && TrainingFormat.state(it, today) == WorkoutState.PLANNED } ?: return@mapNotNull null
            val seed = day.date.toEpochDays().toInt()
            Nudge(EVENING_ID + seed, evening(day.date), words(uiText(Res.string.notify_evening, workout.title)), words(Jokes.evening(style, seed)), AppPage(AppPage.Kind.WORKOUT, workout.id))
        }
        val last = runs.maxOrNull()
        val quiet = last?.let { QUIET_DAYS.map { n -> n to it.plus(DatePeriod(days = n)) } }.orEmpty().filter { (_, day) -> evenings.none { it.at == evening(day) } }.map { (n, day) ->
            Nudge(QUIET_ID + day.toEpochDays().toInt(), evening(day), words(uiText(Res.string.notify_quiet, n)), words(Jokes.quiet(style, day.toEpochDays().toInt())))
        }
        return (evenings + quiet).filter { it.at > now }
    }

    private suspend fun runDays(reminder: MorningReminder, style: NoteStyle, tz: TimeZone, now: Instant, units: UnitSystem): List<Nudge> {
        val today = clock.todayIn(tz)
        val last = today.plus(DatePeriod(days = DAYS - 1))
        val calendar = training.cachedCalendar(today, last) ?: return emptyList()
        val time = LocalTime(reminder.minuteOfDay / 60, reminder.minuteOfDay % 60)
        val forecast = sky?.forecast?.takeIf { it.place == sky.place }
        val usual = if (forecast != null) activities?.observe()?.first()?.let { BestTime.usualHour(it, tz) } else null
        return calendar.weeks.flatMap { it.days }.filter { it.date in today..last }.sortedBy { it.date }.mapNotNull { day ->
            val workout = day.workouts.firstOrNull { TrainingFormat.state(it, today) == WorkoutState.PLANNED } ?: return@mapNotNull null
            val at = LocalDateTime(day.date, time).toInstant(tz)
            if (at <= now) return@mapNotNull null
            val line = words(WorkoutWords.line(workout, units)).replaceFirstChar { it.uppercase() }
            val best = if (workout.definition.sport == Sport.RUNNING) BestTime.of(forecast, day.date, at, tz, workout.estimate.durationSeconds, usual, asOf = now)?.bestHour else null
            val text = if (best == null) line else "$line. ${words(uiText(Res.string.reminder_best, best.clock(), BestTime.words(best, units)))}"
            val seed = day.date.toEpochDays().toInt()
            val joke = Jokes.morning(style, seed)?.let { words(it) }
            val full = if (joke == null) text else "${text.removeSuffix(".")}. $joke"
            Nudge(seed, at, words(uiText(Res.string.reminder_title, workout.title)), full, AppPage(AppPage.Kind.WORKOUT, workout.id))
        }
    }

    /** Signed out: nothing more about that account's workouts. */
    fun clear() = notifier.replace(emptyList())

    /** Refreshed when the calendar was read, and never in the way of what the screen was doing. */
    suspend fun refreshQuietly() {
        try {
            refresh()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }
    }

    companion object {
        /** A week ahead: the app, or a check in the background, comes more often than that. */
        const val DAYS = 7

        /** Apart from the run days' ids, which are days since 1970. */
        const val RECAP_ID = 1_000_000
        const val EVENING_ID = 2_000_000
        const val QUIET_ID = 3_000_000
        const val TRIAL_ID = 4_000_000
        const val SEASON_ID = 5_000_000
        const val BIRTHDAY_ID = 6_000_000
        const val EVENING_HOUR = 19
        const val DATE_HOUR = 10
        const val TRIAL_HOUR = 10
        const val TRIAL_NOTICE_DAYS = 2

        /** Days since the last run. Fewer each time: someone who stopped on purpose is left in peace. */
        val QUIET_DAYS = listOf(4, 8, 15)
    }
}

/** "07:00". */
fun clockText(minuteOfDay: Int): String = "${(minuteOfDay / 60).toString().padStart(2, '0')}:${(minuteOfDay % 60).toString().padStart(2, '0')}"
