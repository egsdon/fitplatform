package io.fitplatform.shared.legal

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import io.fitplatform.contracts.api.account.Terms
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitIcons
import io.fitplatform.designsystem.FitPage
import io.fitplatform.designsystem.FitPrimaryButton
import io.fitplatform.designsystem.FitRow
import io.fitplatform.designsystem.FitTextButton
import io.fitplatform.designsystem.MessageBanner
import io.fitplatform.designsystem.RowsCard
import io.fitplatform.designsystem.SkyHills
import io.fitplatform.designsystem.SmallNote
import io.fitplatform.designsystem.part
import io.fitplatform.domain.AccountRepository
import io.fitplatform.domain.AuthRepository
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.ReminderSettings
import io.fitplatform.domain.userMessage
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.agree_go
import io.fitplatform.shared.resources.agree_health
import io.fitplatform.shared.resources.agree_terms
import io.fitplatform.shared.resources.agree_title
import io.fitplatform.shared.resources.legal_health
import io.fitplatform.shared.resources.legal_privacy
import io.fitplatform.shared.resources.legal_rules
import io.fitplatform.shared.resources.legal_terms
import io.fitplatform.shared.resources.profile_sign_out
import io.fitplatform.shared.ui.SkyTitle
import io.fitplatform.shared.ui.SkyTop
import io.fitplatform.shared.ui.TestTags
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

/** Whether the terms are still to be agreed to: by a new account, and by everyone when they change. */
class TermsBook(private val settings: ReminderSettings, private val accounts: AccountRepository) {
    private val _due = MutableStateFlow(false)
    val due: StateFlow<Boolean> = _due.asStateFlow()
    private val agreed: Boolean get() = settings.termsAgreed() >= Terms.VERSION

    /** [new]: an account made just now, which can't have agreed yet. Without the server nobody is held up. */
    suspend fun check(new: Boolean) {
        if (agreed) return
        if (new) {
            _due.value = true
            return
        }
        val account = (accounts.get() as? Outcome.Success)?.value ?: return
        if (account.termsVersion >= Terms.VERSION) settings.setTermsAgreed(account.termsVersion) else _due.value = true
    }

    suspend fun agree(): Outcome<Unit> = when (val r = accounts.agree(Terms.VERSION)) {
        is Outcome.Success -> {
            settings.setTermsAgreed(r.value.termsVersion)
            _due.value = false
            Outcome.Success(Unit)
        }
        is Outcome.Failure -> r
    }

    fun forget() {
        settings.setTermsAgreed(0)
        _due.value = false
    }
}

data class AgreeState(val busy: Boolean = false, val error: String? = null)

class AgreeViewModel(private val book: TermsBook, private val auth: AuthRepository) : ViewModel() {
    private val _state = MutableStateFlow(AgreeState())
    val state: StateFlow<AgreeState> = _state.asStateFlow()

    fun agree() {
        if (_state.value.busy) return
        _state.value = AgreeState(busy = true)
        viewModelScope.launch {
            val r = book.agree()
            _state.update { AgreeState(error = (r as? Outcome.Failure)?.error?.userMessage()) }
        }
    }

    fun leave() {
        viewModelScope.launch { auth.logout() }
    }
}

/** Two things to say yes to, apart: the terms, and the use of health data. */
@Composable
fun AgreeScreen() {
    val vm = koinViewModel<AgreeViewModel>()
    val s by vm.state.collectAsStateWithLifecycle()
    var terms by rememberSaveable { mutableStateOf(false) }
    var health by rememberSaveable { mutableStateOf(false) }
    val open = rememberServerPages()
    FitPage(
        sky = true,
        top = { SkyTop(hills = SkyHills.plain(), room = 150.dp) { SkyTitle(stringResource(Res.string.agree_title)) } },
        bar = {},
    ) {
        part(key = "yes") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Yes(stringResource(Res.string.agree_terms), terms, Modifier.testTag(TestTags.AGREE_TERMS)) { terms = it }
                Yes(stringResource(Res.string.agree_health), health, Modifier.testTag(TestTags.AGREE_HEALTH)) { health = it }
            }
        }
        part(key = "read", top = 18.dp) {
            RowsCard(
                listOf(
                    { FitRow(stringResource(Res.string.legal_terms), onClick = { open(Terms.TERMS) }) },
                    { FitRow(stringResource(Res.string.legal_privacy), onClick = { open(Terms.PRIVACY) }) },
                    { FitRow(stringResource(Res.string.legal_rules), onClick = { open(Terms.RULES) }) },
                ),
            )
            SmallNote(stringResource(Res.string.legal_health), Modifier.padding(top = 12.dp))
        }
        part(key = "go", top = 22.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                s.error?.let { MessageBanner(it, isError = true) }
                FitPrimaryButton(stringResource(Res.string.agree_go), vm::agree, Modifier.fillMaxWidth().testTag(TestTags.AGREE_GO), enabled = terms && health, loading = s.busy)
                FitTextButton(stringResource(Res.string.profile_sign_out), vm::leave, Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun Yes(text: String, on: Boolean, modifier: Modifier, onChange: (Boolean) -> Unit) {
    Row(
        modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).background(FitColors.Raised).toggleable(on, role = Role.Checkbox, onValueChange = onChange).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        val mark = Modifier.size(28.dp).clip(CircleShape)
        Box(if (on) mark.background(FitColors.Accent) else mark.border(2.dp, FitColors.Muted, CircleShape), contentAlignment = Alignment.Center) {
            if (on) Icon(FitIcons.Check, null, Modifier.size(18.dp), tint = FitColors.Ground)
        }
        Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
    }
}
