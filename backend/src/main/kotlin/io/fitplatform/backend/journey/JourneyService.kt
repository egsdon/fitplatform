package io.fitplatform.backend.journey

import io.fitplatform.backend.activity.ActivityMetrics
import io.fitplatform.backend.common.ApiException
import io.fitplatform.backend.common.Uuid7
import io.fitplatform.backend.common.instant
import io.fitplatform.backend.common.toOffsetDateTime
import io.fitplatform.backend.common.userId
import io.fitplatform.backend.common.uuid
import io.fitplatform.backend.training.TrainingSupport
import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.ContractsJson
import io.fitplatform.contracts.api.error.ErrorCodes
import io.fitplatform.contracts.api.error.FieldError
import io.fitplatform.contracts.api.journey.CitiesDto
import io.fitplatform.contracts.api.journey.JourneyDto
import io.fitplatform.contracts.api.journey.JourneyStopDto
import io.fitplatform.contracts.api.journey.JourneysDto
import io.fitplatform.contracts.api.journey.NewJourneyRequest
import java.util.UUID
import kotlin.time.Instant
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.builtins.ListSerializer
import org.slf4j.LoggerFactory
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.stereotype.Repository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

@Repository
class JourneyRepository(private val jdbc: JdbcClient) {
    fun all(userId: UUID): List<JourneyDto> = jdbc.sql("select * from journey where user_id = :u order by created_at desc, id desc")
        .param("u", userId)
        .query { rs, _ ->
            JourneyDto(
                rs.uuid("id").toString(), rs.getString("from_name"), rs.getString("to_name"), rs.instant("starts_at"), rs.getInt("distance_m"),
                rs.getString("route"), ContractsJson.decodeFromString(STOPS, rs.getString("stops")),
            )
        }.list()

    /** Saves [j], in place of the one that was still under way, if any. */
    @Transactional
    fun insert(userId: UUID, j: JourneyDto, to: City, replaces: String?, now: Instant) {
        replaces?.let { delete(userId, UUID.fromString(it)) }
        jdbc.sql(
            """
            insert into journey (id, user_id, from_name, to_name, to_lat, to_lng, starts_at, distance_m, route, stops, created_at)
            values (:id, :u, :from, :to, :lat, :lng, :starts, :m, :route, cast(:stops as jsonb), :now)
            """.trimIndent(),
        ).param("id", UUID.fromString(j.id)).param("u", userId).param("from", j.from).param("to", j.to).param("lat", to.lat).param("lng", to.lng)
            .param("starts", j.startsAt.toOffsetDateTime()).param("m", j.meters).param("route", j.route)
            .param("stops", ContractsJson.encodeToString(STOPS, j.stops)).param("now", now.toOffsetDateTime()).update()
    }

    fun delete(userId: UUID, id: UUID): Boolean =
        jdbc.sql("delete from journey where user_id = :u and id = :id").param("u", userId).param("id", id).update() > 0

    /** Metres run since [from]. */
    fun run(userId: UUID, from: Instant): Double =
        jdbc.sql("select coalesce(sum(distance_m), 0) from activity where user_id = :u and sport = 'RUNNING' and deleted_at is null and start_at >= :from")
            .param("u", userId).param("from", from.toOffsetDateTime()).query(Double::class.java).single()

    /** Where the latest run outside started. */
    fun lastStart(userId: UUID): Pair<Double, Double>? =
        jdbc.sql(
            """
            select start_lat, start_lng from activity
            where user_id = :u and sport = 'RUNNING' and deleted_at is null and start_lat is not null and start_lng is not null
            order by start_at desc limit 1
            """.trimIndent(),
        ).param("u", userId).query { rs, _ -> rs.getDouble("start_lat") to rs.getDouble("start_lng") }.optional().orElse(null)

    private companion object {
        val STOPS = ListSerializer(JourneyStopDto.serializer())
    }
}

