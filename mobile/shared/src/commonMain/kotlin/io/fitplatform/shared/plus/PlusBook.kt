package io.fitplatform.shared.plus

import io.fitplatform.contracts.api.plus.PlusDto
import io.fitplatform.contracts.api.plus.PlusStore
import io.fitplatform.domain.AppError
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.PlusRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** How an attempt to buy ended. */
sealed interface Purchase {
    /** What the server checks with the store. */
    data class Done(val proof: String) : Purchase
    data object Cancelled : Purchase

    /** The store has not taken the money yet. */
    data object Waiting : Purchase
    data object Failed : Purchase
}

/** The phone's own store. */
interface PlusShop {
    val store: PlusStore

    /** Its price a month, as it writes it; null where it doesn't sell Plus. */
    suspend fun price(): String?

    /** [account] goes to the store with the purchase. */
    suspend fun buy(account: String): Purchase

    /** The proof of a subscription that runs, whichever phone it was bought on; null without one. */
    suspend fun owned(): String?

    /** Where it is cancelled. */
    val manageUrl: String
}

/** Whether Plus is on, and the way to its page from whatever needs it. */
class PlusBook(private val repo: PlusRepository, private val shop: PlusShop? = null) {
    private val _state = MutableStateFlow<PlusDto?>(null)
    val state: StateFlow<PlusDto?> = _state.asStateFlow()
    private val _asked = MutableStateFlow(false)

    /** Its page should open. */
    val asked: StateFlow<Boolean> = _asked.asStateFlow()

    /** [then] with Plus, or while nobody knows: the server has the last word. Its page without. */
    fun need(then: () -> Unit) {
        if (_state.value?.active == false) _asked.value = true else then()
    }

    fun shown() { _asked.value = false }

    /** Asks the server; one that ran out may have been renewed, which the store knows first. */
    suspend fun refresh() {
        val now = (repo.get() as? Outcome.Success)?.value ?: return
        _state.value = now
        if (!now.active) restore()
    }

    /** Looks for a subscription in the store. Null when it is on now, else why it isn't. */
    suspend fun restore(): AppError? {
        val proof = shop?.owned() ?: return AppError.NotFound
        return bought(proof)
    }

    suspend fun bought(proof: String): AppError? = when (val r = repo.bought(shop!!.store, proof)) {
        is Outcome.Success -> null.also { _state.value = r.value }
        is Outcome.Failure -> r.error
    }

    /** Signed out. */
    fun forget() {
        _state.value = null
        _asked.value = false
    }
}
