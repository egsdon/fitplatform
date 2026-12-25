package io.streethold.shared.plus

import io.streethold.contracts.api.plus.PlusDto
import io.streethold.contracts.api.plus.PlusPlan
import io.streethold.contracts.api.plus.PlusStore
import io.streethold.domain.AppError
import io.streethold.domain.Outcome
import io.streethold.domain.PlusRepository
import io.streethold.domain.ReminderSettings
import io.streethold.shared.reminders.MorningReminders
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime

/** How an attempt to buy ended. */
sealed interface Purchase {
    /** What the server checks with the store. */
    data class Done(val proof: String) : Purchase
    data object Cancelled : Purchase

    /** The store has not taken the money yet. */
    data object Waiting : Purchase
    data object Failed : Purchase
}

/** Free days, weeks or months before the first payment. */
data class Trial(val count: Int, val unit: DateTimeUnit.DateBased) {
    fun endsOn(start: LocalDate): LocalDate = start.plus(count, unit)

    companion object {
        /** From the way the stores write a length: P1M, P2W, P30D, P4W2D. Null for none, or one it can't read. */
        fun of(iso: String?): Trial? {
            val p = iso?.let { runCatching { DatePeriod.parse(it) }.getOrNull() } ?: return null
            val months = p.years * 12 + p.months
            return when {
                months > 0 && p.days == 0 -> Trial(months, DateTimeUnit.MONTH)
                months > 0 || p.days <= 0 -> null
                p.days % 7 == 0 -> Trial(p.days / 7, DateTimeUnit.WEEK)
                else -> Trial(p.days, DateTimeUnit.DAY)
            }
        }
    }
}

/** What the store asks [plan] for: [price] as it writes it, [amount] as a number, and a [trial] where this person can still have one. */
data class PlusOffer(val plan: PlusPlan, val price: String, val amount: Double, val trial: Trial? = null)

/** By how many whole percent a year is cheaper than twelve months; null when it isn't, or one of them isn't sold. */
fun List<PlusOffer>.yearSaves(): Int? {
    val year = firstOrNull { it.plan == PlusPlan.YEARLY }?.amount ?: return null
    val months = 12 * (firstOrNull { it.plan == PlusPlan.MONTHLY }?.amount ?: return null)
    return if (months <= 0) null else ((1 - year / months) * 100).toInt().takeIf { it > 0 }
}

/** The day a free trial ends, once it is close. */
fun PlusDto.trialLastDay(now: Instant, zone: TimeZone): LocalDate? =
    until?.takeIf { active && trial && it - now <= MorningReminders.TRIAL_NOTICE_DAYS.days }?.toLocalDateTime(zone)?.date

/** The phone's own store. */
interface PlusShop {
    val store: PlusStore

    /** What it sells to this person; empty where it doesn't sell Plus. */
    suspend fun offers(): List<PlusOffer>

    /** With the free trial where there is one. [account] goes to the store with the purchase. */
    suspend fun buy(plan: PlusPlan, account: String): Purchase

    /** The proof of a subscription that runs, whichever phone it was bought on; null without one. */
    suspend fun owned(): String?

    /** Where it is cancelled. */
    val manageUrl: String
}

/** Where a subscription is changed or cancelled: in the store it was bought in, also on a phone that has the other one. Null without a subscription. */
fun PlusDto.manageUrl(shop: PlusShop?): String? = when {
    store == null || !active -> null
    shop?.store == store -> shop?.manageUrl
    store == PlusStore.APPLE -> "https://apps.apple.com/account/subscriptions"
    else -> "https://play.google.com/store/account/subscriptions"
}

/** Whether Plus is on, and the way to its page from whatever needs it. */
class PlusBook(
    private val repo: PlusRepository,
    private val shop: PlusShop? = null,
    private val settings: ReminderSettings? = null,
    /** A trial began, ended or moved: its reminder too. */
    private val onTrial: suspend () -> Unit = {},
) {
    private val _state = MutableStateFlow<PlusDto?>(null)
    val state: StateFlow<PlusDto?> = _state.asStateFlow()
    private val _locked = MutableStateFlow(settings?.plusLocked() == true)

    /** Whether what needs Plus is closed: as it was the last time, until the server answers. Open while nobody knows: the server has the last word. */
    val locked: StateFlow<Boolean> = _locked.asStateFlow()
    private val _asked = MutableStateFlow(false)

    /** Its page should open. */
    val asked: StateFlow<Boolean> = _asked.asStateFlow()

    private val _gift = MutableStateFlow<String?>(null)

    /** Who gave you Plus, until that was seen. */
    val gift: StateFlow<String?> = _gift.asStateFlow()

    fun open() { _asked.value = true }

    /** [then], or Plus's page while it is [locked]. */
    fun need(then: () -> Unit) {
        if (_locked.value) _asked.value = true else then()
    }

    fun shown() { _asked.value = false }

    /** Asks the server; one that ran out may have been renewed, which the store knows first. */
    suspend fun refresh() {
        val now = (repo.get() as? Outcome.Success)?.value ?: return
        set(now)
        if (!now.active) restore()
    }

    /** Looks for a subscription in the store. Null when it is on now, else why it isn't. */
    suspend fun restore(): AppError? {
        val proof = shop?.owned() ?: return AppError.NotFound
        return bought(proof)
    }

    suspend fun bought(proof: String): AppError? = when (val r = repo.bought(shop!!.store, proof)) {
        is Outcome.Success -> null.also { set(r.value) }
        is Outcome.Failure -> r.error
    }

    /** A month of Plus for a friend. Null when it worked. */
    suspend fun give(friendId: String): AppError? = when (val r = repo.give(friendId)) {
        is Outcome.Success -> null.also { set(r.value) }
        is Outcome.Failure -> r.error
    }

    private suspend fun set(plus: PlusDto) {
        _state.value = plus
        lock(!plus.active)
        _gift.value = plus.giftFrom?.takeIf { plus.key() != settings?.giftSeen() }
        val ends = plus.until?.takeIf { plus.active && plus.trial }
        if (settings != null && settings.trialEnds() != ends) {
            settings.setTrialEnds(ends)
            onTrial()
        }
    }

    fun giftSeen() {
        _state.value?.let { settings?.seeGift(it.key()) }
        _gift.value = null
    }

    private fun lock(on: Boolean) {
        if (_locked.value == on) return
        _locked.value = on
        settings?.setPlusLocked(on)
    }

    private fun PlusDto.key() = "$giftFrom|$until"

    /** Signed out. */
    fun forget() {
        _state.value = null
        _gift.value = null
        settings?.setTrialEnds(null)
        lock(false)
        _asked.value = false
    }
}
