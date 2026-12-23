package io.fitplatform.backend.safety

import io.fitplatform.backend.common.ApiException
import io.fitplatform.backend.common.instant
import io.fitplatform.backend.common.toOffsetDateTime
import io.fitplatform.backend.common.userId
import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.error.ErrorCodes
import io.fitplatform.contracts.api.error.FieldError
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.contracts.api.safety.SafetyLinkDto
import io.fitplatform.contracts.api.safety.SafetyRunRequest
import java.security.SecureRandom
import java.time.Clock
import java.util.Base64
import java.util.Locale
import java.util.UUID
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlin.time.toKotlinInstant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.springframework.http.HttpStatus
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.stereotype.Service
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

/** What a safety page says. Times are the runner's own, as "18:04". */
sealed interface Watched {
    val name: String

    data class Home(override val name: String) : Watched
    data class Out(override val name: String, val since: String, val distance: String, val minutesAgo: Int) : Watched

    /** Nothing heard for a while: only now the [place] is shown. */
    data class Quiet(override val name: String, val heard: String, val place: Pair<Double, Double>?) : Watched
    data class Done(override val name: String, val at: String, val distance: String) : Watched
}

/** A runner's page for someone at home, without an account: whoever has its address sees whether they are out, and that they finished. */
@Service
class SafetyLinks(private val jdbc: JdbcClient, private val clock: Clock) {
    private val random = SecureRandom()
    private fun now() = clock.instant().toKotlinInstant()

    fun of(userId: UUID): SafetyLinkDto =
        SafetyLinkDto(jdbc.sql("select token from safety_link where user_id = :u").param("u", userId).query(String::class.java).optional().orElse(null))

    /** A new address; the one before stops working. */
    fun make(userId: UUID): SafetyLinkDto {
        val token = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(18).also(random::nextBytes))
        jdbc.sql("insert into safety_link (user_id, token) values (:u, :t) on conflict (user_id) do update set token = excluded.token").param("u", userId).param("t", token).update()
        return SafetyLinkDto(token)
    }

    fun drop(userId: UUID): SafetyLinkDto {
        jdbc.sql("delete from safety_link where user_id = :u").param("u", userId).update()
        return SafetyLinkDto()
    }

    /** Word of a run. That of an earlier run, or of one that is done, changes nothing. */
    fun hear(userId: UUID, run: SafetyRunRequest) {
        val place = run.lat != null && run.lng != null
        if (!run.distanceM.isFinite() || run.distanceM < 0 || run.seconds < 0 || place && (run.lat!! !in -90.0..90.0 || run.lng!! !in -180.0..180.0)) {
            throw ApiException.validation(listOf(FieldError("distanceM", "INVALID", "Not a run")))
        }
        if (of(userId).token == null) throw ApiException(HttpStatus.NOT_FOUND, ErrorCodes.NOT_FOUND, "No safety link")
        jdbc.sql(
            """
            update safety_link set started_at = :s, distance_m = :m, seconds = :t, heard_at = :now, done_at = cast(:done as timestamptz),
                lat = case when cast(:done as timestamptz) is null then coalesce(cast(:lat as double precision), case when started_at = :s then lat end) end,
                lng = case when cast(:done as timestamptz) is null then coalesce(cast(:lng as double precision), case when started_at = :s then lng end) end
            where user_id = :u and (started_at is null or started_at < :s or started_at = :s and done_at is null)
            """,
        ).param("u", userId).param("s", run.startedAt.toOffsetDateTime()).param("m", run.distanceM).param("t", run.seconds).param("now", now().toOffsetDateTime())
            .param("done", run.doneAt?.let { minOf(it, now()) }?.toOffsetDateTime()).param("lat", run.lat).param("lng", run.lng).update()
    }

    fun watch(token: String): Watched? = jdbc.sql(
        "select l.*, p.display_name, p.timezone, p.unit_system from safety_link l join user_profile p on p.user_id = l.user_id where l.token = :t",
    ).param("t", token).query { rs, _ ->
        val name = rs.getString("display_name")
        val zone = runCatching { TimeZone.of(rs.getString("timezone")) }.getOrDefault(TimeZone.UTC)
        fun clock(at: Instant) = at.toLocalDateTime(zone).let { String.format(Locale.ROOT, "%02d:%02d", it.hour, it.minute) }
        if (rs.getObject("started_at") == null) return@query Watched.Home(name)
        val heard = rs.instant("heard_at")
        val silent = now() - heard
        val distance = distance(rs.getDouble("distance_m"), UnitSystem.valueOf(rs.getString("unit_system")))
        when {
            silent > FORGOTTEN -> Watched.Home(name)
            rs.getObject("done_at") != null -> Watched.Done(name, clock(rs.instant("done_at")), distance)
            silent > QUIET -> Watched.Quiet(name, clock(heard), if (rs.getObject("lat") == null || rs.getObject("lng") == null) null else rs.getDouble("lat") to rs.getDouble("lng"))
            else -> Watched.Out(name, clock(rs.instant("started_at")), distance, silent.inWholeMinutes.toInt())
        }
    }.optional().orElse(null)

    private fun distance(meters: Double, units: UnitSystem) =
        if (units == UnitSystem.IMPERIAL) String.format(Locale.ROOT, "%.1f mi", meters / 1609.344) else String.format(Locale.ROOT, "%.1f km", meters / 1000)

    /** A day later nobody needs to know where someone was. */
    @Scheduled(cron = "0 50 * * * *")
    fun forget() {
        jdbc.sql("update safety_link set started_at = null, distance_m = null, seconds = null, lat = null, lng = null, heard_at = null, done_at = null where heard_at < :old")
            .param("old", (now() - FORGOTTEN).toOffsetDateTime()).update()
    }

    private companion object {
        val QUIET = 15.minutes
        val FORGOTTEN = 24.hours
    }
}

@RestController
class SafetyLinkController(private val links: SafetyLinks) {
    @GetMapping(ApiPaths.SAFETY_LINK)
    fun get(@AuthenticationPrincipal jwt: Jwt): SafetyLinkDto = links.of(jwt.userId())

    @PostMapping(ApiPaths.SAFETY_LINK)
    fun make(@AuthenticationPrincipal jwt: Jwt): SafetyLinkDto = links.make(jwt.userId())

    @DeleteMapping(ApiPaths.SAFETY_LINK)
    fun drop(@AuthenticationPrincipal jwt: Jwt): SafetyLinkDto = links.drop(jwt.userId())

    @PostMapping(ApiPaths.SAFETY_RUN)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun hear(@AuthenticationPrincipal jwt: Jwt, @RequestBody request: SafetyRunRequest) = links.hear(jwt.userId(), request)
}
