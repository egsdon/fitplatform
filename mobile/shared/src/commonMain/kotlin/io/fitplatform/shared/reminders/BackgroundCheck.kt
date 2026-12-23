package io.fitplatform.shared.reminders

import io.fitplatform.domain.ActivityRepository
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.ServerClock
import io.fitplatform.domain.TrainingRepository
import io.fitplatform.shared.calendar.TrainingFormat
import io.fitplatform.shared.widget.HomeWidgets
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Clock
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.todayIn

/**
 * What the phone does now and then without the app open: Android every half hour or so, iOS when it allows. Pulls
 * new runs and this fortnight's calendar from the server (which looks at Garmin itself), then sets the reminders
 * again, draws the widget and tells about a new run a rival in front, or a street taken. No push service needed; a push, where there is one, runs it too.
 */
class BackgroundCheck(
    private val signedIn: () -> Boolean,
    private val activities: ActivityRepository,
    private val training: TrainingRepository,
    private val reminders: MorningReminders,
    private val news: RunNews,
    private val rival: RivalNews? = null,
    private val widgets: HomeWidgets? = null,
    private val forecast: suspend () -> Unit = {},
    private val recordings: suspend () -> Unit = {},
    private val streets: StreetNews? = null,
    private val birthdays: BirthdayNews? = null,
    private val follows: FollowNews? = null,
    private val clock: Clock = ServerClock,
    private val zone: () -> TimeZone = { TimeZone.currentSystemDefault() },
) {
    private val one = Mutex()

    /** True when something new came in. */
    suspend fun run(): Boolean = one.withLock {
        if (!signedIn()) return@withLock false
        quietly { recordings() }
        val synced = quietly { activities.sync() }
        val monday = TrainingFormat.monday(clock.todayIn(zone()))
        quietly { training.refreshCalendar(monday, monday.plus(DatePeriod(days = 13))) }
        quietly { forecast() }
        reminders.refreshQuietly()
        quietly { widgets?.update() }
        quietly { news.tell() }
        quietly { rival?.tell() }
        quietly { streets?.tell() }
        quietly { birthdays?.tell() }
        quietly { follows?.tell() }
        (synced as? Outcome.Success)?.value?.let { it > 0 } == true
    }

    private suspend fun <T> quietly(block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }
}
