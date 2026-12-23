package io.fitplatform.android

import android.app.Activity
import android.app.Application
import android.os.Bundle
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import io.fitplatform.contracts.api.plus.PlusPlan
import io.fitplatform.contracts.api.plus.PlusStore
import io.fitplatform.shared.plus.PlusOffer
import io.fitplatform.shared.plus.PlusShop
import io.fitplatform.shared.plus.Purchase
import io.fitplatform.shared.plus.Trial
import java.lang.ref.WeakReference
import kotlin.coroutines.resume
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import com.android.billingclient.api.Purchase as PlayPurchase

/** Plus in Google Play. The server checks each purchase with Google and tells it that it arrived. */
class PlayShop(private val app: Application) : PlusShop {
    override val store = PlusStore.GOOGLE
    override val manageUrl = "https://play.google.com/store/account/subscriptions?package=${app.packageName}"

    /** The purchase whose sheet is open. */
    private var buying: CompletableDeferred<Purchase>? = null
    private var front = WeakReference<Activity>(null)

    private val client by lazy {
        BillingClient.newBuilder(app)
            .setListener { result, purchases -> buying?.complete(outcome(result, purchases)) }
            .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
            .build()
    }

    init {
        // Google draws its sheet over whichever activity is in front.
        app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityResumed(activity: Activity) { front = WeakReference(activity) }
            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivityCreated(activity: Activity, state: Bundle?) = Unit
            override fun onActivityStarted(activity: Activity) = Unit
            override fun onActivityStopped(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) = Unit
        })
    }

    override suspend fun offers(): List<PlusOffer> = withContext(Dispatchers.Main) {
        sold().mapNotNull { s ->
            // The last phase is the one that goes on.
            val price = s.offer.pricingPhases.pricingPhaseList.lastOrNull() ?: return@mapNotNull null
            PlusOffer(s.plan, price.formattedPrice, price.priceAmountMicros / 1_000_000.0, Trial.of(s.offer.trial()))
        }
    }

    override suspend fun buy(plan: PlusPlan, account: String): Purchase = withContext(Dispatchers.Main) {
        val activity = front.get() ?: return@withContext Purchase.Failed
        val s = sold().firstOrNull { it.plan == plan } ?: return@withContext Purchase.Failed
        val params = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(listOf(BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(s.product).setOfferToken(s.offer.offerToken).build()))
            .setObfuscatedAccountId(account)
            .build()
        val answer = CompletableDeferred<Purchase>().also { buying = it }
        val opened = client.launchBillingFlow(activity, params)
        if (opened.responseCode != BillingClient.BillingResponseCode.OK) outcome(opened, null) else answer.await()
    }

    override suspend fun owned(): String? = withContext(Dispatchers.Main) {
        if (!connected()) return@withContext null
        suspendCancellableCoroutine { c ->
            client.queryPurchasesAsync(QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.SUBS).build()) { _, purchases ->
                if (c.isActive) c.resume(purchases.firstOrNull(::ours)?.purchaseToken)
            }
        }
    }

    private fun ours(p: PlayPurchase) = p.products.any { PlusPlan.of(it) != null } && p.purchaseState == PlayPurchase.PurchaseState.PURCHASED

    private fun outcome(result: BillingResult, purchases: List<PlayPurchase>?): Purchase = when (result.responseCode) {
        BillingClient.BillingResponseCode.OK -> purchases?.firstOrNull(::ours)?.let { Purchase.Done(it.purchaseToken) } ?: Purchase.Waiting
        BillingClient.BillingResponseCode.USER_CANCELED -> Purchase.Cancelled
        else -> Purchase.Failed
    }

    /** Each subscription and how it is sold to this person; empty where Google Play doesn't sell it, as on a phone without it. */
    private suspend fun sold(): List<Sold> {
        if (!connected()) return emptyList()
        val asked = QueryProductDetailsParams.newBuilder()
            .setProductList(PlusPlan.entries.map { QueryProductDetailsParams.Product.newBuilder().setProductId(it.product).setProductType(BillingClient.ProductType.SUBS).build() })
            .build()
        val products = suspendCancellableCoroutine<List<ProductDetails>> { c ->
            client.queryProductDetailsAsync(asked) { _, found -> if (c.isActive) c.resume(found.productDetailsList) }
        }
        return products.mapNotNull { p ->
            // Google lists only what this person may have: the one that starts free, else the plain plan.
            val offers = p.subscriptionOfferDetails.orEmpty()
            val offer = offers.firstOrNull { it.trial() != null } ?: offers.firstOrNull { it.offerId == null } ?: return@mapNotNull null
            Sold(PlusPlan.of(p.productId) ?: return@mapNotNull null, p, offer)
        }
    }

    private class Sold(val plan: PlusPlan, val product: ProductDetails, val offer: ProductDetails.SubscriptionOfferDetails)

    private fun ProductDetails.SubscriptionOfferDetails.trial(): String? = pricingPhases.pricingPhaseList.firstOrNull()?.takeIf { it.priceAmountMicros == 0L }?.billingPeriod

    private suspend fun connected(): Boolean {
        if (client.isReady) return true
        return suspendCancellableCoroutine { c ->
            client.startConnection(object : BillingClientStateListener {
                override fun onBillingSetupFinished(result: BillingResult) {
                    if (c.isActive) c.resume(result.responseCode == BillingClient.BillingResponseCode.OK)
                }

                // The next question connects again.
                override fun onBillingServiceDisconnected() {
                    if (c.isActive) c.resume(false)
                }
            })
        }
    }
}
