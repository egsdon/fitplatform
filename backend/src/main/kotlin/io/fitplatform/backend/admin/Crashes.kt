package io.fitplatform.backend.admin

import io.fitplatform.backend.common.ApiException
import io.fitplatform.backend.common.instant
import io.fitplatform.backend.common.toOffsetDateTime
import io.fitplatform.backend.common.userId
import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.CrashReportRequest
import io.fitplatform.contracts.api.error.ErrorCodes
import java.time.Clock
import java.util.UUID
import kotlin.time.Duration.Companion.days
import kotlin.time.toKotlinInstant
import org.springframework.http.HttpStatus
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.stereotype.Service
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

/** What the apps say when they stopped by themselves, kept for [KEPT]. */
@Service
class Crashes(private val jdbc: JdbcClient, private val clock: Clock) {
    private fun now() = clock.instant().toKotlinInstant()

    fun save(userId: UUID, r: CrashReportRequest) {
        val today = jdbc.sql("select count(*) from crash_report where user_id = :u and received_at > :from").param("u", userId).param("from", (now() - 1.days).toOffsetDateTime()).query(Int::class.java).single()
        if (today >= A_DAY) throw ApiException(HttpStatus.TOO_MANY_REQUESTS, ErrorCodes.RATE_LIMITED, "Enough reports for today")
        fun words(text: String) = text.filterNot { it.isISOControl() }.take(CrashReportRequest.MAX_WORDS)
        jdbc.sql(
            """
            insert into crash_report (id, user_id, platform, app_version, system, device, at, received_at, error, stack)
            values (:id, :u, :platform, :version, :system, :device, :at, :now, :error, :stack)
            """,
        ).param("id", UUID.randomUUID()).param("u", userId).param("platform", words(r.platform)).param("version", words(r.appVersion)).param("system", words(r.system)).param("device", words(r.device))
            .param("at", minOf(r.at, now()).toOffsetDateTime()).param("now", now().toOffsetDateTime()).param("error", words(r.error)).param("stack", r.stack.replace("\u0000", "").take(CrashReportRequest.MAX_STACK)).update()
    }

    /** Alike ones together, the latest first. */
    fun all(): List<AdminCrashDto> = jdbc.sql(
        """
        select error, stack, platform, count(*) as times, count(distinct user_id) as people, max(at) as last,
               (array_agg(app_version order by at desc))[1] as version, (array_agg(device || ', ' || system order by at desc))[1] as device
        from crash_report group by error, stack, platform order by max(at) desc limit $SHOWN
        """,
    ).query { rs, _ ->
        AdminCrashDto(rs.getString("error"), rs.getString("stack"), rs.getString("platform"), rs.getInt("times"), rs.getInt("people"), rs.instant("last"), rs.getString("version"), rs.getString("device"))
    }.list()

    @Scheduled(cron = "0 40 3 * * *")
    fun forget() {
        jdbc.sql("delete from crash_report where received_at < :before").param("before", (now() - KEPT).toOffsetDateTime()).update()
    }

    private companion object {
        val KEPT = 90.days
        const val A_DAY = 20
        const val SHOWN = 50
    }
}

@RestController
class CrashController(private val crashes: Crashes) {
    @PostMapping(ApiPaths.CRASHES)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun report(@AuthenticationPrincipal jwt: Jwt, @RequestBody request: CrashReportRequest) = crashes.save(jwt.userId(), request)
}
