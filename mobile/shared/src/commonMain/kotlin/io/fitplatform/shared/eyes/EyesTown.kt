package io.fitplatform.shared.eyes

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.designsystem.TownColors
import io.fitplatform.shared.activities.MapStyle
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan
import kotlin.random.Random

/** What stands around a runner: streets as wide as they are, a sky at dusk, and lamps along the way. All of it as the map takes it. */
internal object EyesTown {
    /** Metres from one lamp to the next. */
    const val EACH = 26.0

    /** The sky is made anew each time one has come this far. */
    const val SKY_EACH = 150.0
    private const val FIRST = 10.0
    private const val SIDE = 4.6
    private const val SKY_FAR = 900.0
    private const val ROWS = 52
    private const val SIDES = 26
    private const val ROW = 0.4

    /** Where the sun goes down. */
    private const val SUN = 245.0
    val Top = Color(0xFF1D1A35)
    val House = Color(0xFF3B3354)
    val Post = Color(0xFF6A5F86)
    val Light = Color(0xFFFFEBCB)
    private val Middle = Color(0xFF5B3357)
    private val Low = Color(0xFFE06A4A)
    private val Away = Color(0xFF6A3450)
    private val Hills = Color(0xFF3A2340)
    private val Sun = Color(0xFFFFD9A8)

    /** [metre]: metres for a dp at [EyesCamera.ZOOM]. */
    fun style(metre: Double): String {
        fun wide(m: Double) = """["interpolate",["exponential",2],["zoom"],10,${m / metre / 2048},23,${m / metre * 4}]"""
        fun road(id: String, kinds: String, color: String, m: Double, from: Int) =
            """{"id":"$id","type":"line","source":"map","source-layer":"streets","minzoom":$from,"filter":["in",["get","kind"],["literal",[$kinds]]],""" +
                """"layout":{"line-cap":"round","line-join":"round"},"paint":{"line-color":"$color","line-width":${wide(m)}}}"""
        val layers = listOf(
            """{"id":"ground","type":"background","paint":{"background-color":"#1A1728"}}""",
            """{"id":"wood","type":"fill","source":"map","source-layer":"land","filter":["in",["get","kind"],["literal",["forest","grass","grassland","meadow","park","garden","scrub","village_green","recreation_ground","golf_course"]]],"paint":{"fill-color":"#20232E","fill-antialias":false}}""",
            """{"id":"sea","type":"fill","source":"map","source-layer":"ocean","paint":{"fill-color":"#0F0D1A"}}""",
            """{"id":"water","type":"fill","source":"map","source-layer":"water_polygons","filter":["!=",["get","kind"],"glacier"],"paint":{"fill-color":"#0F0D1A"}}""",
            road("path", "\"path\",\"track\",\"footway\",\"cycleway\",\"steps\",\"bridleway\"", "#302B44", 2.2, 13),
            road("minor", "\"residential\",\"unclassified\",\"living_street\",\"pedestrian\",\"service\",\"busway\"", "#2C2740", 8.0, 11),
            road("main", "\"secondary\",\"tertiary\"", "#302A45", 11.0, 8),
            road("major", "\"motorway\",\"trunk\",\"primary\"", "#342E4A", 14.0, 5),
        )
        return """{"version":8,"light":{"anchor":"map","color":"#ffffff","intensity":0.3,"position":[1.2,$SUN,70]},""" +
            """"sources":{"map":{"type":"vector","tiles":["${MapStyle.server.trimEnd('/') + ApiPaths.MAP_STREETS}/{z}/{x}/{y}.pbf"],"minzoom":0,"maxzoom":14}},"layers":[${layers.joinToString(",")}]}"""
    }

    /** A ring of walls far away around someone [m] along the way: the evening, the sun half down, and hills. */
    fun sky(way: EyesWay, m: Double): String {
        val here = way.at(m)
        val parts = ArrayList<String>()
        fun wall(a: Double, b: Double, r: Double, low: Double, high: Double, color: Color) {
            fun corner(degrees: Double, r: Double) = way.moved(here, sin(degrees * PI / 180) * r, cos(degrees * PI / 180) * r)
            parts += shape(listOf(corner(a, r), corner(b, r), corner(b, r + 12), corner(a, r + 12)), """"c":"${color.bright()}","l":${low.toInt()},"h":${high.toInt()}""")
        }
        fun up(degrees: Double) = SKY_FAR * tan(degrees * PI / 180)
        for (s in 0 until SIDES) {
            val a = 360.0 * s / SIDES
            val b = 360.0 * (s + 1) / SIDES + 0.2
            val off = abs(((a + b) / 2 - SUN + 540) % 360 - 180) / 180
            val warm = lerp(Low, Away, (off * 0.75).toFloat())
            for (k in 0 until ROWS) {
                val u = k / (ROWS - 1f)
                wall(a, b, SKY_FAR, up(k * ROW), up((k + 1) * ROW), if (u < 0.45f) lerp(warm, Middle, u / 0.45f) else lerp(Middle, Top, (u - 0.45f) / 0.55f))
            }
            for (k in 0 until 3) {
                val from = a + (b - a) * k / 3
                val x = from * PI / 180
                wall(from, a + (b - a) * (k + 1) / 3 + 0.1, SKY_FAR - 40, 0.0, 26 + 12 * sin(3 * x) + 7 * sin(7 * x + 1), Hills)
            }
        }
        for (k in 0 until 10) {
            val half = 2.6 * sqrt(1 - (k / 10.0).pow(2))
            wall(SUN - half, SUN + half, SKY_FAR - 14, up(1.2 + k * 0.26), up(1.2 + (k + 1) * 0.26), Sun)
        }
        return collection(parts)
    }

