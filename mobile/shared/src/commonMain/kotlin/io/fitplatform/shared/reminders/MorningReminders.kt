package io.fitplatform.shared.reminders

import androidx.compose.runtime.Composable
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.domain.ProfileRepository
import io.fitplatform.domain.ReminderSettings
import io.fitplatform.domain.TrainingRepository
import io.fitplatform.shared.UiText
import io.fitplatform.shared.calendar.TrainingFormat
import io.fitplatform.shared.calendar.WorkoutState
import io.fitplatform.shared.calendar.WorkoutWords
import io.fitplatform.shared.load
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.reminder_title
import io.fitplatform.shared.uiText
import kotlin.time.Clock
import kotlin.time.Instant
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.todayIn

/** A notification at [at], with its words. [id] is the day's, so a day has one at most. */
data class Nudge(val id: Int, val at: Instant, val title: String, val text: String)

/** The phone's own notifications. */
interface Notifier {
    /** Replaces every nudge this app scheduled before with [nudges]. */
    fun replace(nudges: List<Nudge>)
}

/** Asks to show notifications, if not asked before; [onResult] says whether they may be shown. */
@Composable
expect fun rememberAskToNotify(onResult: (Boolean) -> Unit): () -> Unit

/**
 * The morning reminder: on each of the next [DAYS] days with a workout planned, a notification at the chosen time
 * saying what it is. Worked out from the calendar as saved on this phone, each time the app reads it, so a moved
 * workout moves its reminder; nothing for rest days.
 */
class MorningReminders(
    private val training: TrainingRepository,
    private val settings: ReminderSettings,
    private val notifier: Notifier,
    private val profiles: ProfileRepository? = null,
    private val clock: Clock = Clock.System,
    private val zone: () -> TimeZone = { TimeZone.currentSystemDefault() },
    private val words: suspend (UiText) -> String = { it.load() },
) {
    private val one = Mutex()

    suspend fun refresh() = one.withLock {
        val reminder = settings.read()
        if (!reminder.on) return@withLock notifier.replace(emptyList())
        val tz = zone()
        val now = clock.now()
        val today = clock.todayIn(tz)
        val last = today.plus(DatePeriod(days = DAYS - 1))
        val calendar = training.cachedCalendar(today, last) ?: return@withLock notifier.replace(emptyList())
        val units = profiles?.observe()?.first()?.unitSystem ?: UnitSystem.METRIC
        val time = LocalTime(reminder.minuteOfDay / 60, reminder.minuteOfDay % 60)
        val nudges = calendar.weeks.flatMap { it.days }.filter { it.date in today..last }.sortedBy { it.date }.mapNotNull { day ->
            val workout = day.workouts.firstOrNull { TrainingFormat.state(it, today) == WorkoutState.PLANNED } ?: return@mapNotNull null
            val at = LocalDateTime(day.date, time).toInstant(tz)
            if (at <= now) return@mapNotNull null
            Nudge(day.date.toEpochDays().toInt(), at, words(uiText(Res.string.reminder_title, workout.definition.name)), words(WorkoutWords.line(workout, units)).replaceFirstChar { it.uppercase() })
        }
        notifier.replace(nudges)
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
        /** A week ahead: the app is opened more often than that. */
        const val DAYS = 7
    }
}

/** "07:00". */
fun clockText(minuteOfDay: Int): String = "${(minuteOfDay / 60).toString().padStart(2, '0')}:${(minuteOfDay % 60).toString().padStart(2, '0')}"
