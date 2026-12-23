package io.fitplatform.shared.film

import io.fitplatform.shared.activities.RouteGeometry
import io.fitplatform.shared.record.Tracker

/** Where a run starts and ends is often home: a picture for others leaves it out. */
internal object WayEnds {
    const val METERS = 400.0

    /** From where it is first this far from its start, to where it last is from its end; null when it never is. */
    fun shown(points: List<Pair<Double, Double>?>): IntRange? {
        val start = points.firstOrNull { it != null } ?: return null
        val end = points.last { it != null }!!
        fun away(p: Pair<Double, Double>?, from: Pair<Double, Double>) = p != null && Tracker.meters(from.first, from.second, p.first, p.second) >= METERS
        val first = points.indexOfFirst { away(it, start) }
        val last = points.indexOfLast { away(it, end) }
        return if (first < 0 || last <= first) null else first..last
    }

    fun cut(route: RouteGeometry): RouteGeometry? {
        // A null between two stretches, as they came.
        val points = route.segments.flatMapIndexed { i, s -> if (i == 0) s else listOf(null) + s }
        return shown(points)?.let { RouteGeometry.of(points.slice(it)) }
    }
}
