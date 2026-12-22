package io.fitplatform.shared.sky

import io.fitplatform.contracts.workout.StepIntent
import io.fitplatform.contracts.workout.StepTarget
import io.fitplatform.contracts.workout.WorkoutDefinition
import io.fitplatform.contracts.workout.WorkoutStep
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.SkyHills
import io.fitplatform.designsystem.SkyLine
import io.fitplatform.designsystem.smoothThrough
import io.fitplatform.shared.calendar.WorkoutWords
import io.fitplatform.shared.calendar.blocks
import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.sin

/** A stretch of a workout across a picture's width, 0 to 1. */
internal data class Stretch(val from: Float, val to: Float, val hard: Boolean)

/**
 * A workout as a trail: flat where it is easy, up and down a hill for each hard step. A step is hard when it asks for
 * more than the rest of the workout does; one steady run has none.
 */
internal fun stretches(definition: WorkoutDefinition): List<Stretch> {
    val steps = definition.blocks().flatten().filter { it.intent != StepIntent.REST || WorkoutWords.seconds(it.duration) > 0 }
    if (steps.isEmpty()) return emptyList()
    val active = steps.filter { it.intent == StepIntent.ACTIVE }
    val slowest = active.mapNotNull { (it.target as? StepTarget.Pace)?.secondsPerKm }.maxOrNull()
    val others = active.size < steps.size
    fun hard(s: WorkoutStep.Single): Boolean {
        if (s.intent != StepIntent.ACTIVE || steps.size == 1) return false
        return when (val t = s.target) {
            is StepTarget.HeartRateZone -> t.zone >= 3
            is StepTarget.Pace -> if (active.all { (it.target as? StepTarget.Pace)?.secondsPerKm == slowest }) others else t.secondsPerKm < slowest!! * 0.95
            else -> others
        }
    }
    val total = steps.sumOf { WorkoutWords.seconds(it.duration).toDouble() }.toFloat().coerceAtLeast(1f)
    // Twenty seconds of an hour would be a needle: a short step gets a little more than its share.
    val widths = steps.map { maxOf(WorkoutWords.seconds(it.duration).toFloat() / total, 0.022f) }
    val sum = widths.sum()
    var at = 0f
    return steps.mapIndexed { i, s ->
        val from = at
        at += widths[i] / sum
        Stretch(from, if (i == steps.lastIndex) 1f else at, hard(s))
    }
}

private const val FROM = 0.06f
private const val TO = 0.94f
private const val FLAT = 42f
private const val PEAK = 48f

/** How high a workout's trail is at [u] of the width, in dp over its flat. */
internal fun climb(parts: List<Stretch>, u: Float): Float {
    val s = parts.firstOrNull { u < it.to } ?: return 0f
    if (!s.hard || u < s.from) return 0f
    return PEAK * sin(PI.toFloat() * (u - s.from) / (s.to - s.from)).coerceAtLeast(0f).pow(0.8f)
}

/** The hills of a workout's page, and the lines along them: cream where it is easy, orange where it is hard. */
internal fun workoutHills(parts: List<Stretch>): Pair<SkyHills, List<SkyLine>> {
    val hills = SkyHills.behind({ x, w -> FLAT + climb(parts, (x / w - FROM) / (TO - FROM)) }, lift = 40f)
    val lines = buildList<SkyLine> {
        for (s in parts) {
            val from = FROM + s.from * (TO - FROM)
            val to = FROM + s.to * (TO - FROM)
            val color = if (s.hard) FitColors.Accent else FitColors.White
            val last = lastOrNull()
            // Neighbours of a kind are one line.
            if (last?.color == color) set(lastIndex, last.copy(to = to)) else add(SkyLine(color, from, to))
        }
    }
    return hills to lines
}

/** Where a runner on a workout's trail starts and stops. */
internal val WorkoutTrail = FROM to TO

/** The climbs of a run as hills: [heights] in metres along it. A flat run stays flat: ten metres are never made a mountain. */
internal fun climbHills(heights: List<Double?>): SkyHills? {
    val known = heights.filterNotNull()
    if (known.size < 2) return null
    val per = maxOf(1.0, known.size / MOST_POINTS)
    val even = generateSequence(0.0) { it + per }.takeWhile { it < known.size }.map { from ->
        known.subList(from.toInt(), maxOf(from.toInt() + 1, minOf((from + per).toInt(), known.size))).average().toFloat()
    }.toList().takeIf { it.size > 1 } ?: return null
    val low = even.min()
    val scale = minOf(0.9f, TALLEST / (even.max() - low).coerceAtLeast(0.1f))
    val points = even.map { 30f + (it - low) * scale }
    return SkyHills.behind({ x, w -> smoothThrough(points, x / w) }, lift = 62f)
}

private const val MOST_POINTS = 28.0
private const val TALLEST = 78f
