package io.fitplatform.shared.friends

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.fitplatform.contracts.api.friends.FollowState
import io.fitplatform.contracts.api.friends.PersonDto
import io.fitplatform.designsystem.FitCard
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitIcons
import io.fitplatform.designsystem.FitPage
import io.fitplatform.designsystem.FitPrimaryButton
import io.fitplatform.designsystem.FitSecondaryButton
import io.fitplatform.designsystem.FitSheet
import io.fitplatform.designsystem.FitTextButton
import io.fitplatform.designsystem.RoundButton
import io.fitplatform.designsystem.SectionTitle
import io.fitplatform.designsystem.SmallNote
import io.fitplatform.designsystem.part
import io.fitplatform.domain.ServerClock
import io.fitplatform.shared.UiText
import io.fitplatform.shared.activities.ActivityFormat
import io.fitplatform.shared.calendar.ConfirmDialog
import io.fitplatform.shared.plus.PlusBook
import io.fitplatform.shared.progress.RecoveryFormat
import io.fitplatform.shared.rank.RankBadge
import io.fitplatform.shared.rank.RankMath
import io.fitplatform.shared.rank.RankWords
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.people_follow
import io.fitplatform.shared.resources.people_follow_back
import io.fitplatform.shared.resources.people_followers
import io.fitplatform.shared.resources.people_following
import io.fitplatform.shared.resources.people_follows_you
import io.fitplatform.shared.resources.people_friends
import io.fitplatform.shared.resources.people_more
import io.fitplatform.shared.resources.people_no
import io.fitplatform.shared.resources.people_take_back
import io.fitplatform.shared.resources.people_yes
import io.fitplatform.shared.resources.person_asks
import io.fitplatform.shared.resources.person_closed
import io.fitplatform.shared.resources.person_no_new
import io.fitplatform.shared.resources.person_no_runs
import io.fitplatform.shared.resources.person_remove
import io.fitplatform.shared.resources.person_runs
import io.fitplatform.shared.resources.person_unfollow
import io.fitplatform.shared.resources.person_unfollow_text
import io.fitplatform.shared.resources.person_unfollow_title
import io.fitplatform.shared.resources.rank_points
import io.fitplatform.shared.resources.safety_open
import io.fitplatform.shared.safety.Other
import io.fitplatform.shared.safety.SafetySheet
import io.fitplatform.shared.ui.BackButton
import io.fitplatform.shared.ui.SkyTop
import io.fitplatform.shared.ui.TestTags
import io.fitplatform.shared.ui.loadingPart
import io.fitplatform.shared.ui.messagePart
import kotlinx.datetime.TimeZone
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/** Someone's page: who they are, their rank, and the runs they let you see. */
@Composable
fun PersonScreen(id: String, onBack: () -> Unit, onOpenList: (followers: Boolean) -> Unit, onRecord: () -> Unit) {
    val vm = koinViewModel<PersonViewModel> { parametersOf(id) }
    val s by vm.state.collectAsStateWithLifecycle()
    val friends = koinViewModel<FriendsViewModel>()
    val f by friends.state.collectAsStateWithLifecycle()
    var talk by rememberSaveable { mutableStateOf<String?>(null) }
    var more by remember { mutableStateOf(false) }
    var leaving by remember { mutableStateOf(false) }
    var other by remember { mutableStateOf<Other?>(null) }
    LifecycleResumeEffect(Unit) {
        vm.refresh()
        onPauseOrDispose { }
    }
    // A cheer or a few words changed something here too.
    LaunchedEffect(f.friends) { if (f.friends != null) vm.refresh() }
    LaunchedEffect(f.raceReady) {
        if (f.raceReady) {
            friends.raceSeen()
            onRecord()
        }
    }
    val locked by koinInject<PlusBook>().locked.collectAsStateWithLifecycle()
    val page = s.page
    val zone = remember { TimeZone.currentSystemDefault() }
    val now = ServerClock.now()
    FitPage(
        sky = true,
        top = {
            SkyTop(room = 150.dp, ground = { if (page != null) PersonAvatar(page.person.id, page.person.name, page.person.photo, 104.dp, Modifier.align(Alignment.BottomCenter).border(5.dp, FitColors.Ground, CircleShape), you = page.person.you) })
        },
        bar = {
            BackButton(onBack)
            Spacer(Modifier.weight(1f))
            if (page != null && !page.person.you) RoundButton(FitIcons.More, stringResource(Res.string.people_more), { more = true }, Modifier.testTag(TestTags.PERSON_MORE))
        },
        refreshing = s.busy && page != null, onRefresh = vm::refresh,
    ) {
        s.error?.let { messagePart(UiText.Plain(it), true, vm::dismissError) }
        f.error?.let { messagePart(UiText.Plain(it), true, friends::dismissError, key = "friends") }
        if (page == null) {
            if (s.busy) loadingPart()
            return@FitPage
        }
        part(key = "who") {
            Text(page.person.name, Modifier.fillMaxWidth().testTag(TestTags.SCREEN_TITLE).semantics { heading() }, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
            page.person.username?.let { Text("@$it", Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodyLarge, color = FitColors.Muted, textAlign = TextAlign.Center) }
            if (page.person.followsYou) {
                Text(
                    stringResource(if (page.person.follow == FollowState.FOLLOWING) Res.string.people_friends else Res.string.people_follows_you),
                    Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodyMedium, color = FitColors.Muted, textAlign = TextAlign.Center,
                )
            }
            Counts(page, Modifier.padding(top = 14.dp), onOpenList)
        }
        if (!page.person.you) part(key = "follow", top = 16.dp) { Follow(page, s.busy, vm, onLeave = { leaving = true }) }
        // Ranks need Plus; the points are on the leaderboard.
        page.points?.takeIf { !locked }?.let { points ->
            part(key = "rank", top = 16.dp) {
                val rank = RankMath.at(page.held ?: points)
                FitCard {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        RankBadge(rank?.tier, rank?.division, size = 56.dp)
                        Column {
                            Text(RankWords.name(rank).resolve(), style = MaterialTheme.typography.titleLarge)
                            Text(pluralStringResource(Res.plurals.rank_points, points, RecoveryFormat.grouped(points)), style = MaterialTheme.typography.bodyMedium, color = FitColors.Muted)
                        }
                    }
                }
            }
        }
        when {
            page.runs.isNotEmpty() -> {
                part(key = "runs", top = 26.dp) { SectionTitle(stringResource(Res.string.person_runs)) }
                page.runs.forEach { r ->
                    part(key = r.id, like = "run") {
                        Column(Modifier.padding(bottom = 14.dp)) {
                            FriendRunCard(
                                r, s.units, ActivityFormat.feedTime(r.startAt, r.utcOffsetS, zone, now), f.busy,
                                onCheer = { friends.cheer(r) }, onSay = { talk = r.id }, onRace = { friends.race(r) },
                            )
                        }
                    }
                }
            }
            !page.person.you -> part(key = "none", top = 26.dp) {
                SmallNote(
                    if (page.open) stringResource(Res.string.person_no_runs) else stringResource(Res.string.person_closed, page.person.name),
                    Modifier.fillMaxWidth(), align = TextAlign.Center,
                )
            }
        }
    }
    talk?.let { run ->
        val r = page?.runs?.firstOrNull { it.id == run }
        if (r != null) CommentsSheet(run, r.name, r.comments, own = false, f, friends) { talk = null }
    }
    if (more && page != null) {
        FitSheet(page.person.name, onDismiss = { more = false }) {
            if (page.person.followsYou) FitSecondaryButton(stringResource(Res.string.person_remove), { more = false; vm.removeFollower() }, Modifier.fillMaxWidth(), container = FitColors.Lifted)
            FitTextButton(stringResource(Res.string.safety_open), { more = false; other = Other(page.person.id, page.person.name) }, Modifier.fillMaxWidth().padding(top = 4.dp).testTag(TestTags.SAFETY))
        }
    }
    if (leaving && page != null) {
        ConfirmDialog(
            stringResource(Res.string.person_unfollow_title, page.person.name), stringResource(Res.string.person_unfollow_text), stringResource(Res.string.person_unfollow),
            onConfirm = vm::unfollow, onDismiss = { leaving = false },
        )
    }
    other?.let { SafetySheet(it, onBlocked = onBack, onDismiss = { other = null }) }
}

