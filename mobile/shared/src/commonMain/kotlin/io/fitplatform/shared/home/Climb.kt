package io.fitplatform.shared.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import io.fitplatform.contracts.api.friends.FriendsDto
import io.fitplatform.contracts.api.friends.LiveRunDto
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.SkyDot
import io.fitplatform.designsystem.SkyHills
import io.fitplatform.designsystem.SkyLine
import io.fitplatform.designsystem.TrailColor
import io.fitplatform.shared.rank.Rank
import io.fitplatform.shared.rank.RankNow
import io.fitplatform.shared.rank.RankWords
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.duel_you
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin
import org.jetbrains.compose.resources.stringResource

/** Someone on the hill, [at] of its width. [named] when there is room for the name. */
data class Climber(val id: String, val name: String, val at: Float, val you: Boolean = false, val next: Boolean = false, val live: Boolean = false, val named: Boolean = false)

/** What the climb is about. */
sealed interface ClimbGoal {
    /** Points to the friend just ahead of you. */
    data class Catch(val name: String, val points: Int) : ClimbGoal

    /** You are first, this far ahead of the second. */
    data class Lead(val points: Int) : ClimbGoal

    /** First together with [name]. */
    data class Level(val name: String) : ClimbGoal

    /** None of you has a point this week. */
    data object NewWeek : ClimbGoal

    data class ToRank(val rank: Rank, val points: Int) : ClimbGoal

    /** There is no higher rank. */
    data class Top(val rank: Rank) : ClimbGoal
}

/** The hill on Home: you and your friends by this week's points, or, without friends, you on the way to the next rank. */
data class Climb(val climbers: List<Climber>, val goal: ClimbGoal) {
    val you: Float get() = climbers.first { it.you }.at

    companion object {
        fun of(friends: FriendsDto): Climb? {
            val you = friends.runners.firstOrNull { it.you } ?: return null
            val others = friends.runners.filter { !it.you }
            if (others.isEmpty()) return null
            val next = others.filter { it.weekPoints > you.weekPoints }.minByOrNull { it.weekPoints }
            val best = others.maxBy { it.weekPoints }
            val goal = when {
                next != null -> ClimbGoal.Catch(next.name, next.weekPoints - you.weekPoints)
                you.weekPoints == 0 -> ClimbGoal.NewWeek
                best.weekPoints == you.weekPoints -> ClimbGoal.Level(best.name)
                else -> ClimbGoal.Lead(you.weekPoints - best.weekPoints)
            }
            // The ones that matter most: whom to catch, who is out running, who leads, and who is close behind.
            val live = friends.live.map { it.id }
            val shown = (listOfNotNull(next) + others.filter { it.id in live } + best + others.sortedBy { abs(it.weekPoints - you.weekPoints) }).distinctBy { it.id }.take(MOST)
            val most = maxOf(best.weekPoints, you.weekPoints).coerceAtLeast(1)
            val row = (shown + you).sortedWith(compareBy({ it.weekPoints }, { it.you }))
            val at = apart(row.map { FROM + (TO - FROM) * it.weekPoints / most })
            val named = mutableListOf(at[row.indexOf(you)])
            val names = (shown.filter { s -> at[row.indexOf(s)].let { x -> named.none { abs(it - x) < NAME }.also { free -> if (free) named += x } } }).map { it.id }
            return Climb(
                row.mapIndexed { i, f -> Climber(f.id, f.name, at[i], you = f.you, next = f.id == next?.id, live = f.id in live, named = f.you || f.id in names) },
                goal,
            )
        }

        fun of(rank: RankNow): Climb? {
            val next = rank.next
            val goal = if (next != null) ClimbGoal.ToRank(next, next.from - rank.points) else ClimbGoal.Top(rank.rank ?: return null)
            return Climb(listOf(Climber("", "", FROM + (TO - FROM) * (if (next == null) 1f else rank.share), you = true, named = true)), goal)
        }

        /** Dots never lie on each other: the picture keeps the order, the numbers are written elsewhere. */
        private fun apart(at: List<Float>): List<Float> {
            val out = at.toMutableList()
            for (i in 1 until out.size) out[i] = maxOf(out[i], out[i - 1] + DOT)
            if (out.last() > TO) {
                out[out.lastIndex] = TO
                for (i in out.lastIndex - 1 downTo 0) out[i] = minOf(out[i], out[i + 1] - DOT)
            }
            return out
        }

        private const val FROM = 0.1f
        private const val TO = 0.78f
        private const val DOT = 0.075f
        private const val NAME = 0.16f
        private const val MOST = 5
    }
}

