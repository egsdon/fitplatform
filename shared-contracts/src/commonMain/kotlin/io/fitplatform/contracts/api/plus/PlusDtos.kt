package io.fitplatform.contracts.api.plus

import io.fitplatform.contracts.api.IsoInstantSerializer
import kotlin.time.Instant
import kotlinx.serialization.Serializable

enum class PlusStore { GOOGLE, APPLE }

/** How it is paid. [product] is the subscription's id in both stores, [price] what they are asked to charge; the app shows the store's own. */
enum class PlusPlan(val product: String, val price: String) {
    YEARLY("plus_yearly", "$14.99"),
    MONTHLY("plus_monthly", "$1.99"),
    ;

    companion object {
        fun of(product: String?): PlusPlan? = entries.firstOrNull { it.product == product }
    }
}

/**
 * FitPlatform Plus: racing yourself, live runs, relays, bets, segments and the treasure run. Whoever starts something pays;
 * friends join in for free.
 */
@Serializable
data class PlusDto(
    /** Everything is unlocked for you. */
    val active: Boolean,
    /** This server asks nobody to pay. */
    val free: Boolean = false,
    /** Paid until then; it renews by itself unless cancelled in the store. */
    @Serializable(with = IsoInstantSerializer::class) val until: Instant? = null,
    val store: PlusStore? = null,
    /** Told to the store with a purchase, so that it counts for this account only. */
    val account: String = "",
    /** The free start of a subscription runs, to [until]. */
    val trial: Boolean = false,
    /** Who gave it to you, when it is a present from a friend. */
    val giftFrom: String? = null,
    /** The friends you can give [GIFT_DAYS] days to now. */
    val giveTo: List<String> = emptyList(),
) {
    companion object {
        const val GIFT_DAYS = 30
    }
}

/** `POST /me/plus/gifts` */
@Serializable
data class PlusGiftRequest(val friendId: String)

/** `POST /me/plus`: Google's purchase token, or Apple's signed transaction. The server asks the store, or checks its signature. */
@Serializable
data class PlusPurchaseRequest(val store: PlusStore, val proof: String)
