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
import io.fitplatform.contracts.api.streets.TreasureDto
import io.fitplatform.contracts.rank.Challenges
import io.fitplatform.contracts.rank.PointRun
import java.security.SecureRandom
import java.time.Clock
import java.util.UUID
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlin.time.toKotlinInstant
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.daysUntil
import kotlinx.datetime.plus
import kotlinx.datetime.toJavaLocalDate
import kotlinx.datetime.toKotlinLocalDate
import kotlinx.datetime.toLocalDateTime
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

/** Segments and the treasure run, between those who play for the streets of one town. */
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
    private class Hidden(val lat: Double, val lng: Double, val seed: Long)

    fun of(userId: UUID): TownPlayDto {
        val shares = sharing.shares(userId)
        val town = streets.playground(userId) ?: return TownPlayDto(sharing = shares)
        plus.need(userId)
        val monday = monday(now())
        val hidden = hidden(town, monday)
        val unseen = blocks.hidden(userId)
        val others = if (!shares) emptyList() else streets.players(town.id).filter { it.id != userId && it.id !in unseen && plus.has(it.id) }.map { it.id to it.name }
        val players = (listOf(userId to friends.name(userId)) + others).toMap()
        val segments = segments(town.id)
        for (player in players.keys) look(player, town.id, segments)
        return TownPlayDto(town.name, shares, if (shares) lists(userId, segments, players) else emptyList(), treasure(userId, town.id, monday, hidden, players))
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
            select a.id, a.start_at, c.up_to from activity a left join town_checked c on c.activity_id = a.id
            where a.user_id = :u and a.sport = 'RUNNING' and a.source <> 'MANUAL' and a.deleted_at is null and a.start_lat is not null and coalesce(a.avg_speed_mps, 0) <= :fastest
            and a.start_at >= :from and (c.up_to is null or c.up_to < :n)
            """,
        ).param("u", userId).param("fastest", PointRun.FASTEST_MPS).param("from", (now() - LOOKS_BACK).toOffsetDateTime()).param("n", newest)
            .query { rs, _ -> Triple(rs.uuid("id"), rs.instant("start_at"), rs.getObject("up_to") as Long?) }.list()
        for ((id, start, upTo) in runs) {
            val track = track(id)
            if (track != null) {
                for (s in segments) if (s.n > (upTo ?: 0)) {
                    val seconds = Stretch(decodePolyline(s.line), s.meters.toDouble()).best(track) ?: continue
                    jdbc.sql("insert into segment_try (segment_id, activity_id, user_id, seconds) values (:s, :a, :u, :t) on conflict do nothing")
                        .param("s", s.id).param("a", id).param("u", userId).param("t", seconds.roundToInt()).update()
                }
                if (upTo == null) find(userId, id, start, city, track)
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

    /** This week's spot, on a street with a name not far from the middle of town. The first who asks hides it. */
    private fun hidden(town: StreetsService.Town, monday: LocalDate): Hidden {
        fun read() = jdbc.sql("select lat, lng, seed from treasure where city_id = :c and monday = :m").param("c", town.id).param("m", monday.toJavaLocalDate())
            .query { rs, _ -> Hidden(rs.getDouble("lat"), rs.getDouble("lng"), rs.getLong("seed")) }.optional().orElse(null)
        read()?.let { return it }
        val named = town.map.all.filter { town.streets[town.map.street(it)].name != null }.ifEmpty { town.map.all.toList() }
        val central = town.map.around(town.lat, town.lng, HIDES_WITHIN_M)
        val piece = named.filter { it in central }.ifEmpty { named }.let { it[SECRET.nextInt(it.size)] }
        val (lat, lng) = town.map.lines { it == piece }.first().let { it[it.size / 2] }
        jdbc.sql("insert into treasure (city_id, monday, lat, lng, seed) values (:c, :m, :lat, :lng, :s) on conflict do nothing")
            .param("c", town.id).param("m", monday.toJavaLocalDate()).param("lat", lat).param("lng", lng).param("s", SECRET.nextLong()).update()
        return read()!!
    }

    private fun find(userId: UUID, activity: UUID, start: Instant, city: String, track: Track) {
        val monday = monday(start)
        val spot = jdbc.sql("select lat, lng from treasure where city_id = :c and monday = :m").param("c", city).param("m", monday.toJavaLocalDate())
            .query { rs, _ -> rs.getDouble("lat") to rs.getDouble("lng") }.optional().orElse(null) ?: return
        val at = (0 until track.size - 1).firstNotNullOfOrNull { i -> track.near(i, spot).takeIf { it.first <= TreasureDto.NEAR_M }?.let { track.secondsAt(i, it.second) } } ?: return
        jdbc.sql(
            """
            insert into treasure_find (city_id, monday, user_id, activity_id, at) values (:c, :m, :u, :a, :at)
            on conflict (city_id, monday, user_id) do update set activity_id = excluded.activity_id, at = excluded.at where excluded.at < treasure_find.at
            """,
        ).param("c", city).param("m", monday.toJavaLocalDate()).param("u", userId).param("a", activity).param("at", (start + at.seconds).toOffsetDateTime()).update()
    }

    private fun treasure(userId: UUID, city: String, monday: LocalDate, spot: Hidden, players: Map<UUID, String>): TreasureDto {
        val finds = jdbc.sql("select monday, user_id from treasure_find where city_id = :c and user_id in (:players) order by at, user_id").param("c", city).param("players", players.keys)
            .query { rs, _ -> rs.getDate("monday").toLocalDate().toKotlinLocalDate() to rs.uuid("user_id") }.list().groupBy({ it.first }, { it.second })
        val now = finds[monday].orEmpty()
        val found = userId in now
        val day = monday.daysUntil(now().toLocalDateTime(TimeZone.UTC).date).coerceIn(CIRCLES.indices)
        val radius = CIRCLES[day]
        // Somewhere else around the spot each day, or two days' circles would give it away.
        val random = Random(spot.seed + day)
        val way = random.nextDouble(2 * PI)
        val off = if (found) 0.0 else random.nextDouble(0.2, 0.9) * radius / PER_DEGREE
        return TreasureDto(
            spot.lat + off * cos(way), spot.lng + off * sin(way) / cos(spot.lat * PI / 180), if (found) TreasureDto.NEAR_M.toInt() else radius,
            monday.plus(DatePeriod(days = 7)).atStartOfDayIn(TimeZone.UTC), found, now.map(players::getValue), first = now.firstOrNull() == userId,
            trophies = finds.values.count { it.first() == userId },
        )
    }

    /** The same week for the whole town. */
    private fun monday(at: Instant): LocalDate = Challenges.monday(at.toLocalDateTime(TimeZone.UTC).date)

    private fun now() = clock.instant().toKotlinInstant()
    private fun notFound(what: String) = ApiException(HttpStatus.NOT_FOUND, ErrorCodes.NOT_FOUND, "$what not found")
    private fun refuse(why: String) = ApiException(HttpStatus.UNPROCESSABLE_CONTENT, ErrorCodes.INVALID_STATE, why)

    private companion object {
        val SECRET = SecureRandom()
        val LOOKS_BACK = 90.days

        /** Segments of one runner in a town, and those shown. */
        const val EACH = 5
        const val SHOWN = 30
        const val AROUND_M = 15_000.0
        const val HIDES_WITHIN_M = 2_500.0

        /** The circle's radius from Monday to Sunday, in metres. */
        val CIRCLES = listOf(1_200, 1_000, 800, 600, 400, 250, 150)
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
