package io.fitplatform.shared.plus

import io.fitplatform.contracts.api.plus.PlusStore
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

/** Apple's StoreKit, which only Swift can call: the app sets it as [IosShop.kit] before it starts (Store.swift). */
interface StoreKitShop {
    fun price(product: String, done: (String?) -> Unit)

    /** [done] gets the signed transaction, or null and why: "cancelled", "waiting" or "failed". */
    fun buy(product: String, account: String, done: (String?, String?) -> Unit)

    /** The signed transaction of a subscription that runs. */
    fun owned(product: String, done: (String?) -> Unit)
}

class IosShop(private val kit: StoreKitShop) : PlusShop {
    override val store = PlusStore.APPLE
    override val manageUrl = "https://apps.apple.com/account/subscriptions"

    override suspend fun price(): String? = ask { done -> kit.price(PRODUCT, done) }

    override suspend fun buy(account: String): Purchase = ask { done ->
        kit.buy(PRODUCT, account) { proof, why ->
            done(
                when {
                    proof != null -> Purchase.Done(proof)
                    why == "cancelled" -> Purchase.Cancelled
                    why == "waiting" -> Purchase.Waiting
                    else -> Purchase.Failed
                },
            )
        }
    }

    override suspend fun owned(): String? = ask { done -> kit.owned(PRODUCT, done) }

    private suspend fun <T> ask(question: ((T) -> Unit) -> Unit): T = withContext(Dispatchers.Main) {
        suspendCancellableCoroutine { c -> question { if (c.isActive) c.resume(it) } }
    }

    companion object {
        private const val PRODUCT = io.fitplatform.contracts.api.plus.PlusDto.PRODUCT

        /** `IosShop.companion.kit` in Swift. */
        var kit: StoreKitShop? = null
    }
}
