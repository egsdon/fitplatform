package io.fitplatform.shared.friends

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import io.fitplatform.contracts.api.friends.FriendDto
import io.fitplatform.contracts.api.friends.FriendsDto
import io.fitplatform.contracts.api.friends.InviteDto
import io.fitplatform.designsystem.EmptyState
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitIcons
import io.fitplatform.designsystem.FitPage
import io.fitplatform.designsystem.FitPrimaryButton
import io.fitplatform.designsystem.FitRow
import io.fitplatform.designsystem.FitSecondaryButton
import io.fitplatform.designsystem.FitSheet
import io.fitplatform.designsystem.FitTextField
import io.fitplatform.designsystem.RowsCard
import io.fitplatform.designsystem.SectionTitle
import io.fitplatform.designsystem.SkyHills
import io.fitplatform.designsystem.SmallNote
import io.fitplatform.designsystem.part
import io.fitplatform.domain.AppError
import io.fitplatform.domain.FriendsRepository
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.userMessage
import io.fitplatform.shared.UiText
import io.fitplatform.shared.calendar.ConfirmDialog
import io.fitplatform.shared.progress.RecoveryFormat
import io.fitplatform.shared.rank.RankBadge
import io.fitplatform.shared.rank.RankMath
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.action_try_again
import io.fitplatform.shared.resources.friends_add
import io.fitplatform.shared.resources.friends_code
import io.fitplatform.shared.resources.friends_code_known
import io.fitplatform.shared.resources.friends_code_text
import io.fitplatform.shared.resources.friends_have_code
import io.fitplatform.shared.resources.friends_invite
import io.fitplatform.shared.resources.friends_none_text
import io.fitplatform.shared.resources.friends_none_title
import io.fitplatform.shared.resources.friends_note
import io.fitplatform.shared.resources.friends_place
import io.fitplatform.shared.resources.friends_remove
import io.fitplatform.shared.resources.friends_remove_text
import io.fitplatform.shared.resources.friends_remove_title
import io.fitplatform.shared.resources.friends_send
import io.fitplatform.shared.resources.friends_share
import io.fitplatform.shared.resources.friends_title
import io.fitplatform.shared.resources.friends_week
import io.fitplatform.shared.ui.BackButton
import io.fitplatform.shared.ui.SkyLineText
import io.fitplatform.shared.ui.SkyTitle
import io.fitplatform.shared.ui.SkyTop
import io.fitplatform.shared.ui.TestTags
import io.fitplatform.shared.ui.loadingPart
import io.fitplatform.shared.ui.messagePart
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

data class FriendsState(
    val friends: FriendsDto? = null,
    val busy: Boolean = false,
    val error: String? = null,
    /** A code just made, to send. */
    val invite: InviteDto? = null,
    /** Whether the sheet for a friend's code is open, what is in it, and why it didn't work. */
    val adding: Boolean = false,
    val code: String = "",
    val codeError: String? = null,
)

class FriendsViewModel(private val repo: FriendsRepository) : ViewModel() {
    private val _state = MutableStateFlow(FriendsState())
    val state: StateFlow<FriendsState> = _state.asStateFlow()

    fun refresh() = ask({ repo.get() }) { copy(friends = it) }
    fun invite() = ask({ repo.invite() }) { copy(invite = it) }
    fun inviteSeen() = _state.update { it.copy(invite = null) }
    fun adding(open: Boolean) = _state.update { it.copy(adding = open, code = "", codeError = null) }
    fun code(v: String) = _state.update { it.copy(code = v, codeError = null) }
    fun remove(id: String) = ask({ repo.remove(id) }) { copy(friends = it) }
    fun dismissError() = _state.update { it.copy(error = null) }

    fun add() {
        val code = _state.value.code.trim()
        if (_state.value.busy || code.isEmpty()) return
        _state.update { it.copy(busy = true, codeError = null) }
        viewModelScope.launch {
            val r = repo.add(code)
            _state.update { s ->
                when (r) {
                    is Outcome.Success -> s.copy(busy = false, friends = r.value, adding = false, code = "")
                    is Outcome.Failure -> s.copy(busy = false, codeError = (r.error as? AppError.Validation)?.fieldErrors?.get("code") ?: r.error.userMessage())
                }
            }
        }
    }

    private fun <T> ask(call: suspend () -> Outcome<T>, done: FriendsState.(T) -> FriendsState) {
        if (_state.value.busy) return
        _state.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            val r = call()
            _state.update { s ->
                when (r) {
                    is Outcome.Success -> s.copy(busy = false).done(r.value)
                    is Outcome.Failure -> s.copy(busy = false, error = r.error.userMessage())
                }
            }
        }
    }
}

/** Place among friends by [points]; those with the same share one. */
internal fun placeOf(f: FriendDto, all: List<FriendDto>): Int = 1 + all.count { it.weekPoints > f.weekPoints }

