package io.streethold.shared.friends

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.streethold.contracts.api.friends.FollowRule
import io.streethold.shared.UiText
import io.streethold.shared.reminders.AskAboutFollowers
import io.streethold.shared.reminders.FollowNoteRow
import io.streethold.shared.resources.legal_blocked
import io.streethold.shared.resources.people_new
import io.streethold.shared.resources.privacy_follow
import io.streethold.shared.resources.privacy_follow_anyone
import io.streethold.shared.resources.privacy_follow_anyone_text
import io.streethold.shared.resources.privacy_follow_ask
import io.streethold.shared.resources.privacy_follow_ask_text
import io.streethold.shared.resources.privacy_follow_nobody
import io.streethold.shared.resources.privacy_follow_nobody_text
import io.streethold.shared.resources.privacy_photo
import io.streethold.shared.ui.messagePart
import io.streethold.shared.resources.friends_share_race
import io.streethold.shared.resources.friends_share_race_text
import io.streethold.shared.resources.people_asked
import io.streethold.shared.resources.people_find
import io.streethold.shared.resources.people_follow
import io.streethold.shared.resources.people_followers
import io.streethold.shared.resources.people_following
import io.streethold.shared.resources.people_follows_you
import io.streethold.shared.resources.people_friends
import io.streethold.shared.resources.people_name
import io.streethold.shared.resources.people_no
import io.streethold.shared.resources.people_nobody
import io.streethold.shared.resources.people_nobody_yet
import io.streethold.shared.resources.people_requests
import io.streethold.shared.resources.people_yes
import io.streethold.shared.resources.privacy_everyone
import io.streethold.shared.resources.privacy_everyone_text
import io.streethold.shared.resources.privacy_findable
import io.streethold.shared.resources.privacy_followers_text
import io.streethold.shared.resources.privacy_me
import io.streethold.shared.resources.privacy_me_text
import io.streethold.shared.resources.privacy_runs
import io.streethold.shared.resources.privacy_title
import io.streethold.shared.ui.BackButton
import io.streethold.shared.ui.SkyTitle
import io.streethold.shared.ui.SkyTop
import io.streethold.shared.ui.TestTags
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import io.streethold.designsystem.FitColors
import io.streethold.designsystem.FitPage
import io.streethold.designsystem.FitRow
import io.streethold.designsystem.FitSecondaryButton
import io.streethold.designsystem.FitSegments
import io.streethold.designsystem.FitSwitchRow
import io.streethold.designsystem.FitTextField
import io.streethold.shared.ui.PageTitle
import io.streethold.designsystem.RowsCard
import io.streethold.designsystem.SectionTitle
import io.streethold.designsystem.SmallNote
import io.streethold.designsystem.part
import io.streethold.contracts.api.friends.Audience
import io.streethold.contracts.api.friends.FollowState
import io.streethold.contracts.api.friends.PersonRowDto
import io.streethold.shared.ui.loadingPart
import io.streethold.shared.resources.Res
import org.koin.core.parameter.parametersOf

/** Someone in a list: their page opens with a tap, and a button follows them. */
@Composable
internal fun PersonRow(p: PersonRowDto, busy: Boolean, onOpen: (String) -> Unit, onFollow: (String) -> Unit) =
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        PersonAvatar(p.id, p.name, p.photo, 40.dp, you = p.you)
        FitRow(
            p.name, Modifier.weight(1f).testTag(TestTags.PERSON), titleColor = if (p.you) FitColors.Accent else FitColors.White,
            remark = listOfNotNull(
                p.username?.let { "@$it" },
                when {
                    p.you -> null
                    p.followsYou && p.follow == FollowState.FOLLOWING -> stringResource(Res.string.people_friends)
                    p.followsYou -> stringResource(Res.string.people_follows_you)
                    p.follow == FollowState.FOLLOWING -> stringResource(Res.string.people_following)
                    p.follow == FollowState.ASKED -> stringResource(Res.string.people_asked)
                    else -> null
                },
            ).joinToString(", ").ifEmpty { null },
            onClick = { onOpen(p.id) }, trailing = { },
        )
        if (!p.you && p.follow == FollowState.NONE) {
            FitSecondaryButton(stringResource(Res.string.people_follow), { onFollow(p.id) }, Modifier.testTag(TestTags.FOLLOW), enabled = !busy, container = FitColors.Lifted)
        }
    }

