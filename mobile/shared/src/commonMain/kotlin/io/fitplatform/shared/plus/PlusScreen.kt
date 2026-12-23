package io.fitplatform.shared.plus

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import io.fitplatform.contracts.api.plus.PlusDto
import io.fitplatform.designsystem.FitIcons
import io.fitplatform.designsystem.FitPage
import io.fitplatform.designsystem.FitPrimaryButton
import io.fitplatform.designsystem.FitRow
import io.fitplatform.designsystem.FitTextButton
import io.fitplatform.designsystem.RowsCard
import io.fitplatform.designsystem.SkyHills
import io.fitplatform.designsystem.SmallNote
import io.fitplatform.designsystem.part
import io.fitplatform.domain.AppError
import io.fitplatform.domain.userMessage
import io.fitplatform.shared.Dates
import io.fitplatform.shared.UiText
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.plus_bets
import io.fitplatform.shared.resources.plus_bets_line
import io.fitplatform.shared.resources.plus_failed
import io.fitplatform.shared.resources.plus_free
import io.fitplatform.shared.resources.plus_friends_free
import io.fitplatform.shared.resources.plus_get
import io.fitplatform.shared.resources.plus_live
import io.fitplatform.shared.resources.plus_live_line
import io.fitplatform.shared.resources.plus_manage
import io.fitplatform.shared.resources.plus_none
import io.fitplatform.shared.resources.plus_not_sold
import io.fitplatform.shared.resources.plus_on
import io.fitplatform.shared.resources.plus_price
import io.fitplatform.shared.resources.plus_privacy
import io.fitplatform.shared.resources.plus_relay
import io.fitplatform.shared.resources.plus_relay_line
import io.fitplatform.shared.resources.plus_renews
import io.fitplatform.shared.resources.plus_restore
import io.fitplatform.shared.resources.plus_segments
import io.fitplatform.shared.resources.plus_segments_line
import io.fitplatform.shared.resources.plus_self
import io.fitplatform.shared.resources.plus_self_line
import io.fitplatform.shared.resources.plus_terms
import io.fitplatform.shared.resources.plus_title
import io.fitplatform.shared.resources.plus_treasure
import io.fitplatform.shared.resources.plus_treasure_line
import io.fitplatform.shared.resources.plus_until
import io.fitplatform.shared.resources.plus_waiting
import io.fitplatform.shared.ui.BackButton
import io.fitplatform.shared.ui.SkyLineText
import io.fitplatform.shared.ui.SkyTitle
import io.fitplatform.shared.ui.SkyTop
import io.fitplatform.shared.ui.TestTags
import io.fitplatform.shared.uiText
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

data class PlusState(
    /** The store's price; null where it isn't sold. */
    val price: String? = null,
    val looked: Boolean = false,
    val busy: Boolean = false,
    val message: UiText? = null,
)

class PlusViewModel(private val book: PlusBook, private val shop: PlusShop? = null) : ViewModel() {
    val plus: StateFlow<PlusDto?> = book.state
    private val _state = MutableStateFlow(PlusState())
    val state: StateFlow<PlusState> = _state.asStateFlow()
    val manageUrl: String? get() = shop?.manageUrl

    init {
        viewModelScope.launch { book.refresh() }
        viewModelScope.launch {
            val price = shop?.price()
            _state.update { it.copy(price = price, looked = true) }
        }
    }

    fun buy() = work {
        when (val p = shop?.buy(book.state.value?.account ?: return@work null)) {
            is Purchase.Done -> book.bought(p.proof)?.let { UiText.Plain(it.userMessage()) }
            Purchase.Waiting -> uiText(Res.string.plus_waiting)
            Purchase.Failed -> uiText(Res.string.plus_failed)
            Purchase.Cancelled, null -> null
        }
    }

    fun restore() = work {
        when (val e = book.restore()) {
            null -> null
            AppError.NotFound -> uiText(Res.string.plus_none)
            else -> UiText.Plain(e.userMessage())
        }
    }

