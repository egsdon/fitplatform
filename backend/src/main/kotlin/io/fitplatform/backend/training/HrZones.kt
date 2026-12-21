package io.fitplatform.backend.training

/**
 * The heart rate zones the watch uses, as Garmin sent them: each zone's lowest beats per minute, zone 1 to 5, and the
 * maximum heart rate above zone 5. With them, "zone 2" in a workout means what the watch means by it. Without them,
 * zones are this app's own: zone z is 40 + 10z to 50 + 10z % of the maximum heart rate.
 */
class HrZones(val floors: List<Int>, val maxHr: Int?) {
    init {
        require(floors.size == 5 && floors.zipWithNext().all { (a, b) -> b > a }) { "Five zones, each above the one before" }
    }

    /** Zone [zone]'s lowest beats per minute. */
    fun low(zone: Int): Int = floors[zone.coerceIn(1, 5) - 1]

    /** Where zone [zone] ends: the next zone's lowest, or the maximum for zone 5 (null without one). */
    fun high(zone: Int): Int? = zone.coerceIn(1, 5).let { if (it < 5) floors[it] else maxHr }

    /** What decides them, e.g. for a content hash. */
    override fun toString(): String = "${floors.joinToString(",")}/${maxHr ?: ""}"
}
