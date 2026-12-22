package io.fitplatform.backend.journey

import io.fitplatform.contracts.api.journey.CityDto
import java.text.Normalizer
import java.util.Locale
import java.util.zip.GZIPInputStream
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import org.springframework.stereotype.Component

class City(val id: String, val name: String, val country: String, val lat: Double, val lng: Double, val people: Int, val capital: Boolean) {
    fun toDto() = CityDto(id, name, countryName(country), lat, lng)
}

internal fun countryName(code: String): String = Locale.of("", code).getDisplayCountry(Locale.ENGLISH)

/** Metres between two places, over the ground. */
internal fun metersBetween(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Double {
    val a = sin(Math.toRadians(lat2 - lat1) / 2).let { it * it } +
        cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(Math.toRadians(lng2 - lng1) / 2).let { it * it }
    return 2 * 6_371_000 * asin(sqrt(a).coerceAtMost(1.0))
}

/**
 * The world's places with 5000 people or more, largest first: GeoNames' cities5000 (geonames.org, CC BY 4.0), without
 * parts of cities and abandoned ones. Read from the file each time, which takes a moment, rather than kept in memory.
 */
@Component
class Cities {
    fun find(id: String): City? = read { all -> all.firstOrNull { it.first.id == id }?.first }

    /** Whose name starts with [text], in any spelling: "vlore" finds Vlorë. Largest first. */
    fun named(text: String, limit: Int): List<City> {
        val wanted = fold(text.trim())
        if (wanted.isEmpty()) return emptyList()
        return read { all -> all.filter { (c, other) -> fold(c.name).startsWith(wanted) || fold(other).startsWith(wanted) }.take(limit).map { it.first }.toList() }
    }

    fun nearest(lat: Double, lng: Double): City = read { all -> all.minBy { (c, _) -> metersBetween(lat, lng, c.lat, c.lng) }.first }

    /** The nearest capitals at least [beyond] metres away. */
    fun capitals(lat: Double, lng: Double, beyond: Double, limit: Int): List<City> = read { all ->
        all.filter { it.first.capital }.map { (c, _) -> c to metersBetween(lat, lng, c.lat, c.lng) }.filter { it.second > beyond }
            .sortedBy { it.second }.take(limit).map { it.first }.toList()
    }

    fun within(south: Double, west: Double, north: Double, east: Double): List<City> =
        read { all -> all.map { it.first }.filter { it.lat in south..north && it.lng in west..east }.toList() }

    private fun fold(s: String) = Normalizer.normalize(s, Normalizer.Form.NFD).replace(MARKS, "").lowercase()

    /** Each with its other spelling, or "". */
    private fun <T> read(use: (Sequence<Pair<City, String>>) -> T): T =
        GZIPInputStream(checkNotNull(javaClass.getResourceAsStream("/geo/cities.tsv.gz"))).bufferedReader().useLines { lines ->
            use(
                lines.map { l ->
                    val f = l.split('\t')
                    City(f[0], f[1], f[3], f[4].toDouble(), f[5].toDouble(), f[6].toInt(), f[7] == "1") to f[2]
                },
            )
        }

    private companion object {
        val MARKS = Regex("\\p{M}+")
    }
}
