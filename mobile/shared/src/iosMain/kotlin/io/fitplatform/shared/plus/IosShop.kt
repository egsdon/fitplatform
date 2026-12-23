package io.fitplatform.shared.plus

import io.fitplatform.contracts.api.plus.PlusPlan
import io.fitplatform.contracts.api.plus.PlusStore
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

/** Apple's StoreKit, which only Swift can call: the app sets it as [IosShop.kit] before it starts (Store.swift). */
interface StoreKitShop {
    /** [done] gets the price as Apple writes it, as a number ("14.99"), and the length of a free trial this person can still have ("P1M"). */
    fun offer(product: String, done: (String?, String?, String?) -> Unit)

    /** [done] gets the signed transaction, or null and why: "cancelled", "waiting" or "failed". */
    fun buy(product: String, account: String, done: (String?, String?) -> Unit)

    /** The signed transaction of a subscription that runs. */
    fun owned(product: String, done: (String?) -> Unit)
}

class IosShop(private val kit: StoreKitShop) : PlusShop {
    override val store = PlusStore.APPLE
    override val manageUrl = "https://apps.apple.com/account/subscriptions"

    override suspend fun offers(): List<PlusOffer> = PlusPlan.entries.mapNotNull { plan ->
        ask<PlusOffer?> { done ->
            kit.offer(plan.product) { price, amount, trial ->
                val number = amount?.toDoubleOrNull()
                done(if (price == null || number == null) null else PlusOffer(plan, price, number, Trial.of(trial)))
            }
        }
    }

    override suspend fun buy(plan: PlusPlan, account: String): Purchase = ask { done ->
        kit.buy(plan.product, account) { proof, why ->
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

    override suspend fun owned(): String? = PlusPlan.entries.firstNotNullOfOrNull { plan -> ask<String?> { done -> kit.owned(plan.product, done) } }

    private suspend fun <T> ask(question: ((T) -> Unit) -> Unit): T = withContext(Dispatchers.Main) {
        suspendCancellableCoroutine { c -> question { if (c.isActive) c.resume(it) } }
    }

    companion object {
        /** `IosShop.companion.kit` in Swift. */
        var kit: StoreKitShop? = null
    }
}
