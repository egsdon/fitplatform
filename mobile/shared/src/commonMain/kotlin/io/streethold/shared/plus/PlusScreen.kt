package io.streethold.shared.plus

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import io.streethold.contracts.api.account.Terms
import io.streethold.contracts.api.plus.PlusDto
import io.streethold.contracts.api.plus.PlusPlan
import io.streethold.contracts.api.plus.PlusStore
import io.streethold.designsystem.FitColors
import io.streethold.designsystem.FitIcons
import io.streethold.designsystem.FitPage
import io.streethold.designsystem.FitPrimaryButton
import io.streethold.designsystem.FitRow
import io.streethold.designsystem.FitTextButton
import io.streethold.designsystem.RowsCard
import io.streethold.designsystem.SkyHills
import io.streethold.designsystem.SmallNote
import io.streethold.designsystem.part
import io.streethold.domain.AppError
import io.streethold.domain.userMessage
import io.streethold.shared.Dates
import io.streethold.shared.UiText
import io.streethold.shared.legal.rememberServerPages
import io.streethold.shared.reminders.rememberAskToNotify
import io.streethold.shared.resolve
import io.streethold.shared.resources.Res
import io.streethold.shared.resources.count_months
import io.streethold.shared.resources.count_weeks
import io.streethold.shared.resources.plus_a_month
import io.streethold.shared.resources.plus_a_year
import io.streethold.shared.resources.plus_after_trial
import io.streethold.shared.resources.plus_change
import io.streethold.shared.resources.plus_ends
import io.streethold.shared.resources.plus_failed
import io.streethold.shared.resources.plus_free
import io.streethold.shared.resources.plus_friends_free
import io.streethold.shared.resources.plus_get
import io.streethold.shared.resources.plus_gift_until
import io.streethold.shared.resources.plus_in_apple
import io.streethold.shared.resources.plus_in_google
import io.streethold.shared.resources.plus_keep
import io.streethold.shared.resources.plus_live
import io.streethold.shared.resources.plus_live_line
import io.streethold.shared.resources.plus_loops
import io.streethold.shared.resources.plus_loops_line
import io.streethold.shared.resources.plus_monthly
import io.streethold.shared.resources.plus_none
import io.streethold.shared.resources.plus_not_sold
import io.streethold.shared.resources.plus_prices
import io.streethold.shared.resources.plus_privacy
import io.streethold.shared.resources.plus_ranks
import io.streethold.shared.resources.plus_ranks_line
import io.streethold.shared.resources.plus_renews
import io.streethold.shared.resources.plus_restore
import io.streethold.shared.resources.plus_saves
import io.streethold.shared.resources.plus_self
import io.streethold.shared.resources.plus_self_line
import io.streethold.shared.resources.plus_terms
import io.streethold.shared.resources.plus_territory
import io.streethold.shared.resources.plus_territory_line
import io.streethold.shared.resources.plus_title
import io.streethold.shared.resources.plus_trial_until
import io.streethold.shared.resources.plus_try
import io.streethold.shared.resources.plus_until
import io.streethold.shared.resources.plus_waiting
import io.streethold.shared.resources.plus_yearly
import io.streethold.shared.resources.trophy_days_count
import io.streethold.shared.ui.BackButton
import io.streethold.shared.ui.SkyLineText
import io.streethold.shared.ui.SkyTitle
import io.streethold.shared.ui.SkyTop
import io.streethold.shared.ui.TestTags
import io.streethold.shared.uiText
import kotlin.time.Clock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlinx.datetime.todayIn
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

data class PlusState(
    /** What the store sells; empty where it doesn't. */
    val offers: List<PlusOffer> = emptyList(),
    val picked: PlusPlan = PlusPlan.YEARLY,
    val looked: Boolean = false,
    val busy: Boolean = false,
    val message: UiText? = null,
) {
    val offer: PlusOffer? get() = offers.firstOrNull { it.plan == picked } ?: offers.firstOrNull()
}

