package io.fitplatform.backend.health

import io.fitplatform.backend.activity.ActivityImported
import io.fitplatform.backend.activity.ActivityImportService
import io.fitplatform.backend.activity.ActivityRepository
import io.fitplatform.backend.activity.NewActivity
import io.fitplatform.backend.activity.fit.ParsedActivity
import io.fitplatform.backend.activity.fit.ParsedDevice
import io.fitplatform.backend.activity.fit.Samples
import io.fitplatform.backend.common.ApiException
import io.fitplatform.backend.common.Uuid7
import io.fitplatform.backend.common.toOffsetDateTime
import io.fitplatform.backend.integration.garmin.GarminHealthDay
import io.fitplatform.backend.integration.garmin.GarminHealthRepository
import io.fitplatform.backend.integration.garmin.GarminWeight
import io.fitplatform.backend.profile.ProfileRepository
import io.fitplatform.backend.common.userId
import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.activity.ActivitySource
import io.fitplatform.contracts.api.activity.ActivityChangeRequest
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.error.FieldError
import io.fitplatform.contracts.api.health.HealthActivityDto
import io.fitplatform.contracts.api.health.HealthDayDto
import io.fitplatform.contracts.api.health.HealthRequest
import io.fitplatform.contracts.api.health.HealthResultDto
import io.fitplatform.contracts.rank.PointRun
import java.sql.ResultSet
import java.sql.Types
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.UUID
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlin.time.toKotlinInstant
import kotlinx.datetime.toJavaLocalDate
import kotlinx.datetime.toKotlinLocalDate
import org.springframework.context.ApplicationEventPublisher
import org.springframework.http.HttpStatus
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.stereotype.Repository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

@Repository
class PhoneHealthRepository(private val jdbc: JdbcClient) {
    fun save(userId: UUID, d: HealthDayDto, now: Instant) {
        jdbc.sql(
            """
            insert into phone_health_day (user_id, day, sleep_seconds, deep_seconds, light_seconds, rem_seconds, awake_seconds, hrv, resting_hr, steps, weight_kg, updated_at)
            values (:u, :day, :sleep, :deep, :light, :rem, :awake, :hrv, :resting, :steps, :weight, :now)
            on conflict (user_id, day) do update set sleep_seconds = excluded.sleep_seconds, deep_seconds = excluded.deep_seconds, light_seconds = excluded.light_seconds,
                rem_seconds = excluded.rem_seconds, awake_seconds = excluded.awake_seconds, hrv = excluded.hrv, resting_hr = excluded.resting_hr,
                steps = excluded.steps, weight_kg = excluded.weight_kg, updated_at = excluded.updated_at
            """,
        ).param("u", userId).param("day", d.day.toJavaLocalDate())
            .param("sleep", d.sleepSeconds, Types.INTEGER).param("deep", d.deepSeconds, Types.INTEGER).param("light", d.lightSeconds, Types.INTEGER)
            .param("rem", d.remSeconds, Types.INTEGER).param("awake", d.awakeSeconds, Types.INTEGER).param("hrv", d.hrv, Types.INTEGER)
            .param("resting", d.restingHr, Types.INTEGER).param("steps", d.steps, Types.INTEGER).param("weight", d.weightKg, Types.NUMERIC)
            .param("now", now.toOffsetDateTime()).update()
    }

    fun days(userId: UUID, from: LocalDate, to: LocalDate): List<HealthDayDto> =
        jdbc.sql("select * from phone_health_day where user_id = :u and day between :from and :to order by day")
            .param("u", userId).param("from", from).param("to", to).query { rs, _ ->
                HealthDayDto(
                    rs.getObject("day", LocalDate::class.java).toKotlinLocalDate(), rs.int("sleep_seconds"), rs.int("deep_seconds"), rs.int("light_seconds"), rs.int("rem_seconds"),
                    rs.int("awake_seconds"), rs.int("hrv"), rs.int("resting_hr"), rs.int("steps"), rs.getBigDecimal("weight_kg")?.toDouble(),
                )
            }.list()

    fun newestWeight(userId: UUID): GarminWeight? =
        jdbc.sql("select day, weight_kg from phone_health_day where user_id = :u and weight_kg is not null order by day desc limit 1")
            .param("u", userId).query { rs, _ -> GarminWeight(rs.getObject(1, LocalDate::class.java), rs.getBigDecimal(2).toDouble()) }.optional().orElse(null)

    fun forget(userId: UUID) {
        jdbc.sql("delete from phone_health_day where user_id = :u").param("u", userId).update()
    }

    private fun ResultSet.int(column: String): Int? = getInt(column).takeUnless { wasNull() }
}

/** The health days shown to someone: Garmin's, or where it has none at all those of their phone. Never mixed: each measures in its own way. */
@Service
class HealthDays(private val garmin: GarminHealthRepository, private val phone: PhoneHealthRepository) {
    fun days(userId: UUID, from: LocalDate, to: LocalDate): List<GarminHealthDay> = garmin.days(userId, from, to).ifEmpty {
        phone.days(userId, from, to).map {
            GarminHealthDay(
                it.day.toJavaLocalDate(), sleepSeconds = it.sleepSeconds, deepSeconds = it.deepSeconds, lightSeconds = it.lightSeconds, remSeconds = it.remSeconds,
                awakeSeconds = it.awakeSeconds, hrvNight = it.hrv, restingHr = it.restingHr, steps = it.steps, weightKg = it.weightKg,
            )
        }
    }

    fun newestWeight(userId: UUID): GarminWeight? = garmin.newestWeight(userId) ?: phone.newestWeight(userId)
}

