package io.fitplatform.shared.friends

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.fitplatform.contracts.api.friends.CrewDto
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.designsystem.FitBar
import io.fitplatform.designsystem.FitCard
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitPage
import io.fitplatform.designsystem.FitPrimaryButton
import io.fitplatform.designsystem.FitRow
import io.fitplatform.designsystem.FitSecondaryButton
import io.fitplatform.designsystem.FitSheet
import io.fitplatform.designsystem.FitTextButton
import io.fitplatform.designsystem.FitTextField
import io.fitplatform.designsystem.RowsCard
import io.fitplatform.designsystem.SkyHills
import io.fitplatform.designsystem.SmallNote
import io.fitplatform.designsystem.part
import io.fitplatform.shared.UiText
import io.fitplatform.shared.activities.ActivityFormat
import io.fitplatform.shared.calendar.ConfirmDialog
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.action_try_again
import io.fitplatform.shared.resources.crew_done
import io.fitplatform.shared.resources.crew_go
import io.fitplatform.shared.resources.crew_join
import io.fitplatform.shared.resources.crew_leave
import io.fitplatform.shared.resources.crew_leave_ok
import io.fitplatform.shared.resources.crew_leave_text
import io.fitplatform.shared.resources.crew_name
import io.fitplatform.shared.resources.crew_note
import io.fitplatform.shared.resources.crew_of
import io.fitplatform.shared.resources.crew_start
import io.fitplatform.shared.resources.crew_text
import io.fitplatform.shared.resources.crew_title
import io.fitplatform.shared.ui.BackButton
import io.fitplatform.shared.ui.SkyLineText
import io.fitplatform.shared.ui.SkyTitle
import io.fitplatform.shared.ui.SkyTop
import io.fitplatform.shared.ui.TestTags
import io.fitplatform.shared.ui.loadingPart
import io.fitplatform.shared.ui.messagePart
import kotlinx.coroutines.flow.map
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

/** How far the crew is this week. */
@Composable
internal fun crewWords(crew: CrewDto, units: UnitSystem): String {
    val done = ActivityFormat.distanceShort(crew.doneM, units).resolve()
    return if (crew.doneM >= crew.goalM) stringResource(Res.string.crew_done, done)
    else stringResource(Res.string.crew_of, done, ActivityFormat.distanceRound(crew.goalM, units)?.resolve().orEmpty())
}

/** Your crew and its distance this week. Without one, those to join. */
@Composable
fun CrewScreen(onBack: () -> Unit) {
    val vm = koinViewModel<FriendsViewModel>()
    val s by vm.state.collectAsStateWithLifecycle()
    var leaving by remember { mutableStateOf(false) }
    var crewName by remember { mutableStateOf("") }
    LifecycleResumeEffect(Unit) {
        vm.refresh()
        onPauseOrDispose { }
    }
    val crew = s.friends?.crew
    FitPage(
        sky = true,
        top = {
            SkyTop(hills = SkyHills.plain(), room = 120.dp) {
                SkyTitle(crew?.name ?: stringResource(Res.string.crew_title))
                if (s.friends != null) SkyLineText(crew?.let { crewWords(it, s.units) } ?: stringResource(Res.string.crew_text))
            }
        },
        bar = { BackButton(onBack) },
        refreshing = s.looking && s.friends != null,
        onRefresh = vm::refresh,
    ) {
        s.error?.let { messagePart(UiText.Plain(it), true, vm::dismissError) }
        val friends = s.friends
        if (friends == null) {
            if (s.looking) loadingPart() else part(key = "again") { FitSecondaryButton(stringResource(Res.string.action_try_again), vm::refresh, Modifier.fillMaxWidth()) }
            return@FitPage
        }
        if (crew == null) {
            if (friends.crews.isNotEmpty()) part(key = "open") {
                RowsCard(
                    friends.crews.map { c -> @Composable { FitRow(c.name, trailing = { FitSecondaryButton(stringResource(Res.string.crew_join), { vm.crew(c.id) }, enabled = !s.busy, container = FitColors.Lifted) }) } },
                    Modifier.padding(bottom = 14.dp),
                )
            }
            part(key = "start") {
                FitPrimaryButton(stringResource(Res.string.crew_start), { vm.naming(true) }, Modifier.fillMaxWidth().testTag(TestTags.CREW_START))
                SmallNote(stringResource(Res.string.crew_note), Modifier.fillMaxWidth().padding(top = 12.dp), align = TextAlign.Center)
            }
            return@FitPage
        }
        part(key = "crew") {
            FitCard(Modifier.testTag(TestTags.CREW)) {
                FitBar((crew.doneM / crew.goalM).toFloat(), Modifier.padding(vertical = 6.dp), color = FitColors.Accent)
                crew.members.forEach { m ->
                    Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(m.name, Modifier.weight(1f), color = if (m.you) FitColors.Accent else FitColors.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(ActivityFormat.distanceShort(m.doneM, s.units).resolve(), style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
        }
        part(key = "more", top = 14.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SmallNote(stringResource(Res.string.crew_note), Modifier.fillMaxWidth().padding(top = 6.dp), align = TextAlign.Center)
                FitTextButton(stringResource(Res.string.crew_leave), { leaving = true }, Modifier.fillMaxWidth(), enabled = !s.busy)
            }
        }
    }

    if (s.naming) {
        FitSheet(
            stringResource(Res.string.crew_start), onDismiss = { vm.naming(false) }, subtitle = stringResource(Res.string.crew_text),
            buttons = { FitPrimaryButton(stringResource(Res.string.crew_go), { vm.startCrew(crewName) }, Modifier.weight(1f).testTag(TestTags.CREW_START + "-go"), enabled = crewName.isNotBlank(), loading = s.busy) },
        ) {
            FitTextField(crewName, { crewName = it.take(CrewDto.MAX_NAME) }, stringResource(Res.string.crew_name), Modifier.testTag(TestTags.CREW_NAME), error = s.nameError, container = FitColors.Field)
        }
    }
    if (leaving) {
        ConfirmDialog(
            stringResource(Res.string.crew_leave), stringResource(Res.string.crew_leave_text), stringResource(Res.string.crew_leave_ok),
            onConfirm = { vm.crew(null) }, onDismiss = { leaving = false },
        )
    }
}

