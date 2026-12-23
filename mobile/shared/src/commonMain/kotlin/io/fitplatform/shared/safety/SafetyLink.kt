package io.fitplatform.shared.safety

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import io.fitplatform.contracts.api.safety.SafetyLinkDto
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitPrimaryButton
import io.fitplatform.designsystem.FitRow
import io.fitplatform.designsystem.FitSecondaryButton
import io.fitplatform.designsystem.FitSheet
import io.fitplatform.designsystem.SmallNote
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.RecordSettings
import io.fitplatform.domain.SafetyRepository
import io.fitplatform.domain.userMessage
import io.fitplatform.shared.ServerLinks
import io.fitplatform.shared.friends.rememberTextSharer
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.watch_drop
import io.fitplatform.shared.resources.watch_line
import io.fitplatform.shared.resources.watch_make
import io.fitplatform.shared.resources.watch_new
import io.fitplatform.shared.resources.watch_off
import io.fitplatform.shared.resources.watch_on
import io.fitplatform.shared.resources.watch_place
import io.fitplatform.shared.resources.watch_send
import io.fitplatform.shared.resources.watch_share
import io.fitplatform.shared.resources.watch_text
import io.fitplatform.shared.resources.watch_title
import io.fitplatform.shared.ui.TestTags
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

data class SafetyLinkState(val token: String? = null, val busy: Boolean = false, val error: String? = null)

/** The page someone at home looks at: on as long as there is a link. */
class SafetyLinkViewModel(private val repo: SafetyRepository, private val settings: RecordSettings) : ViewModel() {
    private val _state = MutableStateFlow(SafetyLinkState(settings.safety))
    val state: StateFlow<SafetyLinkState> = _state.asStateFlow()

    /** Another phone may have made one, or taken it away. */
    fun look() {
        viewModelScope.launch { (repo.link() as? Outcome.Success)?.let { keep(it.value.token) } }
    }

    fun make() = change { makeLink() }
    fun drop() = change { dropLink() }

    private fun change(call: suspend SafetyRepository.() -> Outcome<SafetyLinkDto>) {
        if (_state.value.busy) return
        _state.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            when (val r = repo.call()) {
                is Outcome.Success -> keep(r.value.token)
                is Outcome.Failure -> _state.update { it.copy(busy = false, error = r.error.userMessage()) }
            }
        }
    }

    private fun keep(token: String?) {
        settings.safety = token
        _state.value = SafetyLinkState(token)
    }
}

/** Before the start: whether someone at home sees that you are out, and that you finished. */
@Composable
internal fun SafetyLinkRow(vm: SafetyLinkViewModel = koinViewModel()) {
    val s by vm.state.collectAsStateWithLifecycle()
    var open by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { vm.look() }
    FitRow(
        stringResource(Res.string.watch_title), Modifier.testTag(TestTags.SAFETY_LINK), remark = stringResource(Res.string.watch_line),
        value = stringResource(if (s.token == null) Res.string.watch_off else Res.string.watch_on), onClick = { open = true },
    )
    if (open) SafetyLinkSheet(s, vm) { open = false }
}

@Composable
private fun SafetyLinkSheet(s: SafetyLinkState, vm: SafetyLinkViewModel, onDismiss: () -> Unit) {
    val share = rememberTextSharer()
    val token = s.token
    val text = token?.let { stringResource(Res.string.watch_share, ServerLinks.watch(it)) }.orEmpty()
    FitSheet(
        stringResource(Res.string.watch_title), onDismiss = onDismiss,
        buttons = {
            if (token == null) FitPrimaryButton(stringResource(Res.string.watch_make), vm::make, Modifier.weight(1f).testTag(TestTags.SAFETY_LINK + "-make"), loading = s.busy)
            else FitPrimaryButton(stringResource(Res.string.watch_send), { share(text) }, Modifier.weight(1f).testTag(TestTags.SAFETY_LINK + "-send"))
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(Res.string.watch_text), style = MaterialTheme.typography.bodyLarge)
            SmallNote(stringResource(Res.string.watch_place))
            s.error?.let { SmallNote(it) }
            if (token != null) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FitSecondaryButton(stringResource(Res.string.watch_new), vm::make, Modifier.weight(1f), enabled = !s.busy, container = FitColors.Lifted)
                FitSecondaryButton(stringResource(Res.string.watch_drop), vm::drop, Modifier.weight(1f).testTag(TestTags.SAFETY_LINK + "-off"), enabled = !s.busy, container = FitColors.Lifted)
            }
        }
    }
}
