package io.fitplatform.shared.rank

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.fitplatform.contracts.api.friends.FriendDto
import io.fitplatform.contracts.api.rank.TownRankDto
import io.fitplatform.designsystem.EmptyState
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitIcons
import io.fitplatform.designsystem.FitPage
import io.fitplatform.designsystem.FitPrimaryButton
import io.fitplatform.designsystem.FitRow
import io.fitplatform.designsystem.FitSegments
import io.fitplatform.designsystem.RowsCard
import io.fitplatform.designsystem.SmallNote
import io.fitplatform.designsystem.part
import io.fitplatform.shared.UiText
import io.fitplatform.shared.friends.FriendsViewModel
import io.fitplatform.shared.friends.PersonAvatar
import io.fitplatform.shared.plus.PlusBook
import io.fitplatform.shared.progress.RecoveryFormat
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.board_month
import io.fitplatform.shared.resources.board_title
import io.fitplatform.shared.resources.board_week
import io.fitplatform.shared.resources.friends_invite
import io.fitplatform.shared.resources.friends_none_text
import io.fitplatform.shared.resources.friends_none_title
import io.fitplatform.shared.resources.friends_title
import io.fitplatform.shared.ui.BackButton
import io.fitplatform.shared.ui.SkyTitle
import io.fitplatform.shared.ui.SkyTop
import io.fitplatform.shared.ui.TestTags
import io.fitplatform.shared.ui.loadingPart
import io.fitplatform.shared.ui.messagePart
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

/** One runner on a board. [rank]: null while ranks are locked. */
internal data class BoardRow(val id: String, val name: String, val points: Int, val you: Boolean, val place: Int, val rank: UiText?, val photo: String? = null)

/** Your friends this week. */
internal fun friendRows(friends: List<FriendDto>, locked: Boolean): List<BoardRow> = friends.map { r ->
    BoardRow(r.id, r.name, r.weekPoints, r.you, 1 + friends.count { it.weekPoints > r.weekPoints }, RankWords.name(RankMath.at(r.held)).takeIf { !locked }, r.photo)
}

/** The runners in your town. It shows strangers a name and points, nothing else: only your friends have their pictures. */
internal fun townRows(town: TownRankDto, mine: Int, held: Int, friends: List<FriendDto>): List<BoardRow> = TownRankMath.places(town, mine, held).map {
    BoardRow(it.runner.id, it.runner.name, it.runner.points, it.runner.you, it.place, RankWords.name(RankMath.at(it.runner.held)), friends.firstOrNull { f -> f.id == it.runner.id }?.photo)
}

/** Your friends this week, or the runners in your town: the first three on steps, the others below. */
@Composable
fun LeaderboardScreen(onBack: () -> Unit, onOpenPerson: (String) -> Unit, onOpenFriends: () -> Unit) {
    val friends = koinViewModel<FriendsViewModel>()
    val f by friends.state.collectAsStateWithLifecycle()
    val towns = koinViewModel<TownRankViewModel>()
    val town by towns.state.collectAsStateWithLifecycle()
    val ranks = koinViewModel<RankViewModel>()
    val now by ranks.now.collectAsStateWithLifecycle()
    var inTown by rememberSaveable { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        friends.refresh()
        towns.look()
        onPauseOrDispose { }
    }
    val locked by koinInject<PlusBook>().locked.collectAsStateWithLifecycle()
    val name = town.rank?.town
    FitPage(
        sky = true,
        top = { SkyTop { SkyTitle(stringResource(Res.string.board_title)) } },
        bar = { BackButton(onBack) },
    ) {
        f.error?.let { messagePart(UiText.Plain(it), true, friends::dismissError) }
        // Without a run outside there is no town to be ranked in.
        if (name != null) part(key = "which") {
            FitSegments(
                listOf(false to stringResource(Res.string.friends_title), true to name), inTown, { inTown = it }, Modifier.fillMaxWidth().padding(bottom = 18.dp), container = FitColors.Raised,
                tag = { TestTags.BOARD + if (it) "town" else "friends" },
            )
        }
        if (inTown && name != null) {
            val t = town.rank
            if (t?.joined == true) board(townRows(t, now?.points ?: 0, now?.held ?: 0, f.friends?.runners.orEmpty()), Res.string.board_month, onOpenPerson)
            part(key = "town", top = 18.dp) { TownRankPart(town, towns::join) }
        } else {
            val runners = f.friends?.runners
            when {
                runners == null -> if (f.looking) loadingPart()
                runners.size < 2 -> {
                    part(key = "alone") { EmptyState(FitIcons.Medal, stringResource(Res.string.friends_none_title), stringResource(Res.string.friends_none_text)) }
                    part(key = "invite", top = 10.dp) { FitPrimaryButton(stringResource(Res.string.friends_invite), onOpenFriends, Modifier.fillMaxWidth()) }
                }
                else -> board(friendRows(runners, locked), Res.string.board_week, onOpenPerson)
            }
        }
    }
}

private fun LazyListScope.board(rows: List<BoardRow>, when_: StringResource, onOpen: (String) -> Unit) {
    val steps = if (rows.size >= PODIUM) rows.take(PODIUM) else emptyList()
    if (steps.isNotEmpty()) part(key = "podium") { Podium(steps, onOpen) }
    val rest = rows.drop(steps.size)
    if (rest.isNotEmpty()) part(key = "rows", top = 18.dp) { RowsCard(rest.map { r -> @Composable { Runner(r, onOpen) } }, Modifier.testTag(TestTags.BOARD)) }
    part(key = "when", top = 10.dp) { SmallNote(stringResource(when_), Modifier.fillMaxWidth(), align = TextAlign.Center) }
}

private const val PODIUM = 3

@Composable
private fun Runner(r: BoardRow, onOpen: (String) -> Unit) = Row(Modifier.semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
    Text("${r.place}", Modifier.widthIn(min = 22.dp), style = MaterialTheme.typography.titleMedium, color = FitColors.Muted)
    PersonAvatar(r.id, r.name, r.photo, 40.dp, you = r.you)
    FitRow(
        r.name, Modifier.weight(1f), remark = r.rank?.resolve(), value = RecoveryFormat.grouped(r.points), titleColor = if (r.you) FitColors.Accent else FitColors.White,
        onClick = if (r.you || r.id.isEmpty()) null else ({ onOpen(r.id) }),
    )
}

/** Second, first, third, as on the day. */
@Composable
private fun Podium(three: List<BoardRow>, onOpen: (String) -> Unit) = Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    listOf(1, 0, 2).forEach { i ->
        val r = three[i]
        val open = if (r.you || r.id.isEmpty()) Modifier.semantics(mergeDescendants = true) {} else Modifier.clickable(role = Role.Button) { onOpen(r.id) }
        Column(Modifier.weight(1f).then(open), horizontalAlignment = Alignment.CenterHorizontally) {
            PersonAvatar(r.id, r.name, r.photo, if (i == 0) 76.dp else 60.dp, you = r.you)
            Text(r.name.substringBefore(' '), Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleMedium, color = if (r.you) FitColors.Accent else FitColors.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(RecoveryFormat.grouped(r.points), Modifier.padding(bottom = 8.dp), style = MaterialTheme.typography.bodyMedium, color = FitColors.Muted)
            Box(
                Modifier.fillMaxWidth().height(listOf(96, 68, 48)[i].dp).background(if (r.place == 1) FitColors.Accent else FitColors.Raised, RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp)),
                contentAlignment = Alignment.Center,
            ) { Text("${r.place}", style = MaterialTheme.typography.headlineMedium, color = if (r.place == 1) FitColors.Ground else FitColors.White) }
        }
    }
}