    fun posts(way: EyesWay): String = collection(lamps(way) { at, m -> box(way, at, 0.09, 0.0, 4.6, m) })

    fun lights(way: EyesWay): String = collection(lamps(way) { at, m -> box(way, at, 0.26, 4.6, 5.1, m) })

    /** A street without the points that are only off by the metre its line is rounded to. */
    fun steady(street: List<Pair<Double, Double>>): List<Pair<Double, Double>> {
        if (street.size < 3) return street
        val perLng = PER_LAT * cos(street[0].first * PI / 180)
        val keep = BooleanArray(street.size).also { it[0] = true; it[street.lastIndex] = true }
        val parts = ArrayDeque(listOf(0 to street.lastIndex))
        while (parts.isNotEmpty()) {
            val (from, to) = parts.removeLast()
            val x = (street[to].second - street[from].second) * perLng
            val y = (street[to].first - street[from].first) * PER_LAT
            val long = hypot(x, y)
            fun off(i: Int): Double {
                val px = (street[i].second - street[from].second) * perLng
                val py = (street[i].first - street[from].first) * PER_LAT
                return if (long < ROUNDED) hypot(px, py) else abs(px * y - py * x) / long
            }
            val furthest = (from + 1 until to).maxByOrNull(::off) ?: continue
            if (off(furthest) <= ROUNDED) continue
            keep[furthest] = true
            parts += from to furthest
            parts += furthest to to
        }
        return street.filterIndexed { i, _ -> keep[i] }
    }

    /** What the lamps light on the ground. */
    fun pools(way: EyesWay): String =
        collection(lamps(way, SIDE - 1) { at, m -> """{"type":"Feature","properties":{"m":${m.toInt()}},"geometry":{"type":"Point","coordinates":${at.json()}}}""" })

    /** Left and right in turn. */
    private fun lamps(way: EyesWay, side: Double = SIDE, lamp: (Pair<Double, Double>, Double) -> String): List<String> =
        generateSequence(FIRST) { it + EACH }.takeWhile { it < way.meters }.mapIndexed { i, m -> lamp(way.beside(m, if (i % 2 == 0) -side else side), m) }.toList()

    private fun box(way: EyesWay, at: Pair<Double, Double>, half: Double, low: Double, high: Double, m: Double) =
        shape(listOf(-1 to -1, 1 to -1, 1 to 1, -1 to 1).map { (x, y) -> way.moved(at, x * half, y * half) }, """"m":${m.toInt()},"l":$low,"h":$high""")

    private fun shape(corners: List<Pair<Double, Double>>, properties: String) =
        """{"type":"Feature","properties":{$properties},"geometry":{"type":"Polygon","coordinates":[[${(corners + corners[0]).joinToString(",") { it.json() }}]]}}"""

    private fun collection(features: List<String>) = features.joinToString(",", """{"type":"FeatureCollection","features":[""", "]}")

    private fun Pair<Double, Double>.json() = "[${second.short()},${first.short()}]"

    /** To a centimetre. */
    private fun Double.short() = (this * 1e7).roundToLong() / 1e7

    /** The map's light darkens every wall a little. */
    private fun Color.bright(): String {
        fun up(part: Float) = (part * 1.22f).coerceAtMost(1f)
        return "#" + (Color(up(red), up(green), up(blue)).toArgb() and 0xFFFFFF).toString(16).padStart(6, '0')
    }

    /** The front of a house, [pixels] for a metre: windows, some of them lit. The map repeats it. */
    fun front(pixels: Double): ImageBitmap {
        val cell = (WINDOW * pixels).toFloat()
        val size = (cell * WINDOWS).toInt().coerceAtLeast(1)
        val image = ImageBitmap(size, size)
        val canvas = Canvas(image)
        val random = Random(4)
        canvas.drawRect(Rect(0f, 0f, size.toFloat(), size.toFloat()), Paint().apply { color = House })
        for (x in 0 until WINDOWS) for (y in 0 until WINDOWS) {
            val glass = when (random.nextInt(10)) {
                0, 1, 2 -> TownColors.Lamp
                3 -> Color(0xFFE9B37C)
                else -> Color(0xFF221D33)
            }
            val (left, top) = (x + 0.32f) * cell to (y + 0.24f) * cell
            canvas.drawRect(Rect(left, top, left + cell * 0.36f, top + cell * 0.5f), Paint().apply { color = glass })
        }
        return image
    }

    private const val WINDOW = 3.1
    private const val PER_LAT = 111_320.0
    private const val ROUNDED = 1.5
    private const val WINDOWS = 4
}