/** People by name or username, and those who ask to follow you. */
@Composable
fun FindPeopleScreen(onBack: () -> Unit, onOpenPerson: (String) -> Unit) {
    val vm = koinViewModel<FindPeopleViewModel>()
    val s by vm.state.collectAsStateWithLifecycle()
    AskAboutFollowers()
    LifecycleResumeEffect(Unit) {
        vm.refresh()
        onPauseOrDispose { }
    }
    FitPage(sky = true, top = { SkyTop { SkyTitle(stringResource(Res.string.people_find)) } }, bar = { BackButton(onBack) }) {
        s.error?.let { messagePart(UiText.Plain(it), true, vm::dismissError) }
        part(key = "name") { FitTextField(s.name, vm::name, stringResource(Res.string.people_name), Modifier.fillMaxWidth().testTag(TestTags.PEOPLE_NAME)) }
        if (s.found == null && s.requests.isNotEmpty()) part(key = "requests", top = 24.dp) {
            SectionTitle(stringResource(Res.string.people_requests))
            RowsCard(
                s.requests.map { p ->
                    @Composable {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PersonAvatar(p.id, p.name, p.photo, 40.dp)
                            FitRow(p.name, Modifier.weight(1f), onClick = { onOpenPerson(p.id) }, trailing = { })
                            FitSecondaryButton(stringResource(Res.string.people_no), { vm.answer(p.id, false) }, enabled = !s.busy, container = FitColors.Lifted)
                            FitSecondaryButton(stringResource(Res.string.people_yes), { vm.answer(p.id, true) }, Modifier.testTag(TestTags.FOLLOWER_YES), enabled = !s.busy, container = FitColors.Lifted)
                        }
                    }
                },
            )
        }
        if (s.found == null && s.newFollowers.isNotEmpty()) part(key = "new", top = 24.dp) {
            SectionTitle(stringResource(Res.string.people_new))
            RowsCard(
                s.newFollowers.map { p ->
                    @Composable {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            PersonAvatar(p.id, p.name, p.photo, 40.dp)
                            FitRow(p.name, Modifier.weight(1f), onClick = { onOpenPerson(p.id) })
                        }
                    }
                },
                Modifier.testTag(TestTags.NEW_FOLLOWERS),
            )
        }
        if (s.found == null) part(key = "note", top = 24.dp) { FollowNoteRow() }
        val found = s.found
        when {
            found == null -> s.privacy?.takeIf { !it.findable }?.let {
                part(key = "findable", top = 24.dp) {
                    RowsCard(listOf { FitSwitchRow(stringResource(Res.string.privacy_findable), false, { vm.findable() }, Modifier.testTag(TestTags.FINDABLE), enabled = !s.busy) })
                }
            }
            found.isEmpty() -> part(key = "none", top = 24.dp) { SmallNote(stringResource(Res.string.people_nobody), Modifier.fillMaxWidth(), align = TextAlign.Center) }
            else -> part(key = "found", top = 16.dp) { RowsCard(found.map { p -> @Composable { PersonRow(p, s.busy, onOpenPerson, vm::follow) } }) }
        }
    }
}

/** Who follows someone, or whom they follow. */
@Composable
fun PeopleListScreen(id: String, followers: Boolean, onBack: () -> Unit, onOpenPerson: (String) -> Unit) {
    val vm = koinViewModel<PeopleListViewModel> { parametersOf(id, followers) }
    val s by vm.state.collectAsStateWithLifecycle()
    LifecycleResumeEffect(Unit) {
        vm.refresh()
        onPauseOrDispose { }
    }
    FitPage(
        sky = true, top = { SkyTop(room = 72.dp) },
        bar = {
            BackButton(onBack)
            PageTitle(stringResource(if (followers) Res.string.people_followers else Res.string.people_following))
        },
        refreshing = s.busy && s.people != null, onRefresh = vm::refresh,
    ) {
        s.error?.let { messagePart(UiText.Plain(it), true, vm::dismissError) }
        val people = s.people
        when {
            people == null -> if (s.busy) loadingPart()
            people.isEmpty() -> part(key = "none") { SmallNote(stringResource(Res.string.people_nobody_yet), Modifier.fillMaxWidth(), align = TextAlign.Center) }
            else -> part(key = "people") { RowsCard(people.map { p -> @Composable { PersonRow(p, s.busy, onOpenPerson, vm::follow) } }) }
        }
    }
}