    private fun work(block: suspend () -> UiText?) {
        if (_state.value.busy) return
        _state.update { it.copy(busy = true, message = null) }
        viewModelScope.launch {
            val message = block()
            _state.update { it.copy(busy = false, message = message) }
        }
    }
}

/** What Plus has in it, what it costs, and the way to get it, keep it or stop it. */
@Composable
fun PlusScreen(onBack: () -> Unit) {
    val vm = koinViewModel<PlusViewModel>()
    val plus by vm.plus.collectAsStateWithLifecycle()
    val s by vm.state.collectAsStateWithLifecycle()
    val links = LocalUriHandler.current
    fun open(url: String) { runCatching { links.openUri(url) } }
    val p = plus
    FitPage(
        sky = true,
        top = {
            SkyTop(hills = SkyHills.plain(), room = 120.dp) {
                SkyTitle(stringResource(Res.string.plus_title))
                val price = stringResource(Res.string.plus_price, s.price ?: PlusDto.PRICE)
                SkyLineText(
                    when {
                        p?.free == true -> stringResource(Res.string.plus_free)
                        p?.active == true -> p.until?.let { stringResource(Res.string.plus_until, Dates.dayMonth(it.toLocalDateTime(TimeZone.currentSystemDefault()).date).resolve()) } ?: stringResource(Res.string.plus_on)
                        else -> price
                    },
                )
            }
        },
        bar = { BackButton(onBack) },
    ) {
        part(key = "inside") {
            RowsCard(
                listOf(
                    { FitRow(stringResource(Res.string.plus_self), remark = stringResource(Res.string.plus_self_line), icon = FitIcons.Activity) },
                    { FitRow(stringResource(Res.string.plus_live), remark = stringResource(Res.string.plus_live_line), icon = FitIcons.Heart) },
                    { FitRow(stringResource(Res.string.plus_relay), remark = stringResource(Res.string.plus_relay_line), icon = FitIcons.TurnRight) },
                    { FitRow(stringResource(Res.string.plus_segments), remark = stringResource(Res.string.plus_segments_line), icon = FitIcons.Straight) },
                    { FitRow(stringResource(Res.string.plus_bets), remark = stringResource(Res.string.plus_bets_line), icon = FitIcons.Check) },
                    { FitRow(stringResource(Res.string.plus_treasure), remark = stringResource(Res.string.plus_treasure_line), icon = FitIcons.Medal) },
                ),
                Modifier.testTag(TestTags.PLUS),
            )
            SmallNote(stringResource(Res.string.plus_friends_free), Modifier.fillMaxWidth().padding(top = 12.dp), align = TextAlign.Center)
        }
        if (p == null) return@FitPage
        part(key = "buy", top = 22.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val price = s.price
                when {
                    p.active -> if (p.store != null) vm.manageUrl?.let { url -> FitTextButton(stringResource(Res.string.plus_manage), { open(url) }, Modifier.fillMaxWidth()) }
                    price != null -> {
                        FitPrimaryButton(stringResource(Res.string.plus_get, price), vm::buy, Modifier.fillMaxWidth().testTag(TestTags.PLUS_GET), loading = s.busy)
                        SmallNote(stringResource(Res.string.plus_renews), Modifier.fillMaxWidth(), align = TextAlign.Center)
                        FitTextButton(stringResource(Res.string.plus_restore), vm::restore, Modifier.fillMaxWidth())
                    }
                    s.looked -> SmallNote(stringResource(Res.string.plus_not_sold), Modifier.fillMaxWidth(), align = TextAlign.Center)
                }
                s.message?.let { SmallNote(it.resolve(), Modifier.fillMaxWidth(), align = TextAlign.Center) }
                if (!p.free) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                    FitTextButton(stringResource(Res.string.plus_terms), { open(TERMS) })
                    FitTextButton(stringResource(Res.string.plus_privacy), { open(PRIVACY) })
                }
            }
        }
    }
}

private const val LEGAL = "https://github.com/egsdon/fitplatform/blob/main/docs/legal"
private const val TERMS = "$LEGAL/terms.md"
private const val PRIVACY = "$LEGAL/privacy-policy.md"
