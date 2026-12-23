package io.fitplatform.shared.safety

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import io.fitplatform.contracts.api.safety.BlockedDto
import io.fitplatform.contracts.api.safety.ReportReason
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitPage
import io.fitplatform.designsystem.FitRow
import io.fitplatform.designsystem.FitSecondaryButton
import io.fitplatform.designsystem.FitSheet
import io.fitplatform.designsystem.FitTextButton
import io.fitplatform.designsystem.MessageBanner
import io.fitplatform.designsystem.RowsCard
import io.fitplatform.designsystem.SmallNote
import io.fitplatform.designsystem.part
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.SafetyRepository
import io.fitplatform.domain.userMessage
import io.fitplatform.shared.calendar.ConfirmDialog
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.legal_blocked
import io.fitplatform.shared.resources.safety_block
import io.fitplatform.shared.resources.safety_block_ok
import io.fitplatform.shared.resources.safety_block_text
import io.fitplatform.shared.resources.safety_block_title
import io.fitplatform.shared.resources.safety_fake
import io.fitplatform.shared.resources.safety_none
import io.fitplatform.shared.resources.safety_other
import io.fitplatform.shared.resources.safety_rude
import io.fitplatform.shared.resources.safety_spam
import io.fitplatform.shared.resources.safety_thanks
import io.fitplatform.shared.resources.safety_unblock
import io.fitplatform.shared.resources.safety_what
import io.fitplatform.shared.ui.BackButton
import io.fitplatform.shared.ui.SkyTitle
import io.fitplatform.shared.ui.SkyTop
import io.fitplatform.shared.ui.TestTags
import io.fitplatform.shared.ui.loadingPart
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

/** Someone else, and the comment of theirs that was tapped, if it was one. */
data class Other(val id: String, val name: String, val comment: String? = null)

data class SafetyState(val busy: Boolean = false, val error: String? = null, val reported: Boolean = false, val blocked: List<BlockedDto>? = null)

class SafetyViewModel(private val repo: SafetyRepository) : ViewModel() {
    private val _state = MutableStateFlow(SafetyState())
    val state: StateFlow<SafetyState> = _state.asStateFlow()

    fun look() = ask({ repo.blocked() }) { copy(blocked = it) }
    fun report(who: Other, reason: ReportReason) = ask({ repo.report(who.id, who.comment, reason) }) { copy(reported = true) }
    fun unblock(id: String) = ask({ repo.unblock(id) }) { copy(blocked = it) }

    fun block(who: Other, done: () -> Unit) = ask({ repo.block(who.id) }) {
        done()
        copy(blocked = it)
    }

    fun start() = _state.update { it.copy(error = null, reported = false) }

    private fun <T> ask(call: suspend () -> Outcome<T>, done: SafetyState.(T) -> SafetyState) {
        if (_state.value.busy) return
        _state.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            when (val r = call()) {
                is Outcome.Success -> _state.value = _state.value.copy(busy = false).done(r.value)
                is Outcome.Failure -> _state.update { it.copy(busy = false, error = r.error.userMessage()) }
            }
        }
    }
}

/** Tell the people behind the app what is wrong, or never see this person again. [onBlocked] looks at the page anew. */
@Composable
fun SafetySheet(who: Other, onBlocked: () -> Unit, onDismiss: () -> Unit) {
    val vm = koinViewModel<SafetyViewModel>()
    val s by vm.state.collectAsStateWithLifecycle()
    var sure by remember { mutableStateOf(false) }
    LaunchedEffect(who) { vm.start() }
    FitSheet(who.name, onDismiss, subtitle = stringResource(if (s.reported) Res.string.safety_thanks else Res.string.safety_what)) {
        s.error?.let { MessageBanner(it, Modifier.padding(bottom = 12.dp), isError = true) }
        if (!s.reported) RowsCard(
            ReportReason.entries.map { r ->
                { FitRow(stringResource(r.words), enabled = !s.busy, onClick = { vm.report(who, r) }) }
            },
        )
        FitSecondaryButton(
            stringResource(Res.string.safety_block, who.name), { sure = true }, Modifier.fillMaxWidth().padding(top = 12.dp), container = FitColors.Lifted,
        )
    }
    if (sure) {
        ConfirmDialog(
            stringResource(Res.string.safety_block_title, who.name), stringResource(Res.string.safety_block_text), stringResource(Res.string.safety_block_ok),
            onConfirm = { vm.block(who) { onBlocked(); onDismiss() } }, onDismiss = { sure = false },
        )
    }
}

private val ReportReason.words
    get() = when (this) {
        ReportReason.RUDE -> Res.string.safety_rude
        ReportReason.SPAM -> Res.string.safety_spam
        ReportReason.FAKE -> Res.string.safety_fake
        ReportReason.OTHER -> Res.string.safety_other
    }

@Composable
fun BlockedScreen(onBack: () -> Unit) {
    val vm = koinViewModel<SafetyViewModel>()
    val s by vm.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.look() }
    val title = stringResource(Res.string.legal_blocked)
    FitPage(sky = true, top = { SkyTop { SkyTitle(title) } }, bar = { BackButton(onBack) }) {
        s.error?.let { e -> part(key = "error") { MessageBanner(e, isError = true) } }
        val people = s.blocked
        when {
            people == null -> if (s.error == null) loadingPart()
            people.isEmpty() -> part(key = "none") { SmallNote(stringResource(Res.string.safety_none)) }
            else -> part(key = "people") {
                RowsCard(people.map { b -> { FitRow(b.name, Modifier.testTag(TestTags.SAFETY), trailing = { FitTextButton(stringResource(Res.string.safety_unblock), { vm.unblock(b.id) }) }) } })
            }
        }
    }
}