/** Whether there is anybody to see behind a number, and it may be seen. */
internal fun PersonDto.listOpens(followers: Boolean) = open && (if (followers) this.followers else following) > 0

/** How many follow, and are followed: each leads to its list, where that may be seen. */
@Composable
internal fun Counts(p: PersonDto, modifier: Modifier = Modifier, onOpenList: (followers: Boolean) -> Unit) {
    Row(modifier.fillMaxWidth()) {
        Count(p.followers, stringResource(Res.string.people_followers), TestTags.FOLLOWERS, if (p.listOpens(followers = true)) ({ onOpenList(true) }) else null)
        Count(p.following, stringResource(Res.string.people_following), TestTags.FOLLOWING, if (p.listOpens(followers = false)) ({ onOpenList(false) }) else null)
    }
}

@Composable
private fun RowScope.Count(n: Int, name: String, tag: String, onClick: (() -> Unit)?) =
    Column(
        Modifier.weight(1f).testTag(tag).then(if (onClick == null) Modifier else Modifier.clickable(role = Role.Button, onClick = onClick)).padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(RecoveryFormat.grouped(n), style = MaterialTheme.typography.headlineSmall)
        Text(name, style = MaterialTheme.typography.bodyMedium, color = FitColors.Muted)
    }

/** What there is to do between you two. */
@Composable
private fun ColumnScope.Follow(p: PersonDto, busy: Boolean, vm: PersonViewModel, onLeave: () -> Unit) {
    if (p.asksYou) {
        SmallNote(stringResource(Res.string.person_asks, p.person.name), Modifier.fillMaxWidth(), align = TextAlign.Center)
        Row(Modifier.padding(top = 8.dp, bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FitSecondaryButton(stringResource(Res.string.people_no), { vm.answer(false) }, Modifier.weight(1f), enabled = !busy)
            FitSecondaryButton(stringResource(Res.string.people_yes), { vm.answer(true) }, Modifier.weight(1f).testTag(TestTags.FOLLOWER_YES), enabled = !busy)
        }
    }
    when (p.person.follow) {
        FollowState.NONE -> if (!p.canFollow) SmallNote(stringResource(Res.string.person_no_new), Modifier.fillMaxWidth(), align = TextAlign.Center) else FitPrimaryButton(stringResource(if (p.person.followsYou) Res.string.people_follow_back else Res.string.people_follow), vm::follow, Modifier.fillMaxWidth().testTag(TestTags.FOLLOW), enabled = !busy)
        FollowState.ASKED -> FitSecondaryButton(stringResource(Res.string.people_take_back), vm::unfollow, Modifier.fillMaxWidth().testTag(TestTags.FOLLOW), enabled = !busy)
        FollowState.FOLLOWING -> FitSecondaryButton(stringResource(Res.string.person_unfollow), onLeave, Modifier.fillMaxWidth().testTag(TestTags.FOLLOW), enabled = !busy)
    }
}
