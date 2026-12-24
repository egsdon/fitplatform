package io.fitplatform.backend.weather

import io.fitplatform.backend.common.ApiException
import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.error.ErrorCodes
import io.fitplatform.contracts.api.weather.WeatherDto
import java.io.IOException
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Path
import java.time.Clock
import java.time.DateTimeException
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt
import org.slf4j.LoggerFactory
import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.http.HttpStatus
import org.springframework.scheduling.annotation.EnableScheduling
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Service
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

/** [dir]: where the forecast is kept, about 1.5 GB; empty for none. [sourceUrl]: where the American weather service puts its model's runs. */
@ConfigurationProperties("fitplatform.weather")
data class WeatherProperties(val dir: String = "", val sourceUrl: String = "https://noaa-gfs-bdp-pds.s3.amazonaws.com")

/**
 * The weather of the whole world, worked out here from the American weather service's model (GFS), whose data is in the public
 * domain. It runs every six hours; of its files, each some 500 MB, only the few fields the app shows are read. No one
 * outside is told where anybody is.
 */
@Service
@EnableScheduling
class WeatherService(private val props: WeatherProperties, private val clock: Clock) {
    private val log = LoggerFactory.getLogger(javaClass)
    private val files = props.dir.takeIf { it.isNotBlank() }?.let { ForecastFiles(Path.of(it)) }
    private val http by lazy { HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build() }

    /** Null while there is no forecast. */
    fun at(lat: Double, lng: Double, zone: ZoneId): WeatherDto? = files?.at(lat, lng, clock.instant())?.takeIf { it.size > 1 }?.let { forecast(it, zone) }

    @Scheduled(initialDelay = 20, fixedDelay = 1200, timeUnit = TimeUnit.SECONDS)
    fun refresh() {
        val files = files ?: return
        val newest = clock.instant().truncatedTo(ChronoUnit.DAYS).let { day -> generateSequence(day.plusSeconds(18 * 3600L)) { it.minusSeconds(RUN_EVERY) } }.first { it <= clock.instant() }
        try {
            // The last file of a run comes some five hours after its start.
            val run = generateSequence(newest) { it.minusSeconds(RUN_EVERY) }.take(4).takeWhile { files.run?.isBefore(it) ?: true }.firstOrNull { list(it, STEPS.last()) != null } ?: return
            read(run, files)
            files.run = run
            files.forget(clock.instant())
            log.info("The forecast of {} is here", run)
        } catch (e: IOException) {
            log.warn("The forecast didn't come: {}", e.toString())
        } catch (e: IllegalArgumentException) {
            log.warn("The forecast can't be read: {}", e.toString())
        } catch (e: IllegalStateException) {
            log.warn("The forecast can't be read: {}", e.toString())
        }
    }

    private fun read(run: Instant, files: ForecastFiles) {
        // The rain is told in sums that begin anew every six hours: reading starts with one.
        val gone = ((clock.instant().epochSecond - run.epochSecond) / 3600 - 1).coerceAtLeast(0).toInt() / SUM * SUM
        var sum: FloatArray? = null
        var last = gone
        for (step in STEPS.filter { it > gone }) {
            val parts = list(run, step) ?: throw IOException("Step $step is missing")
            fun field(name: String): FloatArray {
                val (from, to) = parts[name] ?: throw IOException("$name is missing at step $step")
                val field = Grib.read(get(address(run, step), "bytes=$from-${to ?: ""}") ?: throw IOException("Step $step went"))
                check(field.columns == ForecastFiles.COLUMNS && field.rows == ForecastFiles.ALL_ROWS) { "Another grid" }
                return field.values
            }
            val fallen = field(RAIN)
            val before = sum.takeIf { last % SUM != 0 }
            val span = step - last
            val rain = FloatArray(fallen.size) { i -> ((fallen[i] - (before?.get(i) ?: 0f)) / span).coerceAtLeast(0f) }
            files.write(run.plusSeconds(step * 3600L), Moment(field("TMP:2 m above ground"), field("APTMP:2 m above ground"), field("UGRD:10 m above ground"), field("VGRD:10 m above ground"), rain, field("CSNOW:surface"), field("TCDC:entire atmosphere"), field("CAPE:surface")))
            sum = fallen
            last = step
        }
    }

    /** Where each field is in the file of [step]: its first and last byte. Null when there is no such file yet. */
    private fun list(run: Instant, step: Int): Map<String, Pair<Long, Long?>>? {
        val lines = get(address(run, step) + ".idx")?.decodeToString()?.lines()?.map { it.split(':') }?.filter { it.size >= 6 } ?: return null
        return buildMap {
            lines.forEachIndexed { i, l ->
                // Averages over the hours before have the same names; rain has a sum since the run's start too, always after the other.
                val wanted = if (l[3] == "APCP") l[5].contains("acc") else l[5].endsWith(" fcst") && !OVER_HOURS.containsMatchIn(l[5])
                if (wanted) putIfAbsent("${l[3]}:${l[4]}", l[1].toLong() to lines.getOrNull(i + 1)?.get(1)?.toLong()?.minus(1))
            }
        }
    }

    private fun address(run: Instant, step: Int): String {
        val at = run.atOffset(ZoneOffset.UTC)
        return "${props.sourceUrl.trimEnd('/')}/gfs.${DAY.format(at)}/${HOUR.format(at)}/atmos/gfs.t${HOUR.format(at)}z.pgrb2.0p25.f%03d".format(step)
    }

    /** Null when it isn't there. */
    private fun get(url: String, range: String? = null): ByteArray? {
        val request = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(60)).header("User-Agent", "fitness-app/1.0")
        range?.let { request.header("Range", it) }
        val answer = http.send(request.build(), HttpResponse.BodyHandlers.ofByteArray())
        return when (answer.statusCode()) {
            if (range == null) 200 else 206 -> answer.body()
            403, 404 -> null
            else -> throw IOException("${answer.statusCode()} from the weather service")
        }
    }

    private companion object {
        const val RUN_EVERY = 6 * 3600L
        const val SUM = 6
        const val RAIN = "APCP:surface"
        val OVER_HOURS = Regex(" (ave|acc|max|min) ")

        /** Every hour for three and a half days, then every three, then every six hours for up to 16 days. */
        val STEPS = (1..84).toList() + (87..120 step 3) + (126..384 step 6)
        val DAY: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd")
        val HOUR: DateTimeFormatter = DateTimeFormatter.ofPattern("HH")
    }
}

@RestController
class WeatherController(private val weather: WeatherService) {
    @GetMapping(ApiPaths.WEATHER)
    fun forecast(@RequestParam lat: Double, @RequestParam lng: Double, @RequestParam zone: String): WeatherDto {
        val there = try { ZoneId.of(zone) } catch (_: DateTimeException) { null }
        if (there == null || lat !in -90.0..90.0 || lng !in -180.0..180.0) throw ApiException(HttpStatus.BAD_REQUEST, ErrorCodes.VALIDATION_FAILED, "No such place or time zone")
        fun Double.about() = (this * 10).roundToInt() / 10.0
        return weather.at(lat.about(), lng.about(), there) ?: throw ApiException(HttpStatus.SERVICE_UNAVAILABLE, ErrorCodes.WEATHER_UNAVAILABLE, "There is no forecast right now")
    }
}
