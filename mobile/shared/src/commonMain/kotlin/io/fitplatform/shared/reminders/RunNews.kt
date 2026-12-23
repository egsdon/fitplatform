package io.fitplatform.shared.reminders

import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.domain.ActivityRepository
import io.fitplatform.domain.ActivitySummary
import io.fitplatform.domain.JourneyRepository
import io.fitplatform.domain.ProfileRepository
import io.fitplatform.domain.ReminderSettings
import io.fitplatform.domain.ServerClock
import io.fitplatform.domain.TrainingRepository
import io.fitplatform.shared.AppPage
import io.fitplatform.shared.UiText
import io.fitplatform.shared.activities.ActivityFormat
import io.fitplatform.shared.activities.SameRoute
import io.fitplatform.shared.calendar.TrainingFormat
import io.fitplatform.shared.joinedBy
import io.fitplatform.shared.journey.JourneyMath
import io.fitplatform.shared.load
import io.fitplatform.shared.progress.RecoveryFormat
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.notify_done
import io.fitplatform.shared.resources.notify_longest_this_year
import io.fitplatform.shared.resources.notify_reached
import io.fitplatform.shared.resources.notify_this_year
import io.fitplatform.shared.resources.notify_trophy
import io.fitplatform.shared.resources.notify_week_title
import io.fitplatform.shared.resources.route_best
import io.fitplatform.shared.resources.runs_count
import io.fitplatform.shared.resources.weeks_in_a_row
import io.fitplatform.shared.trophies.TrophyKind
import io.fitplatform.shared.trophies.TrophyMath
import io.fitplatform.shared.trophies.TrophyWords
import io.fitplatform.shared.uiText
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime

/**
 * A note when a new run comes in, found by a check in the background ([BackgroundCheck]). Only what the app has not
 * shown yet: opening the app marks everything in it as seen. Its words are facts from the runs saved on this phone
 * ("Longest run this year", "500 km this year"), never a guess.
 */
class RunNews(
    private val activities: ActivityRepository,
    private val settings: ReminderSettings,
    private val notifier: Notifier,
    private val training: TrainingRepository? = null,
    private val profiles: ProfileRepository? = null,
    private val journeys: JourneyRepository? = null,
    private val clock: Clock = ServerClock,
    private val zone: () -> TimeZone = { TimeZone.currentSystemDefault() },
    private val words: suspend (UiText) -> String = { it.load() },
) {
    private val one = Mutex()

    /** The app showed what came in: no note about it later. */
    suspend fun seenInApp() = one.withLock {
        activities.observe().first().maxOfOrNull { it.startAt }?.let { newest -> settings.seen(maxOf(newest, settings.seenUpTo() ?: newest)) }
    }

    /** Signed out: the next account starts afresh. */
    fun forget() = settings.seen(null)

    /** After a check without the app: a note about the newest run not seen yet, when notes after a run are on. */
    suspend fun tell() = one.withLock {
        val all = activities.observe().first()
        val newest = all.maxOfOrNull { it.startAt } ?: return@withLock
        val seen = settings.seenUpTo()
        settings.seen(maxOf(newest, seen ?: newest))
        // The first look: everything saved so far is old news.
        if (seen == null || !settings.readNews().afterRun) return@withLock
        val run = all.filter { it.sport == Sport.RUNNING && it.startAt > seen }.maxByOrNull { it.startAt } ?: return@withLock
        // A watch that synced days late: no note about an old run.
        if (clock.now() - run.startAt > LATE) return@withLock
        val units = profiles?.observe()?.first()?.unitSystem ?: UnitSystem.METRIC
        notifier.show(Nudge(run.id.hashCode(), clock.now(), words(special(run, all, units) ?: UiText.Plain(run.name)), listOfNotNull(NewsWords.line(run, units), joke(run)).map { words(it) }.joinToString(". "), AppPage(AppPage.Kind.RUN, run.id)))
    }

    /** A few words in the chosen tone. */
    fun joke(run: ActivitySummary): UiText? = Jokes.after(settings.readNews().style, run, zone())

    /** What is special about [run] among [all], if anything is. */
    suspend fun special(run: ActivitySummary, all: List<ActivitySummary>, units: UnitSystem): UiText? {
        val tz = zone()
        val day = run.startAt.toLocalDateTime(tz).date
        val done = training?.cachedCalendar(day, day)?.weeks?.flatMap { it.days }?.flatMap { it.workouts }
            ?.firstOrNull { it.completedActivityId == run.id }?.definition?.name
        val runs = all.filter { it.sport == Sport.RUNNING }
        val trophy = TrophyMath.earnedBy(TrophyMath.all(runs, tz, units), run.id).firstOrNull()?.kind
        val race = SameRoute.race(run, runs.filter { it.startAt <= run.startAt })
        val routeBest = race != null && race.place == 0 && race.runs.size >= NewsWords.ENOUGH_ON_ROUTE
        val town = journeys?.observe()?.first()?.firstOrNull()?.let { j -> JourneyMath.now(j, runs).postcards.lastOrNull { it.run.id == run.id } }?.stop?.name
        return if (town != null) uiText(Res.string.notify_reached, town) else NewsWords.special(run, runs.filter { it.id != run.id }, done, tz, units, trophy, routeBest)
    }

    private companion object {
        val LATE = 2.days
    }
}

