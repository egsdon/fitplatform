package io.fitplatform.backend.weather

import java.nio.ByteBuffer
import kotlin.math.pow

/**
 * Reads one field of the American weather model from its GRIB2 message: the world from 90° north and 0° east, row by row.
 * Only the one packing that model uses (template 5.3: groups of differences of the second order).
 */
internal object Grib {
    class Field(val columns: Int, val rows: Int, val values: FloatArray)

    fun read(message: ByteArray): Field {
        val b = ByteBuffer.wrap(message)
        require(message.size > 16 && b.getInt(0) == GRIB && message[7].toInt() == 2) { "Not a GRIB2 message" }
        var at = 16
        var columns = 0
        var rows = 0
        var packing = -1
        while (at + 5 <= message.size && b.getInt(at) != END) {
            val length = b.getInt(at)
            require(length >= 5 && at + length <= message.size) { "A part is cut off" }
            when (message[at + 4].toInt()) {
                3 -> {
                    require(b.getShort(at + 12).toInt() == 0 && message[at + 71].toInt() == 0) { "Another grid" }
                    columns = b.getInt(at + 30)
                    rows = b.getInt(at + 34)
                }
                5 -> {
                    require(b.getShort(at + 9).toInt() == 3 && message[at + 47].toInt() == 2 && message[at + 22].toInt() == 0) { "Another packing" }
                    packing = at
                }
                6 -> require(message[at + 5].toInt() and 0xFF == 255) { "Places are left out" }
                7 -> {
                    require(packing >= 0 && columns in 1..MOST && rows in 1..MOST) { "The data comes before what it is" }
                    return Field(columns, rows, unpack(b, packing, at + 5, at + length, columns * rows))
                }
            }
            at += length
        }
        error("No data in the message")
    }

    private fun unpack(b: ByteBuffer, p: Int, data: Int, end: Int, count: Int): FloatArray {
        val base = b.getFloat(p + 11).toDouble()
        val scale = 2.0.pow(signed(b, p + 15, 2))
        val tens = 10.0.pow(-signed(b, p + 17, 2))
        val groups = b.getInt(p + 31)
        require(b.getInt(p + 5) == count && groups in 1..count) { "The counts don't fit" }
        val octets = b.get(p + 48).toInt()
        val first = signed(b, data, octets)
        val second = signed(b, data + octets, octets)
        val least = signed(b, data + 2 * octets, octets)

        val bits = Bits(b, data + 3 * octets, end)
        val from = bits.all(groups, b.get(p + 19).toInt() and 0xFF)
        val widths = bits.all(groups, b.get(p + 36).toInt() and 0xFF)
        val lengths = bits.all(groups, b.get(p + 46).toInt() and 0xFF)
        val widthBase = b.get(p + 35).toInt() and 0xFF
        val lengthBase = b.getInt(p + 37)
        val lengthStep = b.get(p + 41).toInt() and 0xFF

        val out = FloatArray(count)
        var i = 0
        var before = 0L
        var last = 0L
        for (g in 0 until groups) {
            val width = widths[g] + widthBase
            val length = if (g == groups - 1) b.getInt(p + 42) else lengths[g] * lengthStep + lengthBase
            require(width <= 31 && length >= 0 && i + length <= count) { "A group is too long" }
            repeat(length) {
                val packed = from[g] + bits.next(width).toLong()
                val value = when (i) {
                    0 -> first.toLong()
                    1 -> second.toLong()
                    else -> packed + least + 2 * last - before
                }
                before = last
                last = value
                out[i++] = ((base + value * scale) * tens).toFloat()
            }
        }
        require(i == count) { "Values are missing" }
        return out
    }

    /** GRIB's negative numbers have their first bit set, and are otherwise as the positive ones. */
    private fun signed(b: ByteBuffer, at: Int, octets: Int): Int {
        var n = 0L
        for (k in 0 until octets) n = n shl 8 or (b.get(at + k).toLong() and 0xFF)
        val sign = 1L shl (8 * octets - 1)
        return (if (n and sign != 0L) -(n and sign.inv()) else n).toInt()
    }

    private class Bits(private val b: ByteBuffer, start: Int, private val end: Int) {
        private var at = start
        private var held = 0L
        private var many = 0

        fun next(width: Int): Int {
            if (width == 0) return 0
            while (many < width) {
                require(at < end) { "The data is cut off" }
                held = held shl 8 or (b.get(at++).toLong() and 0xFF)
                many += 8
            }
            many -= width
            return (held ushr many and (1L shl width) - 1).toInt()
        }

        /** [count] numbers, after which the next ones start at a whole octet. */
        fun all(count: Int, width: Int): IntArray = IntArray(count) { next(width) }.also { many = 0 }
    }

    private const val GRIB = 0x47524942
    private const val END = 0x37373737
    private const val MOST = 10_000
}
