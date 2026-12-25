package io.streethold.shared.friends

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.streethold.contracts.api.activity.Sport
import io.streethold.contracts.api.friends.CheeredRunDto
import io.streethold.contracts.api.friends.FriendRunDto
import io.streethold.contracts.api.friends.RunCommentDto
import io.streethold.contracts.api.profile.UnitSystem
import io.streethold.designsystem.FitCard
import io.streethold.designsystem.FitChip
import io.streethold.designsystem.FitColors
import io.streethold.designsystem.FitIcons
import io.streethold.designsystem.FitPrimaryButton
import io.streethold.designsystem.FitSheet
import io.streethold.designsystem.FitTextField
import io.streethold.designsystem.RoundButton
import io.streethold.designsystem.StatGrid
import io.streethold.designsystem.StatValue
import io.streethold.shared.UiText
import io.streethold.shared.activities.ActivityFormat
import io.streethold.shared.activities.FeedWho
import io.streethold.shared.activities.RunMap
import io.streethold.shared.activities.rememberRoute
import io.streethold.shared.resolve
import io.streethold.shared.resources.Res
import io.streethold.shared.resources.detail_distance
import io.streethold.shared.resources.detail_time
import io.streethold.shared.resources.friends_cheer
import io.streethold.shared.resources.friends_cheered
import io.streethold.shared.resources.friends_race
import io.streethold.shared.resources.friends_said
import io.streethold.shared.resources.friends_said_all
import io.streethold.shared.resources.friends_say
import io.streethold.shared.resources.friends_say_send
import io.streethold.shared.resources.friends_unsay
import io.streethold.shared.resources.safety_open
import io.streethold.shared.safety.Other
import io.streethold.shared.safety.SafetySheet
import io.streethold.shared.ui.TestTags
import org.jetbrains.compose.resources.stringResource

/** A friend's run in the feed: who, when, its numbers, and what friends say to it. */
@Composable
internal fun FriendRunCard(run: FriendRunDto, units: UnitSystem, over: UiText, busy: Boolean, onCheer: () -> Unit, onSay: () -> Unit, onRace: () -> Unit, onWho: (() -> Unit)? = null) {
    val route = rememberRoute(run.line)
    FitCard(Modifier.fillMaxWidth().testTag(TestTags.FRIEND_RUN), padding = PaddingValues(0.dp), color = FitColors.Top) {
        Column(Modifier.padding(start = 18.dp, end = 18.dp, top = 16.dp)) {
            FeedWho(run.name, personPhoto(run.by, run.photo), over, if (onWho == null) Modifier else Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onWho).testTag(TestTags.FRIEND_RUN + "-who"))
            val meters = run.distanceM?.takeIf { it > 0 }
            val seconds = run.movingS?.takeIf { it > 0 }
            StatGrid(
                listOfNotNull(
                    ActivityFormat.distanceRound(meters, units)?.let { StatValue(it.resolve(), stringResource(Res.string.detail_distance)) },
                    ActivityFormat.duration(seconds)?.let { StatValue(it, stringResource(Res.string.detail_time)) },
                    if (meters == null || seconds == null) null
                    else ActivityFormat.paceOrSpeedNumber(Sport.RUNNING, meters / seconds, units)?.let { StatValue(it.resolve(), ActivityFormat.paceOrSpeedUnit(Sport.RUNNING, units).resolve()) },
                ),
                Modifier.padding(top = 14.dp), style = MaterialTheme.typography.titleLarge,
            )
        }
        if (route != null) RunMap(route, Modifier.padding(top = 16.dp).fillMaxWidth().height(180.dp), whole = false)
        // The icons stand under the text above them; what can be touched is larger.
        Row(Modifier.fillMaxWidth().padding(start = 7.dp, end = 18.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconCount(
                if (run.cheered) FitIcons.HeartFull else FitIcons.Heart, stringResource(Res.string.friends_cheer), run.cheers, onCheer,
                Modifier.semantics { selected = run.cheered }.testTag(TestTags.CHEER), tint = if (run.cheered) FitColors.Accent else FitColors.White, enabled = !busy,
            )
            IconCount(FitIcons.Comment, stringResource(Res.string.friends_say), run.comments.size, onSay, Modifier.testTag(TestTags.COMMENT))
            Spacer(Modifier.weight(1f))
            if (run.canRace) FitChip(stringResource(Res.string.friends_race), false, onRace, Modifier.testTag(TestTags.RACE_FRIEND), enabled = !busy)
        }
        if (run.comments.isNotEmpty()) Column(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onSay).padding(start = 18.dp, end = 18.dp, bottom = 16.dp)) { LastWords(run.comments, top = 0.dp) }
    }
}

