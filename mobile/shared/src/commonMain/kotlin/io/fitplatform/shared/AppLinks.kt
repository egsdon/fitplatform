package io.fitplatform.shared

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** How Garmin's sign-in ended, as the server's redirect says (docs/03-api-contracts.md §3.5). */
sealed interface GarminSignInResult {
    data object Connected : GarminSignInResult

    data class Failed(val reason: Reason) : GarminSignInResult

    enum class Reason { DENIED, EXPIRED, EXCHANGE_FAILED, PROVIDER_ERROR, NOT_CONFIGURED, UNKNOWN }
}

/**
 * Links into the app (`fitplatform://…`), handed over by each platform: Android's activity and iOS's `onOpenURL`.
 * Today there is one: the browser coming back from Garmin's sign-in.
 */
object AppLinks {
    const val SCHEME = "fitplatform"
    private const val GARMIN = "$SCHEME://integrations/garmin"

    private val _garmin = MutableStateFlow<GarminSignInResult?>(null)

    /** The latest Garmin sign-in result not yet shown. */
    val garmin: StateFlow<GarminSignInResult?> = _garmin.asStateFlow()

    /** True when [url] was a link this app understands. */
    fun handle(url: String): Boolean {
        val result = parseGarmin(url) ?: return false
        _garmin.value = result
        return true
    }

    fun garminShown() {
        _garmin.value = null
    }

    internal fun parseGarmin(url: String): GarminSignInResult? {
        if (!url.startsWith(GARMIN, ignoreCase = true)) return null
        val rest = url.substring(GARMIN.length)
        if (rest.isNotEmpty() && rest[0] != '?' && rest[0] != '/') return null
        val query = rest.substringAfter('?', "").split('&').filter { it.isNotEmpty() }.associate {
            it.substringBefore('=') to it.substringAfter('=', "")
        }
        return when (query["result"]) {
            "connected" -> GarminSignInResult.Connected
            else -> GarminSignInResult.Failed(
                when (query["reason"]) {
                    "denied" -> GarminSignInResult.Reason.DENIED
                    "expired" -> GarminSignInResult.Reason.EXPIRED
                    "exchange_failed" -> GarminSignInResult.Reason.EXCHANGE_FAILED
                    "provider_error" -> GarminSignInResult.Reason.PROVIDER_ERROR
                    "not_configured" -> GarminSignInResult.Reason.NOT_CONFIGURED
                    else -> GarminSignInResult.Reason.UNKNOWN
                },
            )
        }
    }
}
