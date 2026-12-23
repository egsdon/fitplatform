package io.fitplatform.backend.friends

import io.fitplatform.backend.common.toOffsetDateTime
import io.fitplatform.backend.common.uuid
import io.fitplatform.contracts.api.friends.SeasonAward
import io.fitplatform.contracts.api.friends.SeasonAwardDto
import io.fitplatform.contracts.api.friends.WonAwardDto
import io.fitplatform.contracts.api.friends.WonAwardsDto
import io.fitplatform.contracts.rank.Season
import java.util.UUID
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.toJavaLocalDate
import kotlinx.datetime.toKotlinLocalDate
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

/** What a runner and their friends won in a season that is over, from runs their friends may see. */
@Service
class SeasonAwards(private val jdbc: JdbcClient) {
    private class Sums(val meters: Double, val runs: Double, val longest: Double, val climb: Double, val early: Double)

    /** [all] are the runner and their friends with their names; [points] the most each had. What the runner won is kept. */
    @Transactional
    fun of(userId: UUID, season: Season, all: List<Pair<UUID, String>>, points: Map<UUID, Int>, zone: TimeZone): List<SeasonAwardDto> {
        val sums = sums(userId, season, all.map { it.first }, zone)
        if (sums.size < 2) return emptyList()
        val names = all.toMap()
        fun best(award: SeasonAward, value: (UUID, Sums) -> Double): SeasonAwardDto? {
            // As good as each other: whoever ran further.
            val (id, its) = sums.entries.maxWith(compareBy({ value(it.key, it.value) }, { it.value.meters }, { it.key.toString() }))
            return value(id, its).takeIf { it > 0 }?.let { SeasonAwardDto(award, names.getValue(id), it, you = id == userId) }
        }
        val awards = listOfNotNull(
            best(SeasonAward.CHAMPION) { id, _ -> (points[id] ?: 0).toDouble() },
            best(SeasonAward.DISTANCE) { _, s -> s.meters },
            best(SeasonAward.RUNS) { _, s -> s.runs },
            best(SeasonAward.LONGEST) { _, s -> s.longest },
            best(SeasonAward.CLIMB) { _, s -> s.climb },
            best(SeasonAward.EARLY) { _, s -> s.early },
        )
        // As it was at the first look: who is a friend changes later. Won then stays won.
        awards.filter { it.you }.forEach {
            jdbc.sql("insert into season_award (user_id, season, kind, value) values (:u, :s, :k, :v) on conflict do nothing")
                .param("u", userId).param("s", season.start.toJavaLocalDate()).param("k", it.award.name).param("v", it.value).update()
        }
        return awards
    }

    fun won(userId: UUID): WonAwardsDto = WonAwardsDto(
        jdbc.sql("select season, kind, value from season_award where user_id = :u").param("u", userId).query { rs, _ ->
            WonAwardDto(rs.getObject("season", java.time.LocalDate::class.java).toKotlinLocalDate(), SeasonAward.valueOf(rs.getString("kind")), rs.getDouble("value"))
        }.list().sortedWith(compareByDescending<WonAwardDto> { it.season }.thenBy { it.award }),
    )

    /** Of those who ran in it. */
    private fun sums(userId: UUID, season: Season, who: List<UUID>, zone: TimeZone): Map<UUID, Sums> = jdbc.sql(
        """
        select a.user_id, coalesce(sum(a.distance_m), 0) as meters, count(*) as runs, coalesce(max(a.distance_m), 0) as longest, coalesce(sum(a.total_ascent_m), 0) as climb,
               count(*) filter (where extract(hour from (a.start_at at time zone 'UTC') + make_interval(secs => coalesce(a.utc_offset_s, 0))) between 3 and 6) as early
        from activity a join user_profile p on p.user_id = a.user_id
        where a.user_id in (:who) and a.sport = 'RUNNING' and a.source <> 'MANUAL' and a.deleted_at is null and a.start_at >= :from and a.start_at < :to
          and (a.user_id = :u or p.runs_for <> 'ME' and not a.hidden)
        group by a.user_id
        """,
    ).param("who", who).param("u", userId).param("from", season.start.atStartOfDayIn(zone).toOffsetDateTime()).param("to", season.next.start.atStartOfDayIn(zone).toOffsetDateTime()).query { rs, _ ->
        rs.uuid("user_id") to Sums(rs.getDouble("meters"), rs.getDouble("runs"), rs.getDouble("longest"), rs.getDouble("climb"), rs.getDouble("early"))
    }.list().toMap()
}
