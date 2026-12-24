package io.fitplatform.backend.weather

import io.fitplatform.contracts.api.weather.WeatherDayDto
import io.fitplatform.contracts.api.weather.WeatherDto
import io.fitplatform.contracts.api.weather.WeatherHourDto
import io.fitplatform.contracts.api.weather.WeatherSky
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.nio.file.StandardOpenOption.READ
import java.time.Instant
import java.time.ZoneId
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.time.toKotlinInstant
import kotlinx.datetime.toKotlinLocalDate

/** The weather at one moment, everywhere: what the model has, on its own grid. */
internal class Moment(
    val temperatureK: FloatArray, val feelsK: FloatArray, val eastMs: FloatArray, val northMs: FloatArray,
    /** Rain and melted snow, in mm an hour, over the hours before. */
    val rainMm: FloatArray, val snow: FloatArray, val cloud: FloatArray, val cape: FloatArray,
)

/** The weather at one place and moment. */
internal class Point(val at: Instant, val temperatureC: Double, val feelsC: Double, val windKmh: Double, val rainMm: Double, val cloud: Double, val snow: Boolean, val cape: Double) {
    val storm: Boolean get() = cape >= STORMY && rainMm >= SHOWER
    fun sky(rain: Double = rainMm, felt: Double = FELT): WeatherSky = when {
        rain >= felt -> if (snow) WeatherSky.SNOW else WeatherSky.RAIN
        cloud >= CLOUDY -> WeatherSky.CLOUDS
        else -> WeatherSky.CLEAR
    }

    companion object {
        /** The least rain an hour that is felt, in mm: less is only clouds. */
        const val FELT = 0.2
        private const val CLOUDY = 50.0

        /** Air this ready to rise (J/kg), with a shower in it, means thunder. The app's own rule. */
        private const val STORMY = 1000.0
        private const val SHOWER = 0.5
    }
}

/**
 * The forecast on the server's disk, one file for each moment, named by its hours since 1970. A newer run writes over an older one's
 * moments, so there is never a time without a forecast, nor two whole ones on the disk.
 */
internal class ForecastFiles(private val dir: Path) {
    fun write(at: Instant, m: Moment) {
        val out = ByteBuffer.allocate(CELLS * SIZE)
        for (i in 0 until CELLS) {
            val c = TOP * COLUMNS + i
            out.putShort(tenths(m.temperatureK[c] - KELVIN)).putShort(tenths(m.feelsK[c] - KELVIN))
            out.putShort(tenths(hypot(m.eastMs[c], m.northMs[c]) * 3.6)).putShort((m.rainMm[c].coerceIn(0f, 300f) * 100).roundToInt().toShort())
            out.put(m.cloud[c].roundToInt().coerceIn(0, 100).toByte()).put(if (m.snow[c] >= 0.5f) 1 else 0)
            out.putShort(m.cape[c].roundToInt().coerceIn(0, 10_000).toShort())
        }
        Files.createDirectories(dir)
        val part = dir.resolve("part")
        Files.write(part, out.array())
        Files.move(part, file(hours(at)), ATOMIC_MOVE, REPLACE_EXISTING)
    }

    /** What is past goes, but for the last hour. */
    fun forget(now: Instant) = moments().filter { it < hours(now) - 1 }.forEach { Files.deleteIfExists(file(it)) }

    /** The run that is on the disk, whole. */
    var run: Instant?
        get() = dir.resolve(RUN).takeIf(Files::isRegularFile)?.let { runCatching { Instant.parse(Files.readString(it)) }.getOrNull() }
        set(value) { Files.writeString(dir.resolve(RUN), "$value") }

    fun at(lat: Double, lng: Double, from: Instant): List<Point> {
        val row = ((NORTH - lat) * PER_DEGREE).coerceIn(0.0, ROWS - 1.0)
        val column = (lng + 360) % 360 * PER_DEGREE
        val r = floor(row).toInt().coerceAtMost(ROWS - 2)
        val c = floor(column).toInt() % COLUMNS
        val down = row - r
        val right = column - floor(column)
        val corners = listOf((r to c) to (1 - down) * (1 - right), (r to (c + 1) % COLUMNS) to (1 - down) * right, (r + 1 to c) to down * (1 - right), (r + 1 to (c + 1) % COLUMNS) to down * right)
        return moments().filter { it >= hours(from) }.mapNotNull { h -> point(h, corners) }
    }

