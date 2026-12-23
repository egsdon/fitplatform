package io.fitplatform.shared.record

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import platform.CoreLocation.CLAccuracyAuthorization
import platform.CoreLocation.CLLocationManager
import platform.CoreLocation.CLLocationManagerDelegateProtocol
import platform.CoreLocation.kCLAuthorizationStatusAuthorizedAlways
import platform.CoreLocation.kCLAuthorizationStatusAuthorizedWhenInUse
import platform.CoreLocation.kCLAuthorizationStatusNotDetermined
import platform.darwin.NSObject

/** iOS asks once; after a "Don't Allow" it answers no until it is allowed in Settings. */
@Composable
actual fun rememberLocationAccess(onResult: (Boolean) -> Unit): LocationAccess {
    val latest by rememberUpdatedState(onResult)
    return remember {
        val asker = Asker { latest(it) }
        LocationAccess(asker::allowed, asker::ask)
    }
}

private class Asker(private val onResult: (Boolean) -> Unit) : NSObject(), CLLocationManagerDelegateProtocol {
    private val manager = CLLocationManager().also { it.delegate = this }
    private var asked = false

    fun allowed(): Boolean = manager.authorizationStatus.let { it == kCLAuthorizationStatusAuthorizedWhenInUse || it == kCLAuthorizationStatusAuthorizedAlways } &&
        manager.accuracyAuthorization == CLAccuracyAuthorization.CLAccuracyAuthorizationFullAccuracy

    fun ask() {
        if (manager.authorizationStatus == kCLAuthorizationStatusNotDetermined) {
            asked = true
            manager.requestWhenInUseAuthorization()
        } else {
            onResult(allowed())
        }
    }

    override fun locationManagerDidChangeAuthorization(manager: CLLocationManager) {
        if (!asked || manager.authorizationStatus == kCLAuthorizationStatusNotDetermined) return
        asked = false
        onResult(allowed())
    }
}
