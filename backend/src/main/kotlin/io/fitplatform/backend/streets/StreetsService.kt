package io.fitplatform.backend.streets

import io.fitplatform.backend.activity.ActivityMetrics
import io.fitplatform.backend.activity.ActivityRepository
import io.fitplatform.backend.common.ApiException
import io.fitplatform.backend.common.instant
import io.fitplatform.backend.common.toOffsetDateTime
import io.fitplatform.backend.common.userId
import io.fitplatform.backend.common.uuid
import io.fitplatform.backend.journey.Cities
import io.fitplatform.backend.journey.City
import io.fitplatform.backend.journey.decodePolyline
import io.fitplatform.backend.profile.ProfileRepository
import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.ContractsJson
import io.fitplatform.contracts.api.activity.StreamMetric
import io.fitplatform.contracts.api.error.ErrorCodes
import io.fitplatform.contracts.api.streets.FadingStreetDto
import io.fitplatform.contracts.api.streets.StreetRouteDto
import io.fitplatform.contracts.api.streets.StreetRoutesDto
import io.fitplatform.contracts.api.streets.StreetRunDto
import io.fitplatform.contracts.api.streets.StreetsStatus
import io.fitplatform.contracts.api.streets.TerritoryDto
import io.fitplatform.contracts.api.streets.TownStreetsDto
import java.time.Clock
import java.time.DateTimeException
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlin.time.toJavaInstant
import kotlin.time.toKotlinInstant
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import org.slf4j.LoggerFactory
import org.springframework.http.HttpStatus
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.stereotype.Repository
import org.springframework.stereotype.Service
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

class StreetRun(val id: UUID, val startAt: Instant, val lat: Double, val lng: Double, val change: Long)

@Serializable
private class SavedStreet(val name: String? = null, val line: String)

@Repository
class StreetsRepository(private val jdbc: JdbcClient) {
    private val list = ListSerializer(SavedStreet.serializer())

    /** Every run outside, oldest first. */
    fun runs(userId: UUID): List<StreetRun> = jdbc.sql(
        """
        select id, start_at, start_lat, start_lng, change_seq from activity
        where user_id = :u and sport = 'RUNNING' and deleted_at is null and start_lat is not null and start_lng is not null
        order by start_at, id
        """,
    ).param("u", userId).query { rs, _ -> StreetRun(rs.uuid("id"), rs.instant("start_at"), rs.getDouble("start_lat"), rs.getDouble("start_lng"), rs.getLong("change_seq")) }.list()

    /** The town's streets, or null while they aren't here. */
    fun streets(cityId: String): List<Street>? =
        jdbc.sql("select streets from town_streets where city_id = :c and streets is not null").param("c", cityId)
            .query(String::class.java).optional().orElse(null)?.let { json -> ContractsJson.decodeFromString(list, json).map { Street(it.name, decodePolyline(it.line)) } }

    fun want(cityId: String, now: Instant) {
        jdbc.sql("insert into town_streets (city_id, next_try) values (:c, :now) on conflict do nothing").param("c", cityId).param("now", now.toOffsetDateTime()).update()
    }

    /** Towns to look up now, with how often it was tried. */
    fun due(now: Instant): List<Pair<String, Int>> =
        jdbc.sql("select city_id, attempts from town_streets where streets is null and next_try <= :now order by next_try limit 3").param("now", now.toOffsetDateTime())
            .query { rs, _ -> rs.getString("city_id") to rs.getInt("attempts") }.list()

    fun save(cityId: String, streets: List<Street>, now: Instant) {
        jdbc.sql("update town_streets set streets = cast(:s as jsonb), fetched_at = :now where city_id = :c")
            .param("s", ContractsJson.encodeToString(list, streets.map { SavedStreet(it.name, ActivityMetrics.encodePolyline(it.points)) })).param("now", now.toOffsetDateTime()).param("c", cityId).update()
    }

    fun failed(cityId: String, next: Instant) {
        jdbc.sql("update town_streets set attempts = attempts + 1, next_try = :next where city_id = :c").param("next", next.toOffsetDateTime()).param("c", cityId).update()
    }
}

