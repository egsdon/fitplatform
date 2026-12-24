package io.fitplatform.shared.town

import androidx.compose.ui.geometry.Offset

/** The town's streets as they lie on a tilted picture, in dp: only what is in view. */
internal class TownDrawing(
    val mine: List<List<Offset>>,
    val often: List<List<Offset>>,
    val loose: List<List<Offset>>,
    val others: List<Theirs>,
    /** Every street, for the ground to look like a town while there is no map. */
    val all: List<List<Offset>>,
) {
    /** What one other runner holds. [spot]: where their name goes, on a street of theirs. */
    class Theirs(val name: String, val slot: Int, val lines: List<List<Offset>>, val spot: Offset?)

    companion object {
        fun of(shape: TownShape, frame: TiltedFrame) = TownDrawing(
            mine = onScreen(shape.mine, frame),
            often = onScreen(shape.often, frame),
            loose = onScreen(shape.loose, frame),
            others = shape.others.mapNotNull { o -> onScreen(o.lines, frame).takeIf { it.isNotEmpty() }?.let { Theirs(o.name, o.slot, it, middle(it, frame)) } },
            all = onScreen(shape.all, frame),
        )

        /** The parts of [lines] that can be seen; one that passes behind the camera ends there. */
        fun onScreen(lines: List<StreetLine>, frame: TiltedFrame): List<List<Offset>> {
            val width = frame.size.width.value
            val height = frame.size.height.value
            val out = ArrayList<List<Offset>>()
            for (line in lines) {
                var part = ArrayList<Offset>(line.size)
                fun end() {
                    if (part.size > 1 && part.zipWithNext().any { (a, b) -> seen(a, b, width, height) }) out += part
                    part = ArrayList()
                }
                for (point in line) frame.at(point)?.let { part += it } ?: end()
                end()
            }
            return out
        }

        /** Whether anything between the two may be in the picture: not when both are beyond the same edge. */
        private fun seen(a: Offset, b: Offset, width: Float, height: Float) =
            !(a.x < 0 && b.x < 0) && !(a.y < 0 && b.y < 0) && !(a.x > width && b.x > width) && !(a.y > height && b.y > height)

        private fun middle(lines: List<List<Offset>>, frame: TiltedFrame): Offset? {
            val points = lines.flatten().filter { it.x >= 0 && it.y >= 0 && it.x <= frame.size.width.value && it.y <= frame.size.height.value }
            if (points.isEmpty()) return null
            val at = Offset(points.sumOf { it.x.toDouble() }.toFloat() / points.size, points.sumOf { it.y.toDouble() }.toFloat() / points.size)
            return points.minBy { (it - at).getDistanceSquared() }
        }
    }
}
