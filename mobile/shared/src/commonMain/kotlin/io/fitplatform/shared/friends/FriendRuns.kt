package io.fitplatform.shared.friends

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.friends.CheeredRunDto
import io.fitplatform.contracts.api.friends.FriendRunDto
import io.fitplatform.contracts.api.friends.RunCommentDto
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.designsystem.FitCard
import io.fitplatform.designsystem.FitChip
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitIcons
import io.fitplatform.designsystem.FitPrimaryButton
import io.fitplatform.designsystem.FitSheet
import io.fitplatform.designsystem.FitTextField
import io.fitplatform.designsystem.RoundButton
import io.fitplatform.designsystem.StatGrid
import io.fitplatform.designsystem.StatValue
import io.fitplatform.shared.UiText
import io.fitplatform.shared.activities.ActivityFormat
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.detail_distance
import io.fitplatform.shared.resources.detail_time
import io.fitplatform.shared.resources.friends_cheer
import io.fitplatform.shared.resources.friends_cheer_count
import io.fitplatform.shared.resources.friends_cheered
import io.fitplatform.shared.resources.friends_race
import io.fitplatform.shared.resources.friends_said
import io.fitplatform.shared.resources.friends_said_all
import io.fitplatform.shared.resources.friends_say
import io.fitplatform.shared.resources.friends_say_send
import io.fitplatform.shared.resources.friends_unsay
import io.fitplatform.shared.resources.safety_open
import io.fitplatform.shared.safety.Other
import io.fitplatform.shared.safety.SafetySheet
import io.fitplatform.shared.ui.TestTags
import org.jetbrains.compose.resources.stringResource

/** A friend's run in the feed: who, when, its numbers, and what friends say to it. */
@Composable
internal fun FriendRunCard(run: FriendRunDto, units: UnitSystem, over: UiText, busy: Boolean, onCheer: () -> Unit, onSay: () -> Unit, onRace: () -> Unit) {
    FitCard(Modifier.fillMaxWidth().testTag(TestTags.FRIEND_RUN)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(44.dp).background(FitColors.Lifted, CircleShape), Alignment.Center) {
                Text(run.name.trim().take(1).uppercase(), style = MaterialTheme.typography.titleLarge, color = FitColors.Accent)
            }
            Column(Modifier.weight(1f)) {
                Text(run.name, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(over.resolve(), style = MaterialTheme.typography.bodyMedium, color = FitColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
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
        Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FitChip(
                if (run.cheers == 0) stringResource(Res.string.friends_cheer) else stringResource(Res.string.friends_cheer_count, run.cheers),
                run.cheered, onCheer, Modifier.testTag(TestTags.CHEER), enabled = !busy,
            )
            FitChip(stringResource(Res.string.friends_say), false, onSay, Modifier.testTag(TestTags.COMMENT))
            if (run.canRace) FitChip(stringResource(Res.string.friends_race), false, onRace, Modifier.testTag(TestTags.RACE_FRIEND), enabled = !busy)
        }
        LastWords(run.comments)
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
private fun LastWords(comments: List<RunCommentDto>) {
    if (comments.isEmpty()) return
    Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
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