    /** Between the four places of the grid around it; null when the file has just gone. */
    private fun point(hour: Long, corners: List<Pair<Pair<Int, Int>, Double>>): Point? = try {
        FileChannel.open(file(hour), READ).use { f ->
            val sums = DoubleArray(7)
            val b = ByteBuffer.allocate(SIZE)
            for ((cell, weight) in corners) {
                b.clear()
                while (b.hasRemaining()) if (f.read(b, (cell.first * COLUMNS + cell.second).toLong() * SIZE + b.position()) < 0) return null
                b.flip()
                for (k in 0..2) sums[k] += b.getShort() / 10.0 * weight
                sums[3] += b.getShort() / 100.0 * weight
                sums[4] += b.get() * weight
                sums[5] += b.get() * weight
                sums[6] += b.getShort() * weight
            }
            Point(Instant.ofEpochSecond(hour * HOUR), sums[0], sums[1], sums[2], sums[3], sums[4], sums[5] >= 0.5, sums[6])
        }
    } catch (_: java.nio.file.NoSuchFileException) {
        null
    }

    private fun moments(): List<Long> = if (!Files.isDirectory(dir)) emptyList() else Files.list(dir).use { all -> all.toList().mapNotNull { it.fileName.toString().toLongOrNull() }.sorted() }
    private fun file(hour: Long) = dir.resolve("$hour")
    private fun hours(at: Instant) = Math.floorDiv(at.epochSecond, HOUR)
    private fun tenths(x: Number): Short = (x.toDouble() * 10).roundToInt().coerceIn(-32_000, 32_000).toShort()

    companion object {
        const val COLUMNS = 1440
        const val ALL_ROWS = 721
        private const val PER_DEGREE = 4

        /** Kept from 75° north to 60° south: no one runs beyond. */
        private const val NORTH = 75
        private const val TOP = (90 - NORTH) * PER_DEGREE
        private const val ROWS = (NORTH + 60) * PER_DEGREE + 1
        private const val CELLS = ROWS * COLUMNS
        private const val SIZE = 12
        private const val KELVIN = 273.15f
        private const val RUN = "run"
        private const val HOUR = 3600L
    }
}

/** [points] as the app shows them: by the hour as far as there is one for each, and by the day in [zone]. */
internal fun forecast(points: List<Point>, zone: ZoneId): WeatherDto {
    fun Double.short() = (this * 10).roundToInt() / 10.0
    // The rain told for a moment fell in the hours before it: an hour's is told by the moment at its end.
    val hours = points.zipWithNext().takeWhile { (a, b) -> b.at.epochSecond - a.at.epochSecond == 3600L }.map { (a, b) ->
        val wet = Point(a.at, a.temperatureC, a.feelsC, a.windKmh, b.rainMm, a.cloud, b.snow, maxOf(a.cape, b.cape))
        WeatherHourDto(a.at.toKotlinInstant(), wet.sky(), a.temperatureC.short(), a.feelsC.short(), (b.rainMm * 100).roundToInt() / 100.0, a.windKmh.short(), wet.storm)
    }
    val spans = points.zipWithNext().associate { (a, b) -> b.at to (b.at.epochSecond - a.at.epochSecond) / 3600.0 }
    val days = points.groupBy { it.at.atZone(zone).toLocalDate() }.toSortedMap().entries.toList()
    // The last one ends where the forecast does, not where the day does.
    return WeatherDto(hours, days.dropLast(1).map { (date, day) ->
        val rain = day.sumOf { it.rainMm * (spans[it.at] ?: 1.0) }
        val whole = Point(day.first().at, 0.0, 0.0, 0.0, rain, day.map { it.cloud }.average(), day.filter { it.rainMm > 0 }.let { wet -> wet.isNotEmpty() && wet.count { it.snow } * 2 > wet.size }, 0.0)
        WeatherDayDto(date.toKotlinLocalDate(), whole.sky(felt = A_WET_DAY), day.minOf { it.temperatureC }.short(), day.maxOf { it.temperatureC }.short(), day.maxOf { it.windKmh }.short())
    })
}

/** From this much on, in mm, a day is called rainy. */
private const val A_WET_DAY = 1.0
