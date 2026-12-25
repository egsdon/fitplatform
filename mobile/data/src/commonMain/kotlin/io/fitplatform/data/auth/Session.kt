package io.fitplatform.data.auth

import com.russhwolf.settings.Settings
import io.fitplatform.contracts.api.ContractsJson
import io.fitplatform.contracts.api.auth.TokenResponse
import io.fitplatform.domain.SessionState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable

@Serializable
data class StoredTokens(
    val userId: String,
    val accessToken: String,
    val refreshToken: String,
)

/**
 * Secure persistence for the session tokens: Android Keystore-encrypted preferences,
 * iOS Keychain. Implementations must be safe to call from any thread.
 */
interface TokenStore {
    fun load(): StoredTokens?
    fun save(tokens: StoredTokens)
    fun clear()
}

/** Platform secure stores persist this single string. */
internal fun StoredTokens.encode(): String = ContractsJson.encodeToString(StoredTokens.serializer(), this)

internal fun decodeStoredTokens(raw: String): StoredTokens? =
    runCatching { ContractsJson.decodeFromString(StoredTokens.serializer(), raw) }.getOrNull()

/**
 * Single owner of the session state. The HTTP layer reports refreshed or rejected tokens here,
 * and repositories react to sign-out (e.g. by clearing cached personal data).
 */
class SessionManager(private val store: TokenStore, private val settings: Settings? = null) {
    private val signOutListeners = mutableListOf<() -> Unit>()

    private val _state = MutableStateFlow<SessionState>(
        store.load()?.let { SessionState.SignedIn(it.userId) } ?: SessionState.SignedOut,
    )
    val state: StateFlow<SessionState> = _state.asStateFlow()

    val currentUserId: String? get() = (state.value as? SessionState.SignedIn)?.userId

    fun tokens(): StoredTokens? = store.load()

    /** Shows the server that this phone was signed in before: [TokenResponse.deviceKey]. It stays when signing out. */
    val deviceKey: String? get() = settings?.getStringOrNull(DEVICE_KEY)

    fun remember(deviceKey: String?) {
        if (deviceKey != null) settings?.putString(DEVICE_KEY, deviceKey)
    }

    fun signedIn(tokens: StoredTokens) {
        store.save(tokens)
        _state.value = SessionState.SignedIn(tokens.userId)
    }

    fun tokensRefreshed(tokens: StoredTokens) = store.save(tokens)

    fun signedOut() {
        store.clear()
        _state.value = SessionState.SignedOut
        signOutListeners.forEach { it() }
    }

    fun onSignOut(listener: () -> Unit) {
        signOutListeners += listener
    }

    private companion object {
        const val DEVICE_KEY = "device_key"
    }
}
