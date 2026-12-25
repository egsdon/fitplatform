package io.streethold.contracts.fit

import io.streethold.contracts.api.activity.DeviceDto
import io.streethold.contracts.api.activity.Sport
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.time.Instant
import kotlinx.serialization.Serializable

/** Where someone was [elapsedMs] after the start, and how far they had come; [hr] with a heart rate strap. On a treadmill there is no place. */
data class TrackPoint(val elapsedMs: Long, val lat: Double?, val lng: Double?, val distanceM: Double, val hr: Int? = null)

/** A part of it: a step of the workout that was followed, [step] counting from 0 with repeats written out; null after its end. */
@Serializable
data class TrackLap(val fromMs: Long, val toMs: Long, val timerMs: Long, val distanceM: Double, val step: Int? = null)

/** An activity recorded by the phone. [timerMs] leaves out the pauses, [elapsedMs] has them. */
data class Track(
    val sport: Sport,
    val startAt: Instant,
    val utcOffsetS: Int,
    val elapsedMs: Long,
    val timerMs: Long,
    val points: List<TrackPoint>,
    val laps: List<TrackLap> = emptyList(),
    /** On a treadmill: no places, and [distanceM] is what the treadmill said, 0 when nobody told. */
    val indoor: Boolean = false,
    val distanceM: Double = points.lastOrNull()?.distanceM ?: 0.0,
)

/** The maker and product in a file the phone wrote. FIT has one number for every maker without its own. */
const val PHONE_MAKER = "DEVELOPMENT"
const val PHONE_PRODUCT = "Streethold"

/** Every product name the phone ever wrote: runs from before the app got its name say FitPlatform. */
val PHONE_PRODUCTS = listOf(PHONE_PRODUCT, "FitPlatform")

val DeviceDto.isPhone: Boolean get() = manufacturer.equals(PHONE_MAKER, ignoreCase = true) && product in PHONE_PRODUCTS

/**
 * Writes a [Track] as a FIT activity file, the kind a watch makes, so a run recorded with the phone goes the same way
 * as any other. Only what was measured is in it: time, place, distance and the speed that follows from them, and heart
 * rate from a strap. A treadmill run has the distance as a whole only.
 */
object FitWriter {
    private const val FIT_EPOCH_S = 631_065_600L
    private const val SEMICIRCLES_PER_DEGREE = 2147483648.0 / 180.0
    private const val SPEED_WINDOW_MS = 10_000L

    private const val ENUM = 0x00
    private const val U8 = 0x02
    private const val NO_U8 = 0xFF
    private const val NO_U16 = 0xFFFF
    private const val NO_U32 = 0xFFFFFFFFL
    private const val STRING = 0x07
    private const val U16 = 0x84
    private const val S32 = 0x85
    private const val U32 = 0x86

    private class Field(val number: Int, val size: Int, val type: Int)

