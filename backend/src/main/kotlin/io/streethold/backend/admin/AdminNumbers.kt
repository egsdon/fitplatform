package io.streethold.backend.admin

import io.micrometer.core.instrument.MeterRegistry
import io.streethold.backend.common.toOffsetDateTime
import io.streethold.backend.integration.garmin.GarminProperties
import io.streethold.backend.mail.Mailer
import io.streethold.backend.map.MapProperties
import io.streethold.backend.push.PushTransport
import io.streethold.contracts.api.push.PushPlatform
import io.streethold.contracts.fit.PHONE_PRODUCTS
import java.io.File
import java.lang.management.ManagementFactory
import java.time.Clock
import java.util.concurrent.TimeUnit
import kotlin.time.Instant
import kotlin.time.toKotlinInstant
import kotlinx.datetime.toKotlinLocalDate
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Service

/** How the app is used over time, and how the server is doing. */
@Service
class AdminNumbers(
    private val jdbc: JdbcClient,
    private val meters: MeterRegistry,
    private val problems: Problems,
    private val mailer: Mailer,
    private val garmin: GarminProperties,
    private val map: MapProperties,
    private val pushes: List<PushTransport>,
    private val clock: Clock,
) {
    private fun now() = clock.instant().toKotlinInstant()

    fun numbers(days: Int): AdminNumbersDto {
        val lines = jdbc.sql(
            """
            with day as (select generate_series(cast(:first as date), cast(:today as date), interval '1 day')::date as d)
            select d,
                   coalesce(j.n, 0) as joined, coalesce(o.n, 0) as people, coalesce(a.n, 0) as activities
            from day
            left join (select (created_at at time zone 'UTC')::date as on_day, count(*) as n from user_account where created_at >= :from group by 1) j on j.on_day = d
            left join (select (created_at at time zone 'UTC')::date as on_day, count(distinct user_id) as n from refresh_token where created_at >= :from group by 1) o on o.on_day = d
            left join (select (created_at at time zone 'UTC')::date as on_day, count(*) as n from activity where created_at >= :from and deleted_at is null group by 1) a on a.on_day = d
            order by d
            """,
        ).let { q ->
            val today = now().toOffsetDateTime().toLocalDate()
            val first = today.minusDays(days.coerceIn(7, MOST_DAYS) - 1L)
            q.param("first", first).param("today", today).param("from", first.atStartOfDay().atOffset(java.time.ZoneOffset.UTC))
        }.query { rs, _ ->
            AdminDayDto(rs.getDate("d").toLocalDate().toKotlinLocalDate(), rs.getInt("joined"), rs.getInt("people"), rs.getInt("activities"))
        }.list()
        val (recorded, fromGarmin, all) = jdbc.sql(
            """
            select count(*) filter (where $RECORDED) as recorded, count(*) filter (where source = 'GARMIN') as garmin, count(*) as n
            from activity where deleted_at is null
            """,
        ).query { rs, _ -> Triple(rs.getInt("recorded"), rs.getInt("garmin"), rs.getInt("n")) }.single()
        return AdminNumbersDto(lines, used(), recorded, fromGarmin, all - recorded - fromGarmin)
    }

    private fun used(): List<AdminUsedDto> = Used.entries.map { what ->
        AdminUsedDto(
            what,
            jdbc.sql(
                when (what) {
                    Used.PLAN -> "select count(*) from training_plan where status in ('ACTIVE', 'PAUSED')"
                    Used.FRIENDS -> "select count(distinct user_id) from friendship"
                    Used.CREW -> "select count(*) from crew_member"
                    Used.SHARES_RUNS -> "select count(*) from user_profile where runs_for <> 'ME'"
                    Used.TOWN -> "select count(*) from user_profile where share_rank"
                    Used.GARMIN -> "select count(*) from external_integration where status = 'CONNECTED'"
                    Used.INTERVALS -> "select count(*) from intervals_connection where status = 'CONNECTED'"
                    Used.ANDROID_PUSH -> "select count(distinct user_id) from push_device where platform = 'ANDROID'"
                    Used.IPHONE_PUSH -> "select count(distinct user_id) from push_device where platform = 'IOS'"
                },
            ).query(Int::class.java).single(),
        )
    }

    fun server(): AdminServerDto {
        val runtime = Runtime.getRuntime()
        val disk = File(".").absoluteFile
        val timers = meters.find("http.server.requests").timers()
        val requests = timers.sumOf { it.count() }
        val byAddress = timers.groupBy { "${it.id.getTag("method")} ${it.id.getTag("uri")}" }.mapNotNull { (address, all) ->
            val times = all.sumOf { it.count() }
            if (times == 0L) null
            else AdminAddressDto(address, times, all.sumOf { it.totalTime(TimeUnit.MILLISECONDS) } / times, all.maxOf { it.max(TimeUnit.MILLISECONDS) })
        }
        return AdminServerDto(
            upSince = Instant.fromEpochMilliseconds(ManagementFactory.getRuntimeMXBean().startTime),
            memoryUsedMb = mb(runtime.totalMemory() - runtime.freeMemory()), memoryMostMb = mb(runtime.maxMemory()),
            diskFreeMb = mb(disk.usableSpace), diskMb = mb(disk.totalSpace),
            databaseMb = mb(jdbc.sql("select pg_database_size(current_database())").query(Long::class.java).single()),
            requests = requests,
            failed = timers.filter { it.id.getTag("outcome") == "SERVER_ERROR" }.sumOf { it.count() },
            averageMs = if (requests == 0L) 0.0 else timers.sumOf { it.totalTime(TimeUnit.MILLISECONDS) } / requests,
            slowest = byAddress.sortedByDescending { it.averageMs }.take(8),
            parts = listOf(
                AdminPartDto(ServerPart.MAIL, mailer.on),
                AdminPartDto(ServerPart.ANDROID_PUSH, pushes.any { it.platform == PushPlatform.ANDROID && it.enabled }),
                AdminPartDto(ServerPart.IPHONE_PUSH, pushes.any { it.platform == PushPlatform.IOS && it.enabled }),
                AdminPartDto(ServerPart.GARMIN, garmin.oauth || garmin.personal),
                AdminPartDto(ServerPart.OWN_MAP, map.dir.isNotBlank()),
            ),
            problems = problems.all(),
        )
    }

    private fun mb(bytes: Long) = (bytes / (1024 * 1024)).toInt()

    companion object {
        const val MOST_DAYS = 365

        /** With the app itself: see `DeviceDto.isPhone`. */
        val RECORDED = "device_product in (${PHONE_PRODUCTS.joinToString { "'$it'" }}) and lower(device_manufacturer) = 'development'"
    }
}
