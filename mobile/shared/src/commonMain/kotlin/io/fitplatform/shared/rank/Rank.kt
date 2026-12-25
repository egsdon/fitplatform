package io.fitplatform.shared.rank

import io.fitplatform.contracts.api.activity.ActivitySource
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.rank.PointRun
import io.fitplatform.contracts.rank.Points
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
import kotlinx.coroutines.flow.onEach
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.todayIn

enum class RankTier { BRONZE, SILVER, GOLD, PLATINUM, DIAMOND, LEGEND }

/** A step of the ladder, from [from] points. [division] counts down, 3 to 1, as games do; the top has none. */
data class Rank(val tier: RankTier, val division: Int?, val from: Int)

/** The highest rank there ever was, and the day it was first reached. */
data class BestRank(val on: LocalDate, val rank: Rank)

/** The points and rank on a day. */
data class RankWeek(val on: LocalDate, val points: Int, val rank: Rank?)

data class RankNow(
    val points: Int,
    /** The points [rank] goes by, see [Points.held]. */
    val held: Int,
    /** Null without a run in the last weeks. */
    val rank: Rank?,
    /** The step after it; null at the top. */
    val next: Rank?,
    /** The day it falls below [rank] if you don't run until then; null without a rank. */
    val dropsOn: LocalDate?,
    /** One a week, today last. */
    val weeks: List<RankWeek>,
    val best: BestRank? = null,
) {
    /** From this step to the next, 0 to 1. */
    val share: Float get() {
        val to = next?.from ?: return 1f
        val from = rank?.from ?: 0
        return ((points - from).toFloat() / (to - from)).coerceIn(0f, 1f)
    }
}

/**
 * The rank, by [Points]: each run counts for [DAYS] days. Nothing older says how you run now, so it falls again after a
 * week without running. Time, not distance, so an easy run is worth its minutes.
 */
object RankMath {
    const val DAYS = Points.DAYS
    const val WEEKS = 12

    val LADDER: List<Rank> = listOf(
        RankTier.BRONZE to listOf(1, 60, 120),
        RankTier.SILVER to listOf(180, 260, 340),
        RankTier.GOLD to listOf(420, 540, 660),
        RankTier.PLATINUM to listOf(780, 920, 1060),
        RankTier.DIAMOND to listOf(1200, 1400, 1600),
        RankTier.LEGEND to listOf(1800),
    ).flatMap { (tier, from) -> from.mapIndexed { i, p -> Rank(tier, if (from.size > 1) 3 - i else null, p) } }

    fun at(points: Int): Rank? = LADDER.lastOrNull { points >= it.from }

    fun counted(runs: List<ActivitySummary>, zone: TimeZone): List<PointRun> =
        runs.filter { it.sport == Sport.RUNNING && it.source != ActivitySource.MANUAL }.mapNotNull { r -> PointRun.of(ActivityFormat.localStart(r.startAt, r.utcOffsetS, zone), r.movingS, r.elapsedS, r.avgSpeedMps) }

    /** What a run brought by itself; 0 for one that counts for nothing. */
    fun points(a: ActivitySummary): Int = counted(listOf(a), TimeZone.UTC).sumOf { it.points }

    fun of(runs: List<ActivitySummary>, today: LocalDate, zone: TimeZone): RankNow {
        val counted = counted(runs, zone)
        val all = Points(counted)
        fun points(day: LocalDate): Int = all.on(day)
        val points = points(today)
        val held = all.held(today)
        val rank = at(held)
        val best = all.most()?.let(::at)
        return RankNow(
            points, held, rank, LADDER.firstOrNull { it.from > held },
            dropsOn = rank?.let { r -> (1..DAYS).map { today.plus(DatePeriod(days = it)) }.first { all.held(it) < r.from } },
            weeks = (WEEKS - 1 downTo 0).map { w -> today.minus(DatePeriod(days = 7 * w)).let { d -> RankWeek(d, points(d), at(all.held(d))) } },
            best = best?.let { r -> all.firstWith(r.from)?.let { BestRank(it, r) } },
        )
    }
}

/** The rank of the runs on this phone, and the last one that was shown. */
class RankBook(
    private val activities: ActivityRepository,
    private val settings: ReminderSettings,
    private val clock: Clock = ServerClock,
    private val zone: () -> TimeZone = { TimeZone.currentSystemDefault() },
    /** Without Plus: a climb is no news then, and all of it is with Plus. */
    private val locked: Flow<Boolean> = flowOf(false),
) {
    /** How many steps up the ladder were seen. */
    private val seen = MutableStateFlow(settings.rankSeen())

    fun observe(): Flow<RankNow> = activities.observe(Sport.RUNNING).map { RankMath.of(it, clock.todayIn(zone()), zone()) }.distinctUntilChanged().flowOn(Dispatchers.Default)

    /** The rank while it is higher than the last one seen, else null. Fallen, it is news again on the way back up. */
    fun climbed(): Flow<RankNow?> = combine(observe().onEach { if (step(it) < seen.value) see(it) }, seen, locked) { now, s, closed -> now.takeIf { !closed && step(it) > s } }

    fun see(now: RankNow) = keep(step(now))

    /** Signed out. */
    fun forget() = keep(0)

    private fun keep(steps: Int) {
        if (seen.value == steps) return
        seen.value = steps
        settings.seeRank(steps)
    }

    private fun step(now: RankNow) = RankMath.LADDER.indexOf(now.rank) + 1
}
