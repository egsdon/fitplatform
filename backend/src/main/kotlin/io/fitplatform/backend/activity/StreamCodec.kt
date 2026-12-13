package io.fitplatform.backend.activity

import io.fitplatform.contracts.api.activity.StreamMetric
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.InputStream
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import kotlin.math.roundToLong

/**
 * Compact storage for one sample column: each value is scaled to an integer, delta-encoded against the
 * previous recorded value, zigzag-mapped and written as a varint; then the whole column is gzipped.
 * A varint of 0 marks a sample with no value, so gaps survive the round trip.
 */
object StreamCodec {
    const val ENCODING = "zzv1-gzip"

    /** Fixed-point resolution per metric, finer than what devices record. */
    fun scaleFor(metric: StreamMetric): Double = when (metric) {
        StreamMetric.TIME_OFFSET -> 1_000.0 // ms
        StreamMetric.LAT, StreamMetric.LNG -> 1e7 // ~1 cm
        StreamMetric.DISTANCE -> 100.0 // cm
        StreamMetric.SPEED -> 1_000.0 // mm/s
        StreamMetric.CADENCE -> 100.0
        StreamMetric.ALTITUDE -> 10.0 // dm (devices record 0.2 m)
        StreamMetric.HR, StreamMetric.POWER, StreamMetric.TEMPERATURE -> 1.0
    }

    fun encode(values: DoubleArray, scale: Double): ByteArray {
        val bytes = ByteArrayOutputStream(values.size * 2)
        GZIPOutputStream(bytes).use { out ->
            var previous = 0L
            for (v in values) {
                if (!v.isFinite()) {
                    out.write(0)
                    continue
                }
                val q = (v * scale).roundToLong()
                val delta = q - previous
                previous = q
                writeVarint(out, ((delta shl 1) xor (delta shr 63)) + 1)
            }
        }
        return bytes.toByteArray()
    }

    fun decode(data: ByteArray, scale: Double, count: Int): DoubleArray {
        val out = DoubleArray(count)
        GZIPInputStream(ByteArrayInputStream(data)).use { input ->
            var previous = 0L
            for (i in 0 until count) {
                val u = readVarint(input)
                if (u == 0L) {
                    out[i] = Double.NaN
                    continue
                }
                val zz = u - 1
                previous += (zz ushr 1) xor -(zz and 1)
                out[i] = previous / scale
            }
        }
        return out
    }

    private fun writeVarint(out: java.io.OutputStream, value: Long) {
        var v = value
        while (v and 0x7FL.inv() != 0L) {
            out.write(((v and 0x7F) or 0x80).toInt())
            v = v ushr 7
        }
        out.write(v.toInt())
    }

    private fun readVarint(input: InputStream): Long {
        var result = 0L
        var shift = 0
        while (true) {
            val b = input.read()
            if (b < 0) throw EOFException("Stream data ended early")
            result = result or ((b and 0x7F).toLong() shl shift)
            if (b and 0x80 == 0) return result
            shift += 7
        }
    }
}
