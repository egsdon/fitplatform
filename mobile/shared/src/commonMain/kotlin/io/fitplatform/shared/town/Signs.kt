package io.fitplatform.shared.town

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import io.fitplatform.contracts.api.streets.LooseStreetDto
import kotlin.math.roundToInt

/** Which signs hang over the town, and where. */
internal object Signs {
    /**
     * At most three of [loose], which has the soonest first. That one always comes first, or one the loop [saves] that is
     * as urgent; then the others it saves. The last ones are left out when they are too far apart to show.
     */
    fun pick(loose: List<LooseStreetDto>, saves: List<String>): List<LooseStreetDto> {
        val soonest = loose.firstOrNull() ?: return emptyList()
        val saved = saves.toSet().let { names -> loose.filter { it.name in names } }
        val first = saved.firstOrNull { it.daysLeft == soonest.daysLeft && (it.threat == null) == (soonest.threat == null) } ?: soonest
        return (listOf(first) + saved + loose).distinct().take(MOST)
    }

    /**
     * Where signs of these [sizes] hang, each a [stem] above the middle of its spot: over one that is there already, or
     * null when there is no room for it or its spot is outside the picture.
     */
    fun place(sizes: List<IntSize>, spots: List<Offset?>, room: IntSize, stem: Int, gap: Int = 4): List<IntOffset?> {
        val taken = ArrayList<IntRect>()
        return sizes.mapIndexed { i, size ->
            val spot = spots[i]?.takeIf { it.x >= 0 && it.y >= 0 && it.x <= room.width && it.y <= room.height } ?: return@mapIndexed null
            val x = (spot.x.roundToInt() - size.width / 2).coerceIn(0, (room.width - size.width).coerceAtLeast(0))
            var y = spot.y.roundToInt() - stem - size.height
            while (y >= 0) {
                val at = IntRect(IntOffset(x, y), size)
                val under = taken.firstOrNull { it.overlaps(at) }
                if (under == null) {
                    taken += at
                    return@mapIndexed at.topLeft
                }
                y = under.top - size.height - gap
            }
            null
        }
    }

    private const val MOST = 3
}