/** Takes in what the phone's health app has, for who switched that on. */
@Service
class PhoneHealthService(
    private val repo: PhoneHealthRepository,
    private val activities: ActivityRepository,
    private val profiles: ProfileRepository,
    private val events: ApplicationEventPublisher,
    private val clock: Clock,
) {
    @Transactional
    fun take(userId: UUID, req: HealthRequest): HealthResultDto {
        if (req.days.size > HealthRequest.MOST_DAYS) throw ApiException.validation(listOf(FieldError("days", "TOO_MANY", "At most ${HealthRequest.MOST_DAYS} days at once.")))
        if (req.activities.size > HealthRequest.MOST_ACTIVITIES) throw ApiException.validation(listOf(FieldError("activities", "TOO_MANY", "At most ${HealthRequest.MOST_ACTIVITIES} activities at once.")))
        val now = clock.instant().toKotlinInstant()
        // A number no body has is left out, and the rest of the day kept.
        req.days.forEach { repo.save(userId, it.sane(), now) }
        val zone = profiles.find(userId)?.timezone?.let { runCatching { ZoneId.of(it) }.getOrNull() } ?: ZoneOffset.UTC
        return HealthResultDto(req.activities.count { add(userId, it, zone, now) })
    }

    fun forget(userId: UUID) = repo.forget(userId)

    /** False when it is here already, was deleted here, or can't be. */
    private fun add(userId: UUID, a: HealthActivityDto, zone: ZoneId, now: Instant): Boolean {
        val meters = a.distanceM?.takeIf { it > 0 }
        val speed = meters?.div(a.durationS.coerceAtLeast(1))
        if (a.id.isBlank() || a.id.length > MOST_ID || a.durationS !in LEAST_S..MOST_S || a.startAt > now + 5.minutes || a.startAt < now - LOOK_BACK) return false
        if (a.sport == Sport.RUNNING && (speed == null || speed > PointRun.FASTEST_MPS) || (speed ?: 0.0) > MOST_MPS) return false
        if (activities.knowsExternal(userId, ActivitySource.HEALTH, a.id)) return false
        val seconds = a.durationS.toDouble()
        // Whatever else was there knows more of it.
        if (activities.findOverlapping(userId, a.sport, a.startAt, seconds).isNotEmpty()) return false
        val id = Uuid7.next()
        activities.insert(
            NewActivity(
                id = id, userId = userId, source = ActivitySource.HEALTH, fitFileKey = null, fitSha256 = null, originalFileName = null,
                parsed = ParsedActivity(
                    sport = a.sport, subSport = null, fitSport = null, startAt = a.startAt, utcOffsetS = a.utcOffsetS?.takeIf { it in -MOST_OFFSET_S..MOST_OFFSET_S }, elapsedS = seconds, timerS = seconds, distanceM = meters,
                    avgSpeedMps = speed, maxSpeedMps = null, avgHr = a.avgHr?.takeIf { it in BEATS }, maxHr = a.maxHr?.takeIf { it in BEATS }, avgCadence = null, maxCadence = null, cadenceUnit = null, avgPower = null, maxPower = null,
                    totalAscentM = null, totalDescentM = null, calories = null, deviceTrainingLoad = null,
                    device = a.device?.trim()?.take(MOST_NAME)?.ifEmpty { null }?.let { ParsedDevice(it, null, null) }, laps = emptyList(), samples = Samples(DoubleArray(0), emptyMap()),
                ),
                name = a.name?.trim()?.take(ActivityChangeRequest.MAX_NAME)?.ifEmpty { null } ?: ActivityImportService.defaultName(a.sport, null, a.startAt, a.utcOffsetS, zone),
                movingS = seconds, trainingLoad = null, trainingLoadMaxHr = null, startLat = null, startLng = null, polyline = null,
                splitsKm = emptyList(), splitsMile = emptyList(), bestEfforts = emptyList(), now = now, externalId = a.id,
            ),
        )
        events.publishEvent(ActivityImported(userId, id))
        return true
    }

    private fun HealthDayDto.sane() = copy(
        sleepSeconds = sleepSeconds?.takeIf { it in 1..DAY_S }, deepSeconds = deepSeconds?.takeIf { it in 0..DAY_S }, lightSeconds = lightSeconds?.takeIf { it in 0..DAY_S },
        remSeconds = remSeconds?.takeIf { it in 0..DAY_S }, awakeSeconds = awakeSeconds?.takeIf { it in 0..DAY_S }, hrv = hrv?.takeIf { it in 1..400 },
        restingHr = restingHr?.takeIf { it in BEATS }, steps = steps?.takeIf { it in 1..200_000 }, weightKg = weightKg?.takeIf { it in 20.0..400.0 },
    )

    private companion object {
        val BEATS = 25..250
        val LOOK_BACK = 60.days
        const val DAY_S = 86_400
        const val LEAST_S = 60
        const val MOST_S = 48 * 3600
        const val MOST_OFFSET_S = 18 * 3600
        const val MOST_MPS = 30.0
        const val MOST_ID = 100
        const val MOST_NAME = 60
    }
}

@RestController
class PhoneHealthController(private val service: PhoneHealthService) {
    @PutMapping(ApiPaths.ME_HEALTH)
    fun take(@AuthenticationPrincipal jwt: Jwt, @RequestBody req: HealthRequest): HealthResultDto = service.take(jwt.userId(), req)

    @DeleteMapping(ApiPaths.ME_HEALTH)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun forget(@AuthenticationPrincipal jwt: Jwt) = service.forget(jwt.userId())
}
