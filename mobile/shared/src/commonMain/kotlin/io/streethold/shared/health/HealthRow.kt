package io.streethold.shared.health

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import io.streethold.designsystem.FitSwitchRow
import io.streethold.designsystem.RowsCard
import io.streethold.designsystem.SmallNote
import io.streethold.shared.UiText
import io.streethold.shared.resolve
import io.streethold.shared.resources.Res
import io.streethold.shared.resources.health_apple
import io.streethold.shared.resources.health_connect
import io.streethold.shared.resources.health_failed
import io.streethold.shared.resources.health_refused
import io.streethold.shared.resources.health_text
import io.streethold.shared.ui.TestTags
import io.streethold.shared.uiText
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

data class HealthState(val busy: Boolean = false, val problem: UiText? = null)

class HealthViewModel(private val book: HealthBook) : ViewModel() {
    val on: StateFlow<Boolean> = book.on
    val apple: Boolean get() = book.apple
    val available: Boolean get() = book.available
    private val _state = MutableStateFlow(HealthState())
    val state: StateFlow<HealthState> = _state.asStateFlow()

    fun allowed(yes: Boolean) = if (yes) work { book.connect() } else _state.update { HealthState(problem = uiText(Res.string.health_refused)) }

    fun off() = work { book.disconnect() }

    private fun work(block: suspend () -> Boolean) {
        if (_state.value.busy) return
        _state.value = HealthState(busy = true)
        viewModelScope.launch { _state.value = HealthState(problem = if (block()) null else uiText(Res.string.health_failed)) }
    }
}

/** The switch for the phone's health app; nothing where the phone has none. */
@Composable
internal fun HealthRow(vm: HealthViewModel = koinViewModel()) {
    if (!vm.available) return
    val on by vm.on.collectAsStateWithLifecycle()
    val s by vm.state.collectAsStateWithLifecycle()
    val ask = rememberHealthAccess(vm::allowed)
    RowsCard(
        listOf {
            FitSwitchRow(
                stringResource(if (vm.apple) Res.string.health_apple else Res.string.health_connect), on, { if (it) ask() else vm.off() }, Modifier.testTag(TestTags.HEALTH),
                remark = stringResource(Res.string.health_text), enabled = !s.busy,
            )
        },
        Modifier.padding(top = 10.dp),
    )
    s.problem?.let { SmallNote(it.resolve(), Modifier.padding(top = 8.dp)) }
}
