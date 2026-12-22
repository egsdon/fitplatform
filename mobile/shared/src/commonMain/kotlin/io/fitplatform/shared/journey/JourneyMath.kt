package io.fitplatform.shared.journey

import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.journey.JourneyDto
import io.fitplatform.contracts.api.journey.JourneyStopDto
import io.fitplatform.domain.ActivitySummary
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot

/** A town reached, and the run that got there. */
data class Postcard(val stop: JourneyStopDto, val run: ActivitySummary)

/** How far a journey has come: [run] metres, past the towns of [postcards], in the order they came. */
data class JourneyNow(val journey: JourneyDto, val run: Double, val postcards: List<Postcard>) {
    val arrived: Boolean get() = run >= journey.meters
    val share: Float get() = (run / journey.meters).coerceIn(0.0, 1.0).toFloat()
    val left: Double get() = (journey.meters - run).coerceAtLeast(0.0)
    val ahead: List<JourneyStopDto> get() = journey.stops.filter { it.meters > run }
}

object JourneyMath {
    /** Every run since it began counts, in the order they were run, with the distance they recorded. */
    fun now(journey: JourneyDto, activities: List<ActivitySummary>): JourneyNow {
        var at = 0.0
        val postcards = mutableListOf<Postcard>()
        activities.filter { it.sport == Sport.RUNNING && it.startAt >= journey.startsAt }.sortedBy { it.startAt }.forEach { run ->
            val before = at
            at += run.distanceM ?: 0.0
            journey.stops.filter { it.meters > before && it.meters <= at }.sortedBy { it.meters }.mapTo(postcards) { Postcard(it, run) }
        }
        return JourneyNow(journey, at, postcards)
    }

    /** The part of [road] behind you at [share] of the way; its last point is where you are. */
    fun gone(road: List<Pair<Double, Double>>, share: Float): List<Pair<Double, Double>> {
        if (road.size < 2) return road
        val lengths = road.zipWithNext { a, b -> hypot(b.first - a.first, (b.second - a.second) * cos((a.first + b.first) / 2 * PI / 180)) }
        var left = lengths.sum() * share.coerceIn(0f, 1f)
        val behind = mutableListOf(road.first())
        lengths.forEachIndexed { i, length ->
            val (a, b) = road[i] to road[i + 1]
            if (left >= length) {
                behind += b
                left -= length
            } else {
                val u = left / length
                behind += a.first + (b.first - a.first) * u to a.second + (b.second - a.second) * u
                return behind
            }
        }
        return behind
    }
}