/** Your town, street by street. */
@Service
class StreetsService(
    private val repo: StreetsRepository,
    private val activities: ActivityRepository,
    private val cities: Cities,
    private val source: StreetSource,
    private val props: StreetsProperties,
    private val clock: Clock,
    private val profiles: ProfileRepository,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    private class Answer(val runs: List<Pair<UUID, Long>>, val today: LocalDate, val dto: TownStreetsDto, val finder: RouteFinder, val start: Pair<Double, Double>)

    private val looking = AtomicBoolean()

    /** Worked out again after a run came, changed or went, and each day. */
    private val answers = ConcurrentHashMap<UUID, Answer>()

    fun of(userId: UUID): TownStreetsDto {
        val runs = repo.runs(userId)
        if (runs.isEmpty()) return TownStreetsDto(StreetsStatus.NO_RUNS)
        val state = runs.map { it.id to it.change }
        val zone = zone(userId)
        val today = LocalDate.ofInstant(clock.instant(), zone)
        answers[userId]?.takeIf { it.runs == state && it.today == today }?.let { return it.dto }
        val town = town(runs)
        val streets = repo.streets(town.id)
        if (streets == null) {
            repo.want(town.id, now())
            if (props.whenOpened && looking.compareAndSet(false, true)) {
                Thread.ofVirtual().start { try { lookUp() } finally { looking.set(false) } }
            }
            return TownStreetsDto(StreetsStatus.LOOKING, town.name)
        }
        val (dto, ran, map) = work(town, streets, runs, zone, today)
        val finder = RouteFinder(streets) { street, meters -> map.pieceAt(street, meters)?.let { it !in ran } ?: false }
        answers[userId] = Answer(state, today, dto, finder, usualStart(mostlyAt(runs)))
        return dto
    }

    /** Loops of about [meters] from where they usually start, along streets not run yet. */
    fun routes(userId: UUID, meters: Int): StreetRoutesDto {
        if (meters !in StreetRoutesDto.MIN_METERS..StreetRoutesDto.MAX_METERS) {
            throw ApiException(HttpStatus.BAD_REQUEST, ErrorCodes.VALIDATION_FAILED, "A route is ${StreetRoutesDto.MIN_METERS} to ${StreetRoutesDto.MAX_METERS} metres long")
        }
        if (of(userId).status != StreetsStatus.READY) return StreetRoutesDto()
        val a = answers[userId] ?: return StreetRoutesDto()
        return StreetRoutesDto(a.finder.loops(a.start, meters.toDouble()).map { StreetRouteDto(it.meters.roundToInt(), it.newMeters.roundToInt(), ActivityMetrics.encodePolyline(it.points)) })
    }

    private fun zone(userId: UUID): ZoneId = try {
        profiles.find(userId)?.timezone?.let(ZoneId::of)
    } catch (_: DateTimeException) {
        null
    } ?: ZoneOffset.UTC

    /** The middle of where the latest runs started. */
    private fun usualStart(runs: List<StreetRun>): Pair<Double, Double> =
        runs.takeLast(LATEST).let { r -> r.map { it.lat }.sorted()[r.size / 2] to r.map { it.lng }.sorted()[r.size / 2] }

    private fun mostlyAt(runs: List<StreetRun>): List<StreetRun> = runs.groupBy { (it.lat * 10).roundToInt() to (it.lng * 10).roundToInt() }.values.maxBy { it.size }

    /** The town nearest to where most runs start. */
    private fun town(runs: List<StreetRun>): City {
        val most = mostlyAt(runs)
        return cities.nearest(most.map { it.lat }.average(), most.map { it.lng }.average())
    }

    private fun work(town: City, streets: List<Street>, runs: List<StreetRun>, zone: ZoneId, today: LocalDate): Triple<TownStreetsDto, Set<Int>, StreetMap> {
        val map = StreetMap(streets.map { it.points })
        val whole = HashMap<String, Double>()
        map.metersByStreet().forEachIndexed { i, m -> streets[i].name?.let { whole.merge(it, m, Double::plus) } }
        val done = HashMap<String, Double>()
        fun finished() = whole.count { (name, m) -> (done[name] ?: 0.0) >= m * MOST }
        val ran = HashSet<Int>()
        val firsts = mutableListOf<StreetRunDto>()
        // How long ago each piece was run, in days, for those that count.
        val ago = HashMap<Int, MutableSet<Int>>()
        for (run in runs) {
            val gps = activities.streams(run.id, setOf(StreamMetric.LAT, StreamMetric.LNG)).associateBy { it.metric }
            val lat = gps[StreamMetric.LAT]?.values ?: continue
            val lng = gps[StreamMetric.LNG]?.values ?: continue
            val along = map.along(lat, lng)
            val days = ChronoUnit.DAYS.between(LocalDate.ofInstant(run.startAt.toJavaInstant(), zone), today).toInt().coerceAtLeast(0)
            if (days < TerritoryDto.DAYS) along.forEach { ago.getOrPut(it) { HashSet() } += days }
            val new = along - ran
            ran += new
            val before = finished()
            for (piece in new) streets[map.street(piece)].name?.let { done.merge(it, map.length(piece), Double::plus) }
            val meters = map.meters { it in new }
            if (meters >= WORTH_SAYING_M) firsts += StreetRunDto(run.id.toString(), run.startAt, meters, finished() - before)
        }
        val dto = TownStreetsDto(
            StreetsStatus.READY, town.name, totalM = map.meters(), ranM = map.meters { it in ran }, streets = whole.size, streetsRan = finished(),
            ran = map.lines { it in ran }.map(ActivityMetrics::encodePolyline), left = map.lines { it !in ran }.map(ActivityMetrics::encodePolyline),
            runs = firsts.asReversed(), territory = territory(streets, map, whole, ago),
        )
        return Triple(dto, ran, map)
    }

    private fun territory(streets: List<Street>, map: StreetMap, whole: Map<String, Double>, ago: Map<Int, Set<Int>>): TerritoryDto {
        val byName = ago.keys.filter { streets[map.street(it)].name != null }.groupBy { streets[map.street(it)].name!! }
        // A street goes when too little of it is left: with the piece that takes it below [MOST], oldest first.
        val left = byName.mapNotNull { (name, pieces) ->
            var kept = 0.0
            pieces.map { ago.getValue(it).min() to map.length(it) }.sortedBy { it.first }
                .firstOrNull { (_, m) -> kept += m; kept >= whole.getValue(name) * MOST }
                ?.let { (days, _) -> FadingStreetDto(name, TerritoryDto.DAYS - 1 - days) }
        }
        return TerritoryDto(
            heldM = map.meters { it in ago }, streets = left.size,
            held = map.lines { it in ago }.map(ActivityMetrics::encodePolyline),
            often = map.lines { (ago[it]?.size ?: 0) >= TerritoryDto.OFTEN }.map(ActivityMetrics::encodePolyline),
            fading = left.filter { it.daysLeft < TerritoryDto.SOON }.sortedWith(compareBy({ it.daysLeft }, { it.name })),
        )
    }

    /** Looks up the towns someone is waiting for; after a failure, opening the page asks again only once a
     * while has passed: two minutes at first, then longer and longer. */
    fun lookUp(now: Instant = now()) {
        for ((id, attempts) in repo.due(now)) {
            val city = cities.find(id) ?: continue
            try {
                val streets = source.around(city)
                repo.save(id, streets, now)
                log.info("Streets of a town are here: {}", streets.size)
            } catch (e: StreetsUnavailable) {
                repo.failed(id, now + (2 shl attempts.coerceAtMost(10)).minutes.coerceAtMost(MAX_WAIT))
                log.warn("No streets could be looked up: {} ({})", e.message, generateSequence(e.cause) { it.cause }.lastOrNull()?.toString()?.take(200))
            }
        }
    }

    private fun now() = clock.instant().toKotlinInstant()

    private companion object {
        /** Less is a corner, not a new street. */
        const val WORTH_SAYING_M = 50
        const val LATEST = 20

        /** How much of a street makes it run: its ends are often cut short. */
        const val MOST = 0.75
        val MAX_WAIT = (24 * 60).minutes
    }
}

@RestController
class StreetsController(private val streets: StreetsService) {
    @GetMapping(ApiPaths.STREETS)
    fun all(@AuthenticationPrincipal jwt: Jwt): TownStreetsDto = streets.of(jwt.userId())

    @GetMapping(ApiPaths.STREET_ROUTES)
    fun routes(@AuthenticationPrincipal jwt: Jwt, @RequestParam meters: Int): StreetRoutesDto = streets.routes(jwt.userId(), meters)
}