/** Running to a real city, on a real road: where it goes and which towns it passes. */
@Service
class JourneyService(
    private val repo: JourneyRepository,
    private val cities: Cities,
    private val roads: Roads,
    private val support: TrainingSupport,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    fun all(userId: UUID) = JourneysDto(repo.all(userId))

    /** Cities whose name starts with [query]; without one, the capitals nearest to where you run. */
    fun cities(userId: UUID, query: String?): CitiesDto {
        val found = if (!query.isNullOrBlank()) cities.named(query.take(60), SHOWN)
        else repo.lastStart(userId)?.let { (lat, lng) -> cities.capitals(lat, lng, NOT_HERE_M, SUGGESTED) }.orEmpty()
        return CitiesDto(found.map(City::toDto))
    }

    /** From where the last journey arrived, or else from the town nearest to your latest run outside. */
    fun start(userId: UUID, req: NewJourneyRequest): JourneyDto {
        val to = cities.find(req.cityId) ?: throw ApiException.validation(listOf(FieldError("cityId", "UNKNOWN", "Pick a city from the list.")))
        val last = repo.all(userId).firstOrNull()
        val arrived = last != null && repo.run(userId, last.startsAt) >= last.meters
        val from = if (last != null && arrived) last.stops.last().let { cities.nearest(it.lat, it.lng) }
        else repo.lastStart(userId)?.let { (lat, lng) -> cities.nearest(lat, lng) }
            ?: throw ApiException(HttpStatus.CONFLICT, ErrorCodes.INVALID_STATE, "Run outside once first: the road starts where you run.")
        if (from.id == to.id) throw ApiException(HttpStatus.CONFLICT, ErrorCodes.INVALID_STATE, "You are there already. Pick somewhere further.")
        val road = try {
            roads.between(from, to)
        } catch (e: RoadsUnavailable) {
            log.warn("No road could be looked up: {} ({})", e.message, generateSequence(e.cause) { it.cause }.lastOrNull()?.toString())
            throw ApiException(HttpStatus.SERVICE_UNAVAILABLE, ErrorCodes.ROADS_UNAVAILABLE, "The road couldn't be looked up. Try again in a minute.")
        } ?: throw ApiException(HttpStatus.CONFLICT, ErrorCodes.INVALID_STATE, "No road goes there. Pick another city.")
        val time = support.userTime(userId)
        val journey = JourneyDto(
            Uuid7.next().toString(), from.name, to.name,
            // The first one counts today's run; one after an arrival only what comes next.
            startsAt = if (arrived) time.now else time.now.toLocalDateTime(time.zone).date.atStartOfDayIn(time.zone),
            meters = road.meters,
            route = checkNotNull(ActivityMetrics.simplifiedPolyline(road.points.map { it.first }.toDoubleArray(), road.points.map { it.second }.toDoubleArray(), 400)),
            stops = Stops.along(road, to, cities),
        )
        repo.insert(userId, journey, to, replaces = last?.id.takeIf { !arrived }, time.now)
        return journey
    }

    fun delete(userId: UUID, id: UUID) {
        if (!repo.delete(userId, id)) throw ApiException(HttpStatus.NOT_FOUND, ErrorCodes.NOT_FOUND, "Journey not found")
    }

    private companion object {
        const val SHOWN = 12
        const val SUGGESTED = 8
        const val NOT_HERE_M = 25_000.0
    }
}

@RestController
class JourneyController(private val journeys: JourneyService) {
    @GetMapping(ApiPaths.JOURNEYS)
    fun all(@AuthenticationPrincipal jwt: Jwt): JourneysDto = journeys.all(jwt.userId())

    @GetMapping(ApiPaths.CITIES)
    fun cities(@AuthenticationPrincipal jwt: Jwt, @RequestParam(required = false) q: String?): CitiesDto = journeys.cities(jwt.userId(), q)

    @PostMapping(ApiPaths.JOURNEYS)
    @ResponseStatus(HttpStatus.CREATED)
    fun start(@AuthenticationPrincipal jwt: Jwt, @RequestBody req: NewJourneyRequest): JourneyDto = journeys.start(jwt.userId(), req)

    @DeleteMapping(ApiPaths.JOURNEY)
    fun delete(@AuthenticationPrincipal jwt: Jwt, @PathVariable id: UUID): ResponseEntity<Void> {
        journeys.delete(jwt.userId(), id)
        return ResponseEntity.noContent().build()
    }
}