/** Who sees what of you. What is picked is saved right away. */
@Composable
fun PrivacyScreen(onBack: () -> Unit, onOpenBlocked: () -> Unit) {
    val vm = koinViewModel<PrivacyViewModel>()
    val s by vm.state.collectAsStateWithLifecycle()
    val friends = koinViewModel<FriendsViewModel>()
    val f by friends.state.collectAsStateWithLifecycle()
    LifecycleResumeEffect(Unit) {
        vm.refresh()
        friends.refresh()
        onPauseOrDispose { }
    }
    FitPage(sky = true, top = { SkyTop { SkyTitle(stringResource(Res.string.privacy_title)) } }, bar = { BackButton(onBack) }) {
        s.error?.let { messagePart(UiText.Plain(it), true, vm::dismissError) }
        val p = s.privacy
        if (p == null) {
            if (s.busy) loadingPart()
        } else {
            part(key = "runs") {
                SectionTitle(stringResource(Res.string.privacy_runs))
                FitSegments(
                    listOf(Audience.EVERYONE to Res.string.privacy_everyone, Audience.FOLLOWERS to Res.string.people_followers, Audience.ME to Res.string.privacy_me).map { (a, name) -> a to stringResource(name) },
                    p.runs, { vm.change(p.copy(runs = it)) }, container = FitColors.Raised, tag = { TestTags.PRIVACY + it.name },
                )
                SmallNote(
                    stringResource(
                        when (p.runs) {
                            Audience.EVERYONE -> Res.string.privacy_everyone_text
                            Audience.FOLLOWERS -> Res.string.privacy_followers_text
                            Audience.ME -> Res.string.privacy_me_text
                        },
                    ),
                    Modifier.padding(top = 10.dp),
                )
            }
            p.follow?.let { rule ->
                part(key = "follow", top = 24.dp) {
                    SectionTitle(stringResource(Res.string.privacy_follow))
                    FitSegments(
                        listOf(FollowRule.ANYONE to Res.string.privacy_follow_anyone, FollowRule.ASK to Res.string.privacy_follow_ask, FollowRule.NOBODY to Res.string.privacy_follow_nobody).map { (r, name) -> r to stringResource(name) },
                        rule, { vm.change(p.copy(follow = it)) }, container = FitColors.Raised, tag = { TestTags.PRIVACY_FOLLOW + it.name },
                    )
                    SmallNote(
                        stringResource(
                            when (rule) {
                                FollowRule.ANYONE -> Res.string.privacy_follow_anyone_text
                                FollowRule.ASK -> Res.string.privacy_follow_ask_text
                                FollowRule.NOBODY -> Res.string.privacy_follow_nobody_text
                            },
                        ),
                        Modifier.padding(top = 10.dp),
                    )
                }
            }
            part(key = "more", top = 24.dp) {
                val racing = f.friends?.racing.takeIf { p.runs != Audience.ME }
                RowsCard(
                    listOfNotNull(
                        { FitSwitchRow(stringResource(Res.string.privacy_findable), p.findable, { vm.change(p.copy(findable = it)) }, Modifier.testTag(TestTags.FINDABLE), enabled = !s.busy) },
                        p.photo?.let { on -> { FitSwitchRow(stringResource(Res.string.privacy_photo), on, { vm.change(p.copy(photo = it)) }, Modifier.testTag(TestTags.SHOW_PHOTO), enabled = !s.busy) } },
                        racing?.let { on -> { FitSwitchRow(stringResource(Res.string.friends_share_race), on, { friends.shareRuns(true, it) }, Modifier.testTag(TestTags.SHARE_RACE), stringResource(Res.string.friends_share_race_text), enabled = !f.busy) } },
                    ),
                )
            }
        }
        if (p != null || !s.busy) part(key = "blocked", top = 24.dp) {
            RowsCard(listOf { FitRow(stringResource(Res.string.legal_blocked), Modifier.testTag(TestTags.SAFETY), onClick = onOpenBlocked) })
        }
    }
}
