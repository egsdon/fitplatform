package io.fitplatform.shared.rank

import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.rank.Points
import io.fitplatform.contracts.rank.Season
import io.fitplatform.domain.ActivityRepository
import io.fitplatform.domain.ActivitySummary
import io.fitplatform.domain.ReminderSettings
import io.fitplatform.domain.ServerClock
import io.fitplatform.shared.activities.ActivityFormat
import kotlin.time.Clock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.todayIn

/** How a season went: the best rank of it, and what was run. */
data class SeasonOver(val season: Season, val rank: Rank, val meters: Double, val runs: Int, val seconds: Double) {
    companion object {
        /** How long Home speaks of a season after it ended. */
        const val NEWS_DAYS = 21

        fun before(season: Season): Season = Season.of(season.start.minus(DatePeriod(days = 1)))

        /** Null for a season without a run; for the one going on, as it stands [today]. */
        fun of(runs: List<ActivitySummary>, season: Season, today: LocalDate, zone: TimeZone): SeasonOver? {
            val most = Points(RankMath.counted(runs, zone), today).bySeason().firstOrNull { it.first == season }?.second ?: return null
            val its = runs.filter { it.sport == Sport.RUNNING && ActivityFormat.localStart(it.startAt, it.utcOffsetS, zone).date in season }
            return SeasonOver(season, RankMath.at(most) ?: return null, its.sumOf { it.distanceM ?: 0.0 }, its.size, its.sumOf { it.movingS ?: it.elapsedS ?: 0.0 })
        }
    }
}

/** The season that ended last, news until its page was opened. */
class SeasonBook(
    private val activities: ActivityRepository,
    private val settings: ReminderSettings,
    private val clock: Clock = ServerClock,
    private val zone: () -> TimeZone = { TimeZone.currentSystemDefault() },
    /** Without Plus. */
    private val locked: Flow<Boolean> = flowOf(false),
) {
    private val seen = MutableStateFlow(settings.seasonSeen())

    /** The one that ended last, by today. */
    fun last(): Season = SeasonOver.before(Season.of(clock.todayIn(zone())))

    fun observe(season: Season): Flow<SeasonOver?> =
        activities.observe(Sport.RUNNING).map { SeasonOver.of(it, season, clock.todayIn(zone()), zone()) }.distinctUntilChanged().flowOn(Dispatchers.Default)

    fun news(): Flow<SeasonOver?> = combine(activities.observe(Sport.RUNNING), seen, locked) { runs, seen, closed ->
        val today = clock.todayIn(zone())
        val over = last()
        if (closed || seen == over.start || today >= over.next.start.plus(DatePeriod(days = SeasonOver.NEWS_DAYS))) null else SeasonOver.of(runs, over, today, zone())
    }.distinctUntilChanged().flowOn(Dispatchers.Default)

    fun see(season: Season) {
        if (season == last()) keep(season.start)
    }

    /** Signed out. */
    fun forget() = keep(null)

    private fun keep(start: LocalDate?) {
        seen.value = start
        settings.seeSeason(start)
    }
}
