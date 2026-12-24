package io.fitplatform.backend.rank

import io.fitplatform.backend.common.instant
import io.fitplatform.backend.common.toOffsetDateTime
import io.fitplatform.backend.common.userId
import io.fitplatform.backend.common.uuid
import io.fitplatform.backend.plus.PlusService
import io.fitplatform.backend.safety.Blocks
import io.fitplatform.backend.streets.StreetsService
import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.rank.TownRankDto
import io.fitplatform.contracts.api.rank.TownRankRequest
import io.fitplatform.contracts.api.rank.TownRunnerDto
import io.fitplatform.contracts.rank.Challenges
import io.fitplatform.contracts.rank.PointRun
import io.fitplatform.contracts.rank.Points
import io.fitplatform.contracts.rank.Season
import java.time.Clock
import java.util.UUID
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant
import kotlin.time.toKotlinInstant
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.UtcOffset
import kotlinx.datetime.asTimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.minus
import kotlinx.datetime.toLocalDateTime
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.stereotype.Repository
import org.springframework.stereotype.Service
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RestController

@Repository
class TownRankRepository(private val jdbc: JdbcClient) {
    fun joined(userId: UUID): Boolean =
        jdbc.sql("select share_rank from user_profile where user_id = :u").param("u", userId).query(Boolean::class.java).optional().orElse(false)

    fun join(userId: UUID, on: Boolean) {
        jdbc.sql("update user_profile set share_rank = :on where user_id = :u").param("on", on).param("u", userId).update()
    }

    /** The clock of each of [of]; UTC for one nobody knows. */
    fun zones(of: Collection<UUID>): Map<UUID, TimeZone> = jdbc.sql("select user_id, timezone from user_profile where user_id = any(cast(:of as uuid[]))")
        .param("of", of.joinToString(",", "{", "}")).query { rs, _ -> rs.uuid("user_id") to rs.getString("timezone") }.list()
        .associate { (id, zone) -> id to (zone?.let { runCatching { TimeZone.of(it) }.getOrNull() } ?: TimeZone.UTC) }

    /** What counts for points of the runs since [from] of everyone in [zones]; those without an offset of their own are read by their runner's clock. */
    fun runs(zones: Map<UUID, TimeZone>, from: Instant): Map<UUID, List<PointRun>> = jdbc.sql(
        """
        select user_id, start_at, utc_offset_s, moving_s, elapsed_s, avg_speed_mps from activity
        where user_id = any(cast(:of as uuid[])) and sport = 'RUNNING' and source <> 'MANUAL' and deleted_at is null and start_at >= :from
        """,
    ).param("of", zones.keys.joinToString(",", "{", "}")).param("from", from.toOffsetDateTime()).query { rs, _ ->
        val id = rs.uuid("user_id")
        val at = (rs.getObject("utc_offset_s") as Int?)?.let { UtcOffset(seconds = it).asTimeZone() } ?: zones.getValue(id)
        id to PointRun.of(rs.instant("start_at").toLocalDateTime(at), rs.getObject("moving_s") as Double?, rs.getObject("elapsed_s") as Double?, rs.getObject("avg_speed_mps") as Double?)
    }.list().groupBy({ it.first }, { it.second }).mapValues { (_, runs) -> runs.filterNotNull() }
}

/** [month] is the last 28 days, what a rank goes by; [week] is since Monday. */
data class PointsNow(val month: Int, val week: Int)

/** A runner's points now, by their own clock, as their phone counts them. */
@Service
class RunnerPoints(private val repo: TownRankRepository, private val clock: Clock) {
    fun of(userId: UUID): PointsNow = of(listOf(userId)).getValue(userId)

    /** Asks the database as often for many as for one. */
    fun of(runners: Collection<UUID>): Map<UUID, PointsNow> = with(runners) { points, today -> PointsNow(points.on(today), points.week(today)) }

    /** Those of each of the last [weeks] finished weeks, the newest first; more than 4 would reach past what is read. */
    fun finished(userId: UUID, weeks: Int): List<Int> = with(listOf(userId)) { points, today ->
        val sunday = Challenges.monday(today).minus(DatePeriod(days = 1))
        (0 until weeks).map { points.week(sunday.minus(DatePeriod(days = 7 * it))) }
    }.getValue(userId)

    /** The most there were on any day of [season], one that is over. */
    fun best(userId: UUID, season: Season): Int {
        val zone = zone(userId)
        // The challenges of its first week look at the weeks before.
        val from = season.start.minus(DatePeriod(days = Points.LOOKS_BACK_DAYS - Points.DAYS)).atStartOfDayIn(zone)
        return Points(repo.runs(mapOf(userId to zone), from)[userId].orEmpty(), season.last).bySeason().firstOrNull { it.first == season }?.second ?: 0
    }

    fun zone(userId: UUID): TimeZone = repo.zones(listOf(userId))[userId] ?: TimeZone.UTC

    private fun <T> with(runners: Collection<UUID>, use: (Points, LocalDate) -> T): Map<UUID, T> {
        val known = repo.zones(runners)
        val zones = runners.associateWith { known[it] ?: TimeZone.UTC }
        val now = clock.instant().toKotlinInstant()
        val runs = repo.runs(zones, now - Points.LOOKS_BACK_DAYS.days)
        return zones.mapValues { (id, zone) -> now.toLocalDateTime(zone).date.let { today -> use(Points(runs[id].orEmpty(), today), today) } }
    }
}

/** The ranking of the runners in one town, by the same points as the rank on the phone. */
@Service
class TownRankService(
    private val repo: TownRankRepository,
    private val streets: StreetsService,
    private val points: RunnerPoints,
    private val blocks: Blocks,
    private val plus: PlusService,
) {
    fun of(userId: UUID): TownRankDto {
        plus.need(userId)
        val town = streets.townOf(userId) ?: return TownRankDto(joined = repo.joined(userId))
        if (!repo.joined(userId)) return TownRankDto(town.name)
        val hidden = blocks.hidden(userId)
        val runners = streets.players(town.id, ranked = true).filter { it.id == userId || it.id !in hidden }
        val points = points.of(runners.map { it.id })
        return TownRankDto(
            town.name, joined = true,
            runners = runners.map { TownRunnerDto(it.name, points.getValue(it.id).month, you = it.id == userId, id = it.id.toString()) }.sortedWith(compareByDescending<TownRunnerDto> { it.points }.thenBy { it.name }),
        )
    }

    fun join(userId: UUID, on: Boolean): TownRankDto {
        // To leave is always possible.
        if (on) plus.need(userId)
        repo.join(userId, on)
        return if (on || plus.active(userId)) of(userId) else TownRankDto()
    }
}

@RestController
class TownRankController(private val ranks: TownRankService) {
    @GetMapping(ApiPaths.RANK_TOWN)
    fun all(@AuthenticationPrincipal jwt: Jwt): TownRankDto = ranks.of(jwt.userId())

    @PutMapping(ApiPaths.RANK_TOWN)
    fun join(@AuthenticationPrincipal jwt: Jwt, @RequestBody request: TownRankRequest): TownRankDto = ranks.join(jwt.userId(), request.joined)
}
