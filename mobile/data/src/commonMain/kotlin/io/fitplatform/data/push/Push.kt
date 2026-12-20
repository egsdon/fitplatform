package io.fitplatform.data.push

import io.fitplatform.contracts.api.push.PushDeviceDto
import io.fitplatform.contracts.api.push.PushPlatform
import io.fitplatform.data.api.FitApi
import io.fitplatform.data.auth.SessionManager
import io.fitplatform.data.repository.apiCall
import io.fitplatform.domain.ActivityRepository
import io.fitplatform.domain.OfflineCopies
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.SessionState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.seconds

/** Android or iOS: the platform whose push service gave the address. */
internal expect val pushPlatform: PushPlatform

/**
 * This phone's push address, once Firebase (Android) or Apple (iOS) hands it over. Stays empty on a build without
 * push set up (docs/06-your-part.md, item 8): then nothing is registered, and the app refreshes when opened, as always.
 */
class PushTokens {
    private val _token = MutableStateFlow<String?>(null)
    val token: StateFlow<String?> = _token.asStateFlow()

    fun update(token: String) {
        _token.value = token
    }
}

/**
 * Tells the server this phone's push address whenever someone is signed in and the address is known: when the app
 * starts, on signing in, and when the address changes. Registering on each start also keeps the server from
 * dropping the address as unseen. Signing out stops pushes through the logout request (`AuthRepositoryImpl`).
 */
class PushRegistrar(
    private val tokens: PushTokens,
    private val session: SessionManager,
    private val api: FitApi,
    private val platform: PushPlatform = pushPlatform,
) {
    /** Runs for as long as [scope]; created when the app starts. */
    fun start(scope: CoroutineScope) {
        scope.launch {
            combine(session.state, tokens.token) { state, token ->
                if (state is SessionState.SignedIn && token != null) state.userId to token else null
            }
                // Null in between (signed out) lets the same account and address register again on signing back in.
                .distinctUntilChanged()
                .filterNotNull()
                // Best effort: offline, the next start or sign-in registers it.
                .collect { (_, token) -> apiCall { api.registerPushDevice(PushDeviceDto(platform, token)) } }
        }
    }
}

/** What both platforms do with a push and with a new address. */
class PushHandler(
    private val tokens: PushTokens,
    private val session: SessionManager,
    private val activities: ActivityRepository,
    private val offline: OfflineCopies = OfflineCopies { },
) {
    fun tokenReceived(token: String) = tokens.update(token)

    /**
     * A push arrived: refresh as on opening the app. True when something new came in. Signed out, there is nothing
     * to refresh: the push was for an account no longer on this phone.
     */
    suspend fun received(type: String?): Boolean {
        if (session.state.value !is SessionState.SignedIn) return false
        if (type != null && type != PushDeviceDto.DATA_SYNC) return false
        val result = activities.sync()
        if (result !is Outcome.Success || result.value == 0) return false
        // The new run in full too, so it opens without a connection. The system gives a push only some seconds.
        withTimeoutOrNull(FEW_SECONDS) { offline.topUp() }
        return true
    }

    private companion object {
        val FEW_SECONDS = 12.seconds
    }
}