/** You and your friends by this week's points, and the codes that bring more of them. */
@Composable
fun FriendsScreen(onBack: () -> Unit) {
    val vm = koinViewModel<FriendsViewModel>()
    val s by vm.state.collectAsStateWithLifecycle()
    val share = rememberTextSharer()
    var removing by remember { mutableStateOf<FriendDto?>(null) }
    LifecycleResumeEffect(Unit) {
        vm.refresh()
        onPauseOrDispose { }
    }
    val runners = s.friends?.runners.orEmpty()
    val me = runners.firstOrNull { it.you }
    val alone = runners.size < 2
    FitPage(
        sky = true,
        top = {
            SkyTop(hills = SkyHills.plain(), room = 120.dp) {
                SkyTitle(stringResource(Res.string.friends_title))
                if (me != null && !alone) SkyLineText(stringResource(Res.string.friends_place, placeOf(me, runners), runners.size))
            }
        },
        bar = { BackButton(onBack) },
        refreshing = s.busy && s.friends != null,
        onRefresh = vm::refresh,
    ) {
        s.error?.let { messagePart(UiText.Plain(it), true, vm::dismissError) }
        if (s.friends == null) {
            if (s.busy) loadingPart() else part(key = "again") { FitSecondaryButton(stringResource(Res.string.action_try_again), vm::refresh, Modifier.fillMaxWidth()) }
            return@FitPage
        }
        if (alone) {
            part(key = "alone") { EmptyState(FitIcons.Medal, stringResource(Res.string.friends_none_title), stringResource(Res.string.friends_none_text)) }
        } else {
            part(key = "week") {
                SectionTitle(stringResource(Res.string.friends_week))
                RowsCard(
                    runners.map { f ->
                        @Composable {
                            val rank = RankMath.at(f.points)
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Text("${placeOf(f, runners)}", Modifier.widthIn(min = 22.dp), style = MaterialTheme.typography.titleMedium, color = FitColors.Muted)
                                RankBadge(rank?.tier, rank?.division, size = 34.dp)
                                FitRow(
                                    f.name, Modifier.weight(1f), value = RecoveryFormat.grouped(f.weekPoints), titleColor = if (f.you) FitColors.Accent else FitColors.White,
                                    onClick = if (f.you) null else ({ removing = f }),
                                )
                            }
                        }
                    },
                    Modifier.testTag(TestTags.FRIENDS),
                )
            }
        }
        part(key = "invite", top = 22.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FitPrimaryButton(stringResource(Res.string.friends_invite), vm::invite, Modifier.fillMaxWidth().testTag(TestTags.FRIENDS_INVITE), enabled = !s.busy)
                FitSecondaryButton(stringResource(Res.string.friends_have_code), { vm.adding(true) }, Modifier.fillMaxWidth().testTag(TestTags.FRIENDS_CODE))
                SmallNote(stringResource(Res.string.friends_note), Modifier.fillMaxWidth().padding(top = 6.dp), align = TextAlign.Center)
            }
        }
    }

    s.invite?.let { invite ->
        val text = stringResource(Res.string.friends_share, invite.code)
        FitSheet(
            stringResource(Res.string.friends_invite), onDismiss = vm::inviteSeen,
            buttons = { FitPrimaryButton(stringResource(Res.string.friends_send), { share(text) }, Modifier.weight(1f).testTag(TestTags.FRIENDS_SEND)) },
        ) {
            Text(invite.code, Modifier.fillMaxWidth().padding(vertical = 10.dp).testTag(TestTags.FRIENDS_SEND + "-code"), style = MaterialTheme.typography.displayMedium, color = FitColors.Accent, textAlign = TextAlign.Center)
            SmallNote(stringResource(Res.string.friends_code_text), Modifier.fillMaxWidth(), align = TextAlign.Center)
            if (!invite.opensAccount) SmallNote(stringResource(Res.string.friends_code_known), Modifier.fillMaxWidth(), align = TextAlign.Center)
        }
    }
    if (s.adding) {
        FitSheet(
            stringResource(Res.string.friends_have_code), onDismiss = { vm.adding(false) },
            buttons = { FitPrimaryButton(stringResource(Res.string.friends_add), vm::add, Modifier.weight(1f).testTag(TestTags.FRIENDS_ADD), enabled = s.code.isNotBlank(), loading = s.busy) },
        ) {
            FitTextField(s.code, vm::code, stringResource(Res.string.friends_code), Modifier.testTag(TestTags.FRIENDS_CODE + "-field"), error = s.codeError, container = FitColors.Field)
        }
    }
    removing?.let { f ->
        ConfirmDialog(
            stringResource(Res.string.friends_remove_title, f.name), stringResource(Res.string.friends_remove_text), stringResource(Res.string.friends_remove),
            onConfirm = { vm.remove(f.id) }, onDismiss = { removing = null },
        )
    }
}