    fun write(track: Track): ByteArray {
        val body = Bytes()
        val start = track.startAt.epochSeconds - FIT_EPOCH_S
        val end = start + (track.elapsedMs / 1000.0).roundToLong()
        val name = PHONE_PRODUCT.encodeToByteArray() + 0

        body.define(0, 0, Field(0, 1, ENUM), Field(1, 2, U16), Field(2, 2, U16), Field(4, 4, U32), Field(8, name.size, STRING))
        body.u8(0).u8(4).u16(255).u16(0).u32(start).raw(name)

        if (track.indoor) body.define(1, 20, Field(253, 4, U32), Field(3, 1, U8))
        else body.define(1, 20, Field(253, 4, U32), Field(0, 4, S32), Field(1, 4, S32), Field(5, 4, U32), Field(6, 2, U16), Field(3, 1, U8))
        var back = 0
        var lastSecond = -1L
        var fastest = 0
        track.points.forEachIndexed { i, p ->
            // One a second: a file's times are whole seconds.
            val second = p.elapsedMs / 1000
            if (second == lastSecond) return@forEachIndexed
            lastSecond = second
            val lat = p.lat
            val lng = p.lng
            if (track.indoor || lat == null || lng == null) {
                if (track.indoor && p.hr != null) body.u8(1).u32(start + second).u8(p.hr)
                return@forEachIndexed
            }
            while (back < i - 1 && p.elapsedMs - track.points[back + 1].elapsedMs >= SPEED_WINDOW_MS) back++
            val from = track.points[back]
            val speed = if (p.elapsedMs > from.elapsedMs) ((p.distanceM - from.distanceM) * 1_000_000 / (p.elapsedMs - from.elapsedMs)).roundToInt().coerceIn(0, 65_534) else 0
            if (p.elapsedMs - from.elapsedMs >= SPEED_WINDOW_MS) fastest = maxOf(fastest, speed)
            body.u8(1).u32(start + second).u32(semicircles(lat)).u32(semicircles(lng)).u32((p.distanceM * 100).roundToLong()).u16(speed).u8(p.hr ?: NO_U8)
        }

        if (track.laps.isNotEmpty()) {
            body.define(
                4, 19, Field(253, 4, U32), Field(2, 4, U32), Field(7, 4, U32), Field(8, 4, U32), Field(9, 4, U32),
                Field(13, 2, U16), Field(71, 2, U16), Field(15, 1, U8), Field(16, 1, U8), Field(24, 1, ENUM), Field(25, 1, ENUM),
            )
            for (lap in track.laps) {
                val beats = track.points.filter { it.elapsedMs in lap.fromMs..lap.toMs }.mapNotNull { it.hr }
                body.u8(4).u32(start + (lap.toMs / 1000.0).roundToLong()).u32(start + (lap.fromMs / 1000.0).roundToLong()).u32(lap.toMs - lap.fromMs).u32(lap.timerMs)
                    .u32(if (track.indoor) NO_U32 else (lap.distanceM * 100).roundToLong()).u16(if (track.indoor) NO_U16 else speed(lap.distanceM, lap.timerMs)).u16(lap.step ?: NO_U16)
                    .u8(average(beats)).u8(beats.maxOrNull() ?: NO_U8).u8(0).u8(sport(track.sport))
            }
        }

        val distance = track.distanceM
        val beats = track.points.mapNotNull { it.hr }
        val average = speed(distance, track.timerMs)
        body.define(
            2, 18, Field(253, 4, U32), Field(2, 4, U32), Field(7, 4, U32), Field(8, 4, U32), Field(9, 4, U32),
            Field(14, 2, U16), Field(15, 2, U16), Field(5, 1, ENUM), Field(6, 1, ENUM), Field(16, 1, U8), Field(17, 1, U8),
        )
        body.u8(2).u32(end).u32(start).u32(track.elapsedMs).u32(track.timerMs).u32((distance * 100).roundToLong())
            .u16(average).u16(if (track.indoor) NO_U16 else maxOf(fastest, average)).u8(sport(track.sport)).u8(if (track.indoor) indoors(track.sport) else 0).u8(average(beats)).u8(beats.maxOrNull() ?: NO_U8)

        body.define(3, 34, Field(253, 4, U32), Field(0, 4, U32), Field(5, 4, U32), Field(1, 2, U16), Field(2, 1, ENUM), Field(3, 1, ENUM), Field(4, 1, ENUM))
        body.u8(3).u32(end).u32(track.timerMs).u32(end + track.utcOffsetS).u16(1).u8(0).u8(26).u8(1)

        val data = body.done()
        val header = Bytes().u8(14).u8(0x10).u16(2100).u32(data.size.toLong()).raw(".FIT".encodeToByteArray())
        val file = Bytes().raw(header.done()).u16(crc(header.done())).raw(data)
        return file.done().let { it + Bytes().u16(crc(it)).done() }
    }

    /** Millimetres a second. */
    private fun speed(meters: Double, ms: Long): Int = if (ms > 0) min(65_534, (meters * 1_000_000 / ms).roundToInt()) else 0
    private fun average(beats: List<Int>): Int = if (beats.isEmpty()) NO_U8 else beats.average().roundToInt()

    private fun semicircles(degrees: Double): Long = (degrees * SEMICIRCLES_PER_DEGREE).roundToLong()

    private fun sport(s: Sport): Int = when (s) {
        Sport.RUNNING -> 1
        Sport.CYCLING -> 2
        Sport.WALKING -> 11
        Sport.HIKING -> 17
        else -> 0
    }

    /** FIT's sub-sports: a treadmill, and walking indoors. */
    private fun indoors(s: Sport): Int = if (s == Sport.WALKING) 27 else 1

    private fun Bytes.define(local: Int, message: Int, vararg fields: Field) {
        u8(0x40 or local).u8(0).u8(0).u16(message).u8(fields.size)
        fields.forEach { u8(it.number).u8(it.size).u8(it.type) }
    }

    /** Lowest byte first, as the files are. */
    private class Bytes {
        private var buffer = ByteArray(1024)
        private var size = 0

        fun u8(v: Int): Bytes {
            if (size == buffer.size) buffer = buffer.copyOf(size * 2)
            buffer[size++] = v.toByte()
            return this
        }

        fun u16(v: Int) = u8(v).u8(v shr 8)
        fun u32(v: Long) = u16(v.toInt()).u16((v shr 16).toInt())
        fun raw(b: ByteArray): Bytes = also { b.forEach { u8(it.toInt()) } }
        fun done(): ByteArray = buffer.copyOf(size)
    }

    private val CRC = intArrayOf(
        0x0000, 0xCC01, 0xD801, 0x1400, 0xF001, 0x3C00, 0x2800, 0xE401, 0xA001, 0x6C00, 0x7800, 0xB401, 0x5000, 0x9C01, 0x8801, 0x4400,
    )

    private fun crc(bytes: ByteArray): Int {
        var crc = 0
        for (b in bytes) {
            for (half in intArrayOf(b.toInt() and 0xF, (b.toInt() shr 4) and 0xF)) {
                crc = ((crc shr 4) and 0x0FFF) xor CRC[crc and 0xF] xor CRC[half]
            }
        }
        return crc
    }
}