/** What the notes say. */
internal object NewsWords {
    /**
     * A trophy it earned, a new round number of km (or miles) this year, the year's longest run, the planned workout
     * done; null for a run like any other.
     */
    fun special(
        run: ActivitySummary,
        earlier: List<ActivitySummary>,
        done: String?,
        tz: TimeZone,
        units: UnitSystem,
        trophy: TrophyKind? = null,
        routeBest: Boolean = false,
    ): UiText? {
        if (trophy != null) return uiText(Res.string.notify_trophy, TrophyWords.title(trophy, units))
        val year = run.startAt.toLocalDateTime(tz).year
        val thisYear = earlier.filter { it.startAt < run.startAt && it.startAt.toLocalDateTime(tz).year == year }
        val per = if (units == UnitSystem.IMPERIAL) METERS_PER_MILE else 1000.0
        val before = thisYear.sumOf { it.distanceM ?: 0.0 } / per
        val after = before + (run.distanceM ?: 0.0) / per
        val mark = floor(after / STEP).toInt() * STEP
        if (mark >= STEP && floor(before / STEP) < floor(after / STEP)) {
            return uiText(Res.string.notify_this_year, ActivityFormat.distanceUnit(RecoveryFormat.grouped(mark), units))
        }
        val longest = thisYear.maxOfOrNull { it.distanceM ?: 0.0 }
        if (thisYear.size >= ENOUGH_RUNS && longest != null && (run.distanceM ?: 0.0) > longest) return uiText(Res.string.notify_longest_this_year)
        if (routeBest) return uiText(Res.string.route_best)
        if (done != null) return uiText(Res.string.notify_done, done)
        return null
    }

    /** "10.2 km · 52:10 · 5:07 /km". */
    fun line(run: ActivitySummary, units: UnitSystem): UiText = listOfNotNull(
        run.distanceM?.takeIf { it > 0 }?.let { ActivityFormat.distanceUnit(ActivityFormat.distanceNumber(it, units), units) },
        ActivityFormat.duration(run.movingS ?: run.elapsedS)?.let { UiText.Plain(it) },
        ActivityFormat.pace(run.avgSpeedMps, units),
    ).joinedBy()

    /**
     * Monday's look back at last week, at [hour] on the first Monday after [now]; null after a week without a run.
     * The numbers are those saved when it was scheduled: each check and each visit to the app schedules it again.
     */
    fun recap(runs: List<ActivitySummary>, now: Instant, tz: TimeZone, units: UnitSystem, hour: Int = RECAP_HOUR): Recap? {
        val today = now.toLocalDateTime(tz).date
        var monday = today.plus(DatePeriod(days = (DayOfWeek.MONDAY.ordinal - today.dayOfWeek.ordinal + 7) % 7))
        if (LocalDateTime(monday, LocalTime(hour, 0)).toInstant(tz) <= now) monday = monday.plus(DatePeriod(days = 7))
        val byWeek = runs.filter { it.sport == Sport.RUNNING }.groupBy { TrainingFormat.monday(it.startAt.toLocalDateTime(tz).date) }
        val week = monday.minus(DatePeriod(days = 7))
        val last = byWeek[week].orEmpty().ifEmpty { return null }
        var streak = 0
        var w = week
        while (byWeek[w]?.isNotEmpty() == true) {
            streak++
            w = w.minus(DatePeriod(days = 7))
        }
        val meters = last.sumOf { it.distanceM ?: 0.0 }
        val seconds = last.sumOf { it.movingS ?: it.elapsedS ?: 0.0 }.roundToInt()
        val title = uiText(Res.string.notify_week_title, ActivityFormat.distanceUnit(ActivityFormat.distanceNumber(meters, units), units))
        val text = listOfNotNull(
            UiText.Counted(Res.plurals.runs_count, last.size),
            seconds.takeIf { it > 0 }?.let { TrainingFormat.hoursMinutes(it) },
            streak.takeIf { it >= 2 }?.let { UiText.Counted(Res.plurals.weeks_in_a_row, it) },
        ).joinedBy()
        return Recap(monday, LocalDateTime(monday, LocalTime(hour, 0)).toInstant(tz), title, text)
    }

    data class Recap(val monday: LocalDate, val at: Instant, val title: UiText, val text: UiText)

    private const val STEP = 100
    private const val ENOUGH_RUNS = 3

    /** Runs on one route before "your best on this route" says much. */
    const val ENOUGH_ON_ROUTE = 3
    private const val METERS_PER_MILE = 1609.344
    const val RECAP_HOUR = 9
}