/** An icon to touch with how many there are, once there are any. */
@Composable
private fun IconCount(icon: ImageVector, name: String, count: Int, onClick: () -> Unit, modifier: Modifier = Modifier, tint: Color = FitColors.White, enabled: Boolean = true) {
    val said = if (count == 0) name else "$name, $count"
    Row(
        modifier.clip(CircleShape).clickable(enabled = enabled, role = Role.Button, onClick = onClick).heightIn(min = 48.dp).widthIn(min = 48.dp).padding(horizontal = 11.dp).semantics(mergeDescendants = true) { contentDescription = said },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Icon(icon, null, Modifier.size(26.dp), tint = tint)
        if (count > 0) Text("$count", Modifier.clearAndSetSemantics { }, style = MaterialTheme.typography.titleMedium, color = tint)
    }
}

/** Under one's own run: who cheered, and what they wrote. */
@Composable
internal fun ColumnScope.FriendsUnderRun(r: CheeredRunDto) {
    if (r.names.isNotEmpty()) {
        Text(stringResource(Res.string.friends_cheered, r.names.joinToString()), Modifier.padding(top = 12.dp), style = MaterialTheme.typography.bodyMedium, color = FitColors.Accent)
    }
    LastWords(r.comments)
}

@Composable
private fun LastWords(comments: List<RunCommentDto>, top: Dp = 12.dp) {
    if (comments.isEmpty()) return
    Column(Modifier.padding(top = top), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        comments.takeLast(SHOWN).forEach { c ->
            Text(stringResource(Res.string.friends_said, c.name, c.text), style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (comments.size > SHOWN) Text(stringResource(Res.string.friends_said_all, comments.size), style = MaterialTheme.typography.bodyMedium, color = FitColors.Muted)
    }
}

/** What was written under a run, and room for a few words more. [own]: one's own run, where anything can be taken away. */
@Composable
internal fun CommentsSheet(runId: String, title: String, comments: List<RunCommentDto>, own: Boolean, s: FriendsState, vm: FriendsViewModel, onDismiss: () -> Unit) {
    var text by rememberSaveable(runId) { mutableStateOf("") }
    var other by remember { mutableStateOf<Other?>(null) }
    DisposableEffect(runId) { onDispose { vm.saying() } }
    FitSheet(
        title, onDismiss,
        buttons = { FitPrimaryButton(stringResource(Res.string.friends_say_send), { vm.say(runId, text) { text = "" } }, Modifier.weight(1f).testTag(TestTags.COMMENT + "-send"), enabled = text.isNotBlank(), loading = s.busy) },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            comments.forEach { c ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    // Someone else's words can be reported.
                    val about = if (c.you || c.by.isEmpty()) null else Other(c.by, c.name, c.id)
                    Column(Modifier.weight(1f).then(if (about == null) Modifier else Modifier.clickable(onClickLabel = stringResource(Res.string.safety_open)) { other = about })) {
                        Text(c.name, style = MaterialTheme.typography.bodyMedium, color = if (c.you) FitColors.Accent else FitColors.Muted)
                        Text(c.text, style = MaterialTheme.typography.bodyLarge)
                    }
                    if (own || c.you) RoundButton(FitIcons.Close, stringResource(Res.string.friends_unsay), { vm.unsay(c.id) }, container = FitColors.Lifted)
                }
            }
            FitTextField(
                text, { text = it.take(RunCommentDto.MAX_LENGTH) }, stringResource(Res.string.friends_say), Modifier.testTag(TestTags.COMMENT + "-field"),
                error = s.sayError, container = FitColors.Field, maxLines = 3,
            )
        }
    }
    other?.let { SafetySheet(it, onBlocked = { onDismiss(); vm.refresh() }, onDismiss = { other = null }) }
}

private const val SHOWN = 2
