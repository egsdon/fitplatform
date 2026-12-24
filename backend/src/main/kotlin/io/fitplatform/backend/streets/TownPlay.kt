package io.fitplatform.backend.streets

import io.fitplatform.backend.activity.ActivityMetrics
import io.fitplatform.backend.activity.ActivityRepository
import io.fitplatform.backend.common.ApiException
import io.fitplatform.backend.common.instant
import io.fitplatform.backend.common.toOffsetDateTime
import io.fitplatform.backend.common.userId
import io.fitplatform.backend.common.uuid
import io.fitplatform.backend.friends.FriendRepository
import io.fitplatform.backend.journey.decodePolyline
import io.fitplatform.backend.plus.PlusService
import io.fitplatform.backend.safety.Blocks
import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.activity.StreamMetric
import io.fitplatform.contracts.api.error.ErrorCodes
import io.fitplatform.contracts.api.error.FieldError
import io.fitplatform.contracts.api.streets.SegmentDto
import io.fitplatform.contracts.api.streets.SegmentPlaceDto
import io.fitplatform.contracts.api.streets.SegmentRequest
import io.fitplatform.contracts.api.streets.TownPlayDto
import io.fitplatform.contracts.rank.PointRun
import java.time.Clock
import java.util.UUID
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.seconds
import kotlin.time.toKotlinInstant
import kotlinx.datetime.plus
import org.springframework.http.HttpStatus
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RestController

