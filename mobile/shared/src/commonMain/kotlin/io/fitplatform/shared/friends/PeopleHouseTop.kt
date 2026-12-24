package io.fitplatform.shared.friends

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.fitplatform.contracts.api.friends.FriendsDto
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.SignState
import io.fitplatform.designsystem.SkyHills
import io.fitplatform.designsystem.StreetSign
import io.fitplatform.designsystem.TownColors
import io.fitplatform.designsystem.WeekWindows
import io.fitplatform.designsystem.headlineFor
import io.fitplatform.domain.ServerClock
import io.fitplatform.shared.calendar.TrainingFormat
import io.fitplatform.shared.progress.RecoveryFormat
import io.fitplatform.shared.rank.RankNow
import io.fitplatform.shared.rank.RankWords
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.duel_you
import io.fitplatform.shared.resources.friends_invite
import io.fitplatform.shared.resources.people_hidden
import io.fitplatform.shared.resources.people_not_yet
import io.fitplatform.shared.resources.people_ran
import io.fitplatform.shared.resources.people_roof
import io.fitplatform.shared.resources.people_roof_from
import io.fitplatform.shared.resources.people_to_let
import io.fitplatform.shared.resources.plus_unlock
import io.fitplatform.shared.resources.rank_points
import io.fitplatform.shared.resources.rank_yours
import io.fitplatform.shared.streets.colorOf
import io.fitplatform.shared.ui.SkyLineText
import io.fitplatform.shared.ui.SkyTop
import io.fitplatform.shared.ui.TestTags
import kotlinx.datetime.TimeZone
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.todayIn
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** You and your friends as one house: a floor each, a window a day, and on the roof the sign of your next rank. */
@Composable
internal fun PeopleHouseTop(friends: FriendsDto?, house: PeopleHouse?, rank: RankNow?, /** Ranks need Plus. */ locked: Boolean, onFriend: (String) -> Unit, onInvite: () -> Unit, onRank: () -> Unit) {
    if (friends == null || house == null) return SkyTop(room = 196.dp)
    val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    // Large text takes two lines a floor: the name with the points, and the windows under them.
    val two = scale > 1.3f
    val cell = 17.dp * scale.coerceAtMost(2f)
    val floor = if (two) 34.dp + 24.dp * scale else 46.dp * scale
    val letters = 34.dp * scale
    val sign = 26.dp + 35.dp * scale
    SkyTop(
        hills = remember(letters) { SkyHills.behind({ _, _ -> letters.value }, lift = letters.value) },
        room = letters + floor * house.floors.size + LEDGE + sign + 16.dp,
        ground = {
            Column(Modifier.align(Alignment.BottomCenter).widthIn(max = 560.dp).fillMaxWidth().padding(horizontal = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                RoofSign(rank, locked, onRank)
                Column(
                    Modifier.fillMaxWidth().testTag(TestTags.FRIENDS).drawBehind {
                        drawRect(TownColors.Wall)
                        val out = 5.dp.toPx()
                        drawRect(TownColors.Nobody, Offset(-out, 0f), Size(size.width + out * 2, LEDGE.toPx()))
                    }.padding(top = LEDGE),
                ) {
                    house.floors.forEachIndexed { i, f ->
                        val line = if (i == 0) Modifier else Modifier.drawBehind { drawLine(TownColors.Glass, Offset.Zero, Offset(size.width, 0f), 1.5.dp.toPx()) }
                        when (f) {
                            is Floor.Someone -> Home(f, two, cell, line.height(floor), onFriend)
                            Floor.ToLet -> ToLet(two, cell, line.height(floor), onInvite)
                        }
                    }
                }
                Letters(two, cell, Modifier.height(letters))
            }
        },
    ) {
        val title = houseTitle(friends).resolve()
        Text(title, Modifier.semantics { heading() }, style = headlineFor(title))
        if (!locked) rank?.next?.let { next ->
            val missing = next.from - rank.points
            SkyLineText(pluralStringResource(Res.plurals.people_roof, missing, RecoveryFormat.grouped(missing), RankWords.name(next).resolve()))
        }
    }
}

/** What you climb to stands on the roof, on two posts; cream while it isn't yours. */
@Composable
private fun RoofSign(rank: RankNow?, locked: Boolean, onRank: () -> Unit) {
    val next = rank?.next
    val name = next ?: rank?.rank ?: return
    if (locked) StreetSign(stringResource(Res.string.rank_yours), SignState.Theirs(FitColors.White), Modifier.testTag(TestTags.OPEN_RANK), why = stringResource(Res.string.plus_unlock), onClick = onRank)
    else StreetSign(
        RankWords.name(name).resolve(), if (next != null) SignState.Theirs(FitColors.White) else SignState.Yours, Modifier.testTag(TestTags.OPEN_RANK),
        why = next?.let { stringResource(Res.string.people_roof_from, RecoveryFormat.grouped(it.from)) }, onClick = onRank,
    )
    Spacer(
        Modifier.width(64.dp).height(10.dp).drawBehind {
            for (x in listOf(0f, size.width)) drawLine(TownColors.Nobody, Offset(x, 0f), Offset(x, size.height), 3.dp.toPx())
        },
    )
}

@Composable
private fun Home(f: Floor.Someone, two: Boolean, cell: Dp, modifier: Modifier, onFriend: (String) -> Unit) {
    val you = f.slot == null
    val name = if (you) stringResource(Res.string.duel_you) else f.name
    val color = if (you) FitColors.Accent else FitColors.White
    val points = RecoveryFormat.grouped(f.points)
    val days = f.days
    val ran = when {
        days == null -> stringResource(Res.string.people_hidden)
        days.isEmpty() -> stringResource(Res.string.people_not_yet)
        else -> stringResource(Res.string.people_ran, days.sorted().map { TrainingFormat.dayName(it).resolve() }.joinToString())
    }
    val text = listOf(name, pluralStringResource(Res.plurals.rank_points, f.points, points), ran).joinToString()
    FloorPlan(
        two,
        modifier.clearAndSetSemantics {
            contentDescription = text
            if (!you) { role = Role.Button; onClick { onFriend(f.id); true } }
        }.then(if (you) Modifier.drawBehind { drawRect(FitColors.White, alpha = 0.09f) } else Modifier.clickable { onFriend(f.id) }),
        name = { Text(name, it, style = MaterialTheme.typography.titleMedium, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        windows = { WeekWindows(f.days, colorOf(f.slot), cell) },
        points = { Text(points, it, style = MaterialTheme.typography.titleMedium, color = color, textAlign = TextAlign.End, maxLines = 1, softWrap = false) },
    )
}

@Composable
private fun ToLet(two: Boolean, cell: Dp, modifier: Modifier, onInvite: () -> Unit) {
    val invite = stringResource(Res.string.friends_invite)
    FloorPlan(
        two, modifier.clearAndSetSemantics { contentDescription = invite; role = Role.Button; onClick { onInvite(); true } }.clickable(onClick = onInvite),
        name = { Text(stringResource(Res.string.people_to_let), it, style = MaterialTheme.typography.titleMedium, color = TownColors.Lamp, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        windows = { WeekWindows(emptySet(), TownColors.Lamp, cell) },
        points = { Spacer(it) },
    )
}

/** Where a floor's name, windows and points stand, so those of all floors are in line. */
@Composable
private fun FloorPlan(two: Boolean, modifier: Modifier, name: @Composable (Modifier) -> Unit, windows: @Composable () -> Unit, points: @Composable (Modifier) -> Unit) =
    if (two) Column(modifier.fillMaxWidth().padding(horizontal = 14.dp), Arrangement.spacedBy(6.dp, Alignment.CenterVertically)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            name(Modifier.weight(1f))
            points(Modifier)
        }
        windows()
    } else Row(modifier.fillMaxWidth().padding(horizontal = 14.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        name(Modifier.weight(1f))
        windows()
        points(Modifier.width(POINTS))
    }

/** M T W T F S S under the windows, today in orange. Each floor says its days itself. */
@Composable
private fun Letters(two: Boolean, cell: Dp, modifier: Modifier) {
    val today = ServerClock.todayIn(TimeZone.currentSystemDefault()).dayOfWeek.isoDayNumber
    val letters: @Composable () -> Unit = {
        Row {
            for (day in 1..7) Text(
                TrainingFormat.shortDayName(day).resolve().take(1).uppercase(), Modifier.width(cell),
                style = MaterialTheme.typography.labelMedium, color = if (day == today) FitColors.Accent else FitColors.Muted, textAlign = TextAlign.Center, maxLines = 1, softWrap = false,
            )
        }
    }
    Box(modifier.clearAndSetSemantics { }) { FloorPlan(two, Modifier.padding(top = 6.dp), { Spacer(it) }, letters, { Spacer(it) }) }
}

private val LEDGE = 6.dp
private val POINTS = 48.dp