class PlusViewModel(private val book: PlusBook, private val shop: PlusShop? = null) : ViewModel() {
    val plus: StateFlow<PlusDto?> = book.state
    private val _state = MutableStateFlow(PlusState())
    val state: StateFlow<PlusState> = _state.asStateFlow()
    fun manageUrl(): String? = plus.value?.manageUrl(shop)

    init {
        viewModelScope.launch { book.refresh() }
        viewModelScope.launch {
            val offers = shop?.offers().orEmpty().sortedBy { it.plan }
            _state.update { it.copy(offers = offers, looked = true) }
        }
    }

    fun pick(plan: PlusPlan) = _state.update { it.copy(picked = plan) }

    fun buy() = work {
        val plan = _state.value.offer?.plan ?: return@work null
        when (val p = shop?.buy(plan, book.state.value?.account ?: return@work null)) {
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
    val page = rememberServerPages()
    fun open(url: String) { runCatching { links.openUri(url) } }
    val p = plus
    // A trial just began: its reminder needs the phone's leave.
    val ask = rememberAskToNotify { }
    var before by remember { mutableStateOf<PlusDto?>(null) }
    LaunchedEffect(p) {
        if (before?.active == false && p?.active == true && p.trial) ask()
        before = p
    }
    FitPage(
        sky = true,
        top = {
            SkyTop(hills = SkyHills.plain(), room = 120.dp) {
                SkyTitle(stringResource(Res.string.plus_title))
                fun price(plan: PlusPlan) = s.offers.firstOrNull { it.plan == plan }?.price ?: plan.price
                val price = stringResource(Res.string.plus_prices, price(PlusPlan.MONTHLY), price(PlusPlan.YEARLY))
                SkyLineText(
                    when {
                        p?.active == true -> p.words() ?: price
                        else -> price
                    },
                )
            }
        },
        bar = { BackButton(onBack) },
    ) {
        val manage = p?.let { vm.manageUrl() }
        if (manage != null) part(key = "yours") {
            RowsCard(
                listOf {
                    FitRow(
                        stringResource(Res.string.plus_change), Modifier.testTag(TestTags.PLUS_CHANGE),
                        remark = stringResource(if (p.store == PlusStore.APPLE) Res.string.plus_in_apple else Res.string.plus_in_google), onClick = { open(manage) },
                    )
                },
            )
            p.lastDay()?.let { SmallNote(stringResource(Res.string.plus_keep, it), Modifier.fillMaxWidth().padding(top = 12.dp), align = TextAlign.Center) }
        }
        part(key = "inside", top = if (manage != null) 28.dp else 0.dp) {
            RowsCard(
                listOf(
                    { FitRow(stringResource(Res.string.plus_territory), remark = stringResource(Res.string.plus_territory_line), icon = FitIcons.Map) },
                    { FitRow(stringResource(Res.string.plus_loops), remark = stringResource(Res.string.plus_loops_line), icon = FitIcons.Road) },
                    { FitRow(stringResource(Res.string.plus_ranks), remark = stringResource(Res.string.plus_ranks_line), icon = FitIcons.Medal) },
                    { FitRow(stringResource(Res.string.plus_self), remark = stringResource(Res.string.plus_self_line), icon = FitIcons.Activity) },
                    { FitRow(stringResource(Res.string.plus_live), remark = stringResource(Res.string.plus_live_line), icon = FitIcons.Heart) },
                ),
                Modifier.testTag(TestTags.PLUS),
            )
            SmallNote(stringResource(Res.string.plus_friends_free), Modifier.fillMaxWidth().padding(top = 12.dp), align = TextAlign.Center)
        }
        if (p == null) return@FitPage
        part(key = "buy", top = 22.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val offer = s.offer
                when {
                    p.active -> Unit
                    offer != null -> {
                        val saves = s.offers.yearSaves()
                        Column(Modifier.selectableGroup().padding(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            s.offers.forEach { PlanCard(it, it == offer, saves.takeIf { _ -> it.plan == PlusPlan.YEARLY }) { vm.pick(it.plan) } }
                        }
                        val trial = offer.trial
                        FitPrimaryButton(
                            if (trial == null) stringResource(Res.string.plus_get) else stringResource(Res.string.plus_try, trial.words()),
                            vm::buy,
                            Modifier.fillMaxWidth().testTag(TestTags.PLUS_GET),
                            loading = s.busy,
                        )
                        val a = offer.priceWords()
                        SmallNote(
                            if (trial == null) stringResource(Res.string.plus_renews, a)
                            else stringResource(Res.string.plus_after_trial, Dates.dayMonth(trial.endsOn(Clock.System.todayIn(TimeZone.currentSystemDefault()))).resolve(), a),
                            Modifier.fillMaxWidth(),
                            align = TextAlign.Center,
                        )
                        FitTextButton(stringResource(Res.string.plus_restore), vm::restore, Modifier.fillMaxWidth())
                    }
                    s.looked -> SmallNote(stringResource(Res.string.plus_not_sold), Modifier.fillMaxWidth(), align = TextAlign.Center)
                }
                s.message?.let { SmallNote(it.resolve(), Modifier.fillMaxWidth(), align = TextAlign.Center) }
                if (!p.free) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                    FitTextButton(stringResource(Res.string.plus_terms), { page(Terms.TERMS) })
                    FitTextButton(stringResource(Res.string.plus_privacy), { page(Terms.PRIVACY) })
                }
            }
        }
    }
}

/** The day it is paid or given to. */
@Composable
private fun PlusDto.lastDay(): String? = until?.let { Dates.dayMonth(it.toLocalDateTime(TimeZone.currentSystemDefault()).date).resolve() }

/** How someone has Plus: free, tried, given or paid, and until when. */
@Composable
internal fun PlusDto.words(): String? {
    if (free) return stringResource(Res.string.plus_free)
    val day = lastDay() ?: return null
    val giver = giftFrom
    return when {
        trial -> stringResource(Res.string.plus_trial_until, day)
        giver != null -> stringResource(Res.string.plus_gift_until, day, giver)
        store != null -> stringResource(Res.string.plus_until, day)
        else -> stringResource(Res.string.plus_ends, day)
    }
}

@Composable
private fun PlusOffer.priceWords(): String = stringResource(if (plan == PlusPlan.YEARLY) Res.string.plus_a_year else Res.string.plus_a_month, price)

/** "1 month". */
@Composable
private fun Trial.words(): String = pluralStringResource(
    when (unit) {
        DateTimeUnit.MONTH -> Res.plurals.count_months
        DateTimeUnit.WEEK -> Res.plurals.count_weeks
        else -> Res.plurals.trophy_days_count
    },
    count, count,
)

/** One way to pay, to pick. */
@Composable
private fun PlanCard(offer: PlusOffer, on: Boolean, saves: Int?, onPick: () -> Unit) {
    val shape = MaterialTheme.shapes.large
    Row(
        Modifier.fillMaxWidth().clip(shape).background(FitColors.Raised)
            .border(2.dp, if (on) FitColors.Accent else Color.Transparent, shape)
            .selectable(on, role = Role.RadioButton, onClick = onPick)
            .testTag(TestTags.plusPlan(offer.plan.product)).padding(horizontal = 18.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(if (offer.plan == PlusPlan.YEARLY) Res.string.plus_yearly else Res.string.plus_monthly), style = MaterialTheme.typography.titleMedium)
            if (saves != null) Text(stringResource(Res.string.plus_saves, saves), style = MaterialTheme.typography.bodySmall, color = FitColors.Accent)
        }
        Text(offer.priceWords(), style = MaterialTheme.typography.titleMedium)
    }
}