/** Segments, between those who play for the streets of one town. */
@Service
class TownPlay(
    private val jdbc: JdbcClient,
    private val streets: StreetsService,
    private val sharing: StreetsRepository,
    private val activities: ActivityRepository,
    private val friends: FriendRepository,
    private val blocks: Blocks,
    private val plus: PlusService,
    private val clock: Clock,
) {
    private class Segment(val id: UUID, val n: Long, val userId: UUID?, val street: String?, val line: String, val meters: Int)

    fun of(userId: UUID): TownPlayDto {
        val shares = sharing.shares(userId)
        val town = streets.playground(userId) ?: return TownPlayDto(sharing = shares)
        plus.need(userId)
        val unseen = blocks.hidden(userId)
        val others = if (!shares) emptyList() else streets.players(town.id).filter { it.id != userId && it.id !in unseen && plus.has(it.id) }.map { it.id to it.name }
        val players = (listOf(userId to friends.name(userId)) + others).toMap()
        val segments = segments(town.id)
        for (player in players.keys) look(player, town.id, segments)
        return TownPlayDto(town.name, shares, if (shares) lists(userId, segments, players) else emptyList())
    }

    private fun segments(city: String): List<Segment> = jdbc.sql("select id, n, user_id, street, line, meters from segment where city_id = :c order by n").param("c", city)
        .query { rs, _ -> Segment(rs.uuid("id"), rs.getLong("n"), rs.getObject("user_id") as UUID?, rs.getString("street"), rs.getString("line"), rs.getInt("meters")) }.list()

    private fun lists(userId: UUID, segments: List<Segment>, players: Map<UUID, String>): List<SegmentDto> {
        val best = jdbc.sql(
            "select t.segment_id, t.user_id, min(t.seconds) as seconds from segment_try t join segment s on s.id = t.segment_id where t.user_id in (:players) group by t.segment_id, t.user_id",
        ).param("players", players.keys).query { rs, _ -> Triple(rs.uuid("segment_id"), rs.uuid("user_id"), rs.getInt("seconds")) }.list().groupBy { it.first }
        // Those most of the players ran first, then the newest.
        return segments.sortedWith(compareByDescending<Segment> { best[it.id]?.size ?: 0 }.thenByDescending { it.n }).take(SHOWN).map { s ->
            val places = best[s.id].orEmpty().sortedWith(compareBy({ it.third }, { it.second })).map { (_, who, seconds) -> SegmentPlaceDto(players.getValue(who), seconds, you = who == userId, id = who.toString()) }
            SegmentDto(s.id.toString(), s.street, s.line, s.meters, places, mine = s.userId == userId)
        }
    }

    /** Looks at the runs that haven't been looked at since the newest segment came. */
    private fun look(userId: UUID, city: String, segments: List<Segment>) {
        val newest = segments.lastOrNull()?.n ?: 0
        val runs = jdbc.sql(
            """
            select a.id, c.up_to from activity a left join town_checked c on c.activity_id = a.id
            where a.user_id = :u and a.sport = 'RUNNING' and a.source <> 'MANUAL' and a.deleted_at is null and a.start_lat is not null and coalesce(a.avg_speed_mps, 0) <= :fastest
            and a.start_at >= :from and (c.up_to is null or c.up_to < :n)
            """,
        ).param("u", userId).param("fastest", PointRun.FASTEST_MPS).param("from", (now() - LOOKS_BACK).toOffsetDateTime()).param("n", newest)
            .query { rs, _ -> rs.uuid("id") to rs.getObject("up_to") as Long? }.list()
        for ((id, upTo) in runs) {
            val track = track(id)
            if (track != null) {
                for (s in segments) if (s.n > (upTo ?: 0)) {
                    val seconds = Stretch(decodePolyline(s.line), s.meters.toDouble()).best(track) ?: continue
                    jdbc.sql("insert into segment_try (segment_id, activity_id, user_id, seconds) values (:s, :a, :u, :t) on conflict do nothing")
                        .param("s", s.id).param("a", id).param("u", userId).param("t", seconds.roundToInt()).update()
                }
            }
            jdbc.sql("insert into town_checked (activity_id, up_to) values (:a, :n) on conflict (activity_id) do update set up_to = greatest(town_checked.up_to, excluded.up_to)")
                .param("a", id).param("n", newest).update()
        }
    }

    private fun track(activity: UUID): Track? {
        val s = activities.streams(activity, setOf(StreamMetric.TIME_OFFSET, StreamMetric.LAT, StreamMetric.LNG)).associate { it.metric to it.values }
        return Track(s[StreamMetric.TIME_OFFSET] ?: return null, s[StreamMetric.LAT] ?: return null, s[StreamMetric.LNG] ?: return null).takeIf { it.size > 1 }
    }

    /** Takes a part of one's own run as a new segment. */
    @Transactional
    fun pick(userId: UUID, request: SegmentRequest) {
        val run = runCatching { UUID.fromString(request.activityId) }.getOrNull()
        val own = run != null && jdbc.sql("select 1 from activity where id = :a and user_id = :u and sport = 'RUNNING' and deleted_at is null").param("a", run).param("u", userId).query(Int::class.java).optional().isPresent
        if (!own) throw notFound("Run")
        plus.need(userId)
        if (!sharing.shares(userId)) throw refuse("Only those who play in town can pick a segment")
        val town = streets.playground(userId) ?: throw refuse("Your town's streets aren't here yet")
        val track = track(run!!) ?: throw refuse("This run has no route")
        val part = track.points.indices.filter { track.seconds[it] >= request.fromS && track.seconds[it] <= request.toS }
        if (part.size < 2) throw refuse("This run has no route there")
        val meters = (track.along[part.last()] - track.along[part.first()]).roundToInt()
        if (meters !in SegmentDto.MIN_M..SegmentDto.MAX_M) throw ApiException.validation(listOf(FieldError("toS", "INVALID", "Pick ${SegmentDto.MIN_M} m to ${SegmentDto.MAX_M / 1000} km")))
        val line = part.map { track.points[it] }
        if (metersOver(town.lat to town.lng, line.first()) > AROUND_M) throw refuse("This isn't in your town")
        // Everyone in town sees it: it mustn't begin or end at this runner's door.
        val door = Doorstep.of(jdbc, userId)
        val doors = listOf(track.points.first(), track.points.last()).map { (la, ln) -> Doorstep.around(door, la, ln) }
        if (line.any { p -> doors.any { metersOver(it, p) <= Doorstep.HIDDEN_M } }) throw refuse("Too close to where your run starts or ends")
        if (segments(town.id).count { it.userId == userId } >= EACH) throw refuse("You have $EACH segments: take one away first")
        val at = town.map.along(DoubleArray(line.size) { line[it].first }, DoubleArray(line.size) { line[it].second })
        val street = at.filter { town.streets[town.map.street(it)].name != null }.groupBy { town.streets[town.map.street(it)].name }.maxByOrNull { (_, pieces) -> pieces.sumOf(town.map::length) }?.key
        jdbc.sql("insert into segment (id, city_id, user_id, street, line, meters, created_at) values (:s, :c, :u, :name, :line, :m, :now)")
            .param("s", UUID.randomUUID()).param("c", town.id).param("u", userId).param("name", street).param("line", ActivityMetrics.encodePolyline(line))
            .param("m", meters).param("now", now().toOffsetDateTime()).update()
    }

    fun drop(userId: UUID, segment: UUID) {
        if (jdbc.sql("delete from segment where id = :s and user_id = :u").param("s", segment).param("u", userId).update() == 0) throw notFound("Segment")
    }

    private fun now() = clock.instant().toKotlinInstant()
    private fun notFound(what: String) = ApiException(HttpStatus.NOT_FOUND, ErrorCodes.NOT_FOUND, "$what not found")
    private fun refuse(why: String) = ApiException(HttpStatus.UNPROCESSABLE_CONTENT, ErrorCodes.INVALID_STATE, why)

    private companion object {
        val LOOKS_BACK = 90.days

        /** Segments of one runner in a town, and those shown. */
        const val EACH = 5
        const val SHOWN = 30
        const val AROUND_M = 15_000.0
    }
}

@RestController
class TownPlayController(private val play: TownPlay) {
    @GetMapping(ApiPaths.STREETS_PLAY)
    fun all(@AuthenticationPrincipal jwt: Jwt): TownPlayDto = play.of(jwt.userId())

    @PostMapping(ApiPaths.STREET_SEGMENTS)
    fun pick(@AuthenticationPrincipal jwt: Jwt, @RequestBody request: SegmentRequest): TownPlayDto {
        play.pick(jwt.userId(), request)
        return play.of(jwt.userId())
    }

    @DeleteMapping(ApiPaths.STREET_SEGMENT)
    fun drop(@AuthenticationPrincipal jwt: Jwt, @PathVariable id: UUID): TownPlayDto {
        play.drop(jwt.userId(), id)
        return play.of(jwt.userId())
    }
}
