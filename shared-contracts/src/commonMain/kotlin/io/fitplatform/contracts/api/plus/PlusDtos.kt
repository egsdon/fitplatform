package io.fitplatform.contracts.api.plus

import io.fitplatform.contracts.api.IsoInstantSerializer
import kotlin.time.Instant
import kotlinx.serialization.Serializable

enum class PlusStore { GOOGLE, APPLE }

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
) {
    companion object {
        /** The subscription's id in both stores. */
        const val PRODUCT = "plus_monthly"

        /** What the stores are asked to charge a month; the app shows the store's own price where it has one. */
        const val PRICE = "$1.99"
    }
}

/** `POST /me/plus`: Google's purchase token, or Apple's signed transaction. The server asks the store, or checks its signature. */
@Serializable
data class PlusPurchaseRequest(val store: PlusStore, val proof: String)
