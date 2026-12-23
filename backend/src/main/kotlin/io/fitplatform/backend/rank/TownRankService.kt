package io.fitplatform.backend.rank

import io.fitplatform.backend.common.instant
import io.fitplatform.backend.common.toOffsetDateTime
import io.fitplatform.backend.common.userId
import io.fitplatform.backend.common.uuid
import io.fitplatform.backend.profile.ProfileRepository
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

    /** Everyone who joined, in any town, with their name. */
    fun runners(): List<Pair<UUID, String>> =
        jdbc.sql("select user_id, display_name from user_profile where share_rank order by user_id").query { rs, _ -> rs.uuid("user_id") to rs.getString("display_name") }.list()

    /** What counts for points of the runs since [from]; those without an offset of their own are read in [zone]. */
    fun runs(userId: UUID, from: Instant, zone: TimeZone): List<PointRun> = jdbc.sql(
        """
        select start_at, utc_offset_s, moving_s, elapsed_s, avg_speed_mps from activity
        where user_id = :u and sport = 'RUNNING' and source <> 'MANUAL' and deleted_at is null and start_at >= :from
        """,
    ).param("u", userId).param("from", from.toOffsetDateTime()).query { rs, _ ->
        val at = (rs.getObject("utc_offset_s") as Int?)?.let { UtcOffset(seconds = it).asTimeZone() } ?: zone
        listOfNotNull(PointRun.of(rs.instant("start_at").toLocalDateTime(at), rs.getObject("moving_s") as Double?, rs.getObject("elapsed_s") as Double?, rs.getObject("avg_speed_mps") as Double?))
    }.list().flatten()
}

/** [month] is the last 28 days, what a rank goes by; [week] is since Monday. */
data class PointsNow(val month: Int, val week: Int)

/** A runner's points now, by their own clock, as their phone counts them. */
@Service
class RunnerPoints(private val repo: TownRankRepository, private val profiles: ProfileRepository, private val clock: Clock) {
    fun of(userId: UUID): PointsNow = with(userId) { points, today -> PointsNow(points.on(today), points.week(today)) }

    /** Those of each of the last [weeks] finished weeks, the newest first; more than 4 would reach past what is read. */
    fun finished(userId: UUID, weeks: Int): List<Int> = with(userId) { points, today ->
        val sunday = Challenges.monday(today).minus(DatePeriod(days = 1))
        (0 until weeks).map { points.week(sunday.minus(DatePeriod(days = 7 * it))) }
    }

    /** The most there were on any day of [season], one that is over. */
    fun best(userId: UUID, season: Season): Int {
        val zone = zone(userId)
        // The challenges of its first week look at the weeks before.
        val from = season.start.minus(DatePeriod(days = Points.LOOKS_BACK_DAYS - Points.DAYS)).atStartOfDayIn(zone)
        return Points(repo.runs(userId, from, zone), season.last).bySeason().firstOrNull { it.first == season }?.second ?: 0
    }

    fun zone(userId: UUID): TimeZone = profiles.find(userId)?.timezone?.let { runCatching { TimeZone.of(it) }.getOrNull() } ?: TimeZone.UTC

    private fun <T> with(userId: UUID, use: (Points, LocalDate) -> T): T {
        val zone = zone(userId)
        val now = clock.instant().toKotlinInstant()
        val today = now.toLocalDateTime(zone).date
        return use(Points(repo.runs(userId, now - Points.LOOKS_BACK_DAYS.days, zone), today), today)
    }
}

/** The ranking of the runners in one town, by the same points as the rank on the phone. */
@Service
class TownRankService(
    private val repo: TownRankRepository,
    private val streets: StreetsService,
    private val points: RunnerPoints,
    private val blocks: Blocks,
) {
    fun of(userId: UUID): TownRankDto {
        val town = streets.townOf(userId) ?: return TownRankDto(joined = repo.joined(userId))
        if (!repo.joined(userId)) return TownRankDto(town.name)
        val hidden = blocks.hidden(userId)
        val runners = repo.runners().filter { (id, _) -> id == userId || id !in hidden && streets.townOf(id)?.id == town.id }
        return TownRankDto(
            town.name, joined = true,
            runners = runners.map { (id, name) -> TownRunnerDto(name, points.of(id).month, you = id == userId, id = id.toString()) }.sortedWith(compareByDescending<TownRunnerDto> { it.points }.thenBy { it.name }),
        )
    }

    fun join(userId: UUID, on: Boolean): TownRankDto {
        repo.join(userId, on)
        return of(userId)
    }
}

@RestController
class TownRankController(private val ranks: TownRankService) {
    @GetMapping(ApiPaths.RANK_TOWN)
    fun all(@AuthenticationPrincipal jwt: Jwt): TownRankDto = ranks.of(jwt.userId())

    @PutMapping(ApiPaths.RANK_TOWN)
    fun join(@AuthenticationPrincipal jwt: Jwt, @RequestBody request: TownRankRequest): TownRankDto = ranks.join(jwt.userId(), request.joined)
}