/** Where the flag stands: the top. */
private const val FLAG = 0.91f

/** Free under the words, for the hill with its names and flag. */
internal val ClimbRoom = 206.dp

private fun height(t: Float): Float = 36f + 108f * t + 9f * sin(t * 7.6f)

internal val ClimbHills = SkyHills.behind({ x, w -> height(x / w) }, lift = 78f)

/** Your way so far solid, the rest still dotted. */
internal fun Climb?.lines(): List<SkyLine> = listOfNotNull(SkyLine(TrailColor, dotted = true), this?.let { SkyLine(FitColors.Accent, to = it.you) })

internal fun Climb?.dots(): List<SkyDot> = this?.climbers.orEmpty().sortedBy { it.you }.map { c ->
    when {
        c.you -> SkyDot(c.at, 10.dp, FitColors.Accent, ends = true)
        c.live -> SkyDot(c.at, 8.dp, FitColors.Done, pulse = true, ends = false)
        c.next -> SkyDot(c.at, 8.dp, FitColors.White)
        else -> SkyDot(c.at, 6.dp, FitColors.Muted)
    }
}

/** The names over the dots, and the flag at the top, with the next rank's name when that is what you climb to. */
@Composable
internal fun BoxScope.ClimbNames(climb: Climb, cheer: LiveRunDto?, onCheer: (LiveRunDto) -> Unit) {
    val top = when (val g = climb.goal) {
        is ClimbGoal.ToRank -> RankWords.name(g.rank)
        is ClimbGoal.Top -> RankWords.name(g.rank)
        else -> null
    }
    val named = climb.climbers.filter { it.named }
    val runner = cheer?.let { c -> climb.climbers.firstOrNull { it.id == c.id } }
    Layout(
        modifier = Modifier.matchParentSize().drawBehind {
            val x = FLAG * size.width
            val foot = size.height - height(FLAG).dp.toPx()
            val tip = foot - 34.dp.toPx()
            drawLine(FitColors.Accent, Offset(x, foot), Offset(x, tip), 2.dp.toPx(), StrokeCap.Round)
            drawPath(
                Path().apply {
                    moveTo(x, tip)
                    lineTo(x + 20.dp.toPx(), tip + 8.dp.toPx())
                    lineTo(x, tip + 16.dp.toPx())
                    close()
                },
                FitColors.Accent,
            )
        },
        content = {
            named.forEach { c ->
                Name(
                    if (c.you) stringResource(Res.string.duel_you) else c.name,
                    when {
                        c.you -> FitColors.Accent
                        c.live -> FitColors.Done
                        c.next -> FitColors.White
                        else -> FitColors.Night
                    },
                )
            }
            if (top != null) Name(top.resolve(), FitColors.White)
            // Over whoever is out running. The line under the title says and does the same for a screen reader.
            if (runner != null) Box(Modifier.size(64.dp).clearAndSetSemantics {}.clickable(interactionSource = null, indication = null) { onCheer(cheer) })
        },
    ) { measurables, constraints ->
        val placed = measurables.map { it.measure(Constraints()) }
        val w = constraints.maxWidth
        val h = constraints.maxHeight
        layout(w, h) {
            val names = if (runner == null) placed else placed.dropLast(1)
            if (runner != null) placed.last().let { it.place((runner.at * w - it.width / 2f).roundToInt(), h - (height(runner.at) + 12f).dp.roundToPx() - it.height / 2) }
            names.forEachIndexed { i, p ->
                val c = named.getOrNull(i)
                val at = c?.at ?: FLAG
                val over = if (c == null) 40.dp else 16.dp
                val edge = 12.dp.roundToPx()
                p.place((at * w - p.width / 2f).roundToInt().coerceIn(edge, maxOf(edge, w - edge - p.width)), h - (height(at).dp + over).roundToPx() - p.height)
            }
        }
    }
}

@Composable
private fun Name(text: String, color: Color) = Box {
    Text(text, Modifier.widthIn(max = 88.dp), style = MaterialTheme.typography.titleSmall, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
}
