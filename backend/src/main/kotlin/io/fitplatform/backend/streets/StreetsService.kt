package io.fitplatform.backend.streets

import io.fitplatform.backend.activity.ActivityMetrics
import io.fitplatform.backend.activity.ActivityRepository
import io.fitplatform.backend.common.instant
import io.fitplatform.backend.common.toOffsetDateTime
import io.fitplatform.backend.common.userId
import io.fitplatform.backend.common.uuid
import io.fitplatform.backend.journey.Cities
import io.fitplatform.backend.journey.City
import io.fitplatform.backend.journey.decodePolyline
import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.ContractsJson
import io.fitplatform.contracts.api.activity.StreamMetric
import io.fitplatform.contracts.api.streets.StreetRunDto
import io.fitplatform.contracts.api.streets.StreetsStatus
import io.fitplatform.contracts.api.streets.TownStreetsDto
import java.time.Clock
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlin.time.toKotlinInstant
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import org.slf4j.LoggerFactory
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.stereotype.Component
import org.springframework.stereotype.Repository
import org.springframework.stereotype.Service
import org.springframework.web.bind.annotation.GetMapping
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
    private val clock: Clock,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    private class Answer(val runs: List<Pair<UUID, Long>>, val dto: TownStreetsDto)

    /** Worked out again only after a run came, changed or went. */
    private val answers = ConcurrentHashMap<UUID, Answer>()

    fun of(userId: UUID): TownStreetsDto {
        val runs = repo.runs(userId)
        if (runs.isEmpty()) return TownStreetsDto(StreetsStatus.NO_RUNS)
        val state = runs.map { it.id to it.change }
        answers[userId]?.takeIf { it.runs == state }?.let { return it.dto }
        val town = town(runs)
        val streets = repo.streets(town.id)
        if (streets == null) {
            repo.want(town.id, now())
            return TownStreetsDto(StreetsStatus.LOOKING, town.name)
        }
        return work(town, streets, runs).also { answers[userId] = Answer(state, it) }
    }

    /** The town nearest to where most runs start. */
    private fun town(runs: List<StreetRun>): City {
        val most = runs.groupBy { (it.lat * 10).roundToInt() to (it.lng * 10).roundToInt() }.values.maxBy { it.size }
        return cities.nearest(most.map { it.lat }.average(), most.map { it.lng }.average())
    }

    private fun work(town: City, streets: List<Street>, runs: List<StreetRun>): TownStreetsDto {
        val map = StreetMap(streets.map { it.points })
        val whole = HashMap<String, Double>()
        map.metersByStreet().forEachIndexed { i, m -> streets[i].name?.let { whole.merge(it, m, Double::plus) } }
        val done = HashMap<String, Double>()
        fun finished() = whole.count { (name, m) -> (done[name] ?: 0.0) >= m * MOST }
        val ran = HashSet<Int>()
        val firsts = mutableListOf<StreetRunDto>()
        for (run in runs) {
            val gps = activities.streams(run.id, setOf(StreamMetric.LAT, StreamMetric.LNG)).associateBy { it.metric }
            val lat = gps[StreamMetric.LAT]?.values ?: continue
            val lng = gps[StreamMetric.LNG]?.values ?: continue
            val new = map.along(lat, lng) - ran
            ran += new
            val before = finished()
            for (piece in new) streets[map.street(piece)].name?.let { done.merge(it, map.length(piece), Double::plus) }
            val meters = map.meters { it in new }
            if (meters >= WORTH_SAYING_M) firsts += StreetRunDto(run.id.toString(), run.startAt, meters, finished() - before)
        }
        return TownStreetsDto(
            StreetsStatus.READY, town.name, totalM = map.meters(), ranM = map.meters { it in ran }, streets = whole.size, streetsRan = finished(),
            ran = map.lines { it in ran }.map(ActivityMetrics::encodePolyline), left = map.lines { it !in ran }.map(ActivityMetrics::encodePolyline),
            runs = firsts.asReversed(),
        )
    }

    /** Looks up the towns someone is waiting for; a busy service is asked again later and later, a day apart at most. */
    fun lookUp(now: Instant = now()) {
        for ((id, attempts) in repo.due(now)) {
            val city = cities.find(id) ?: continue
            try {
                val streets = source.around(city)
                repo.save(id, streets, now)
                log.info("Streets of a town are here: {}", streets.size)
            } catch (e: StreetsUnavailable) {
                repo.failed(id, now + (1 shl attempts.coerceAtMost(10)).minutes.coerceAtMost(MAX_WAIT))
                log.warn("No streets could be looked up: {} ({})", e.message, generateSequence(e.cause) { it.cause }.lastOrNull()?.toString()?.take(200))
            }
        }
    }

    private fun now() = clock.instant().toKotlinInstant()

    private companion object {
        /** Less is a corner, not a new street. */
        const val WORTH_SAYING_M = 50

        /** How much of a street makes it run: its ends are often cut short. */
        const val MOST = 0.75
        val MAX_WAIT = (24 * 60).minutes
    }
}

@Component
@ConditionalOnBooleanProperty(name = ["fitplatform.streets.schedule"], matchIfMissing = true)
class StreetsSchedule(private val streets: StreetsService) {
    @Scheduled(initialDelay = 20, fixedDelay = 30, timeUnit = TimeUnit.SECONDS)
    fun run() = streets.lookUp()
}

@RestController
class StreetsController(private val streets: StreetsService) {
    @GetMapping(ApiPaths.STREETS)
    fun all(@AuthenticationPrincipal jwt: Jwt): TownStreetsDto = streets.of(jwt.userId())
}
