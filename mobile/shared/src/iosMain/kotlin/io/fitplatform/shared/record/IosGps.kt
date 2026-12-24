// A coordinate is a C struct, read through this opt-in.
@file:OptIn(ExperimentalForeignApi::class)

package io.fitplatform.shared.record

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.useContents
import platform.CoreLocation.CLActivityTypeFitness
import platform.CoreLocation.CLLocation
import platform.CoreLocation.CLLocationManager
import platform.CoreLocation.CLLocationManagerDelegateProtocol
import platform.CoreLocation.kCLAuthorizationStatusAuthorizedAlways
import platform.CoreLocation.kCLAuthorizationStatusAuthorizedWhenInUse
import platform.CoreLocation.kCLDistanceFilterNone
import platform.CoreLocation.kCLLocationAccuracyBest
import platform.Foundation.NSDate
import platform.Foundation.NSError
import platform.Foundation.timeIntervalSince1970
import platform.darwin.NSObject

/** The iPhone's GPS. It goes on with the screen off: the app's background mode "location", with iOS's own sign for it. */
class IosGps : Gps {
    private var onFix: ((Fix) -> Unit)? = null
    private val delegate = Delegate { onFix?.invoke(it) }
    private val manager by lazy {
        CLLocationManager().apply {
            delegate = this@IosGps.delegate
            desiredAccuracy = kCLLocationAccuracyBest
            distanceFilter = kCLDistanceFilterNone
            activityType = CLActivityTypeFitness
            pausesLocationUpdatesAutomatically = false
            showsBackgroundLocationIndicator = true
        }
    }

    // iOS stamps its positions with the phone's time.
    override fun now(): Long = (NSDate().timeIntervalSince1970 * 1000).toLong()

    override fun start(onFix: (Fix) -> Unit): Boolean {
        val status = manager.authorizationStatus
        if (status != kCLAuthorizationStatusAuthorizedWhenInUse && status != kCLAuthorizationStatusAuthorizedAlways) return false
        this.onFix = onFix
        manager.startUpdatingLocation()
        return true
    }

    override fun stop() {
        manager.stopUpdatingLocation()
        onFix = null
    }

    override fun rough(onPlace: (Pair<Double, Double>) -> Unit) {
        manager.location?.coordinate?.useContents { onPlace(latitude to longitude) }
    }

    override fun hold(distance: String, paused: Boolean) {
        manager.allowsBackgroundLocationUpdates = true
    }

    override fun release() {
        manager.allowsBackgroundLocationUpdates = false
    }

    private class Delegate(private val onFix: (Fix) -> Unit) : NSObject(), CLLocationManagerDelegateProtocol {
        override fun locationManager(manager: CLLocationManager, didUpdateLocations: List<*>) {
            didUpdateLocations.forEach { l ->
                // Below zero: iOS knows it isn't right.
                if (l !is CLLocation || l.horizontalAccuracy < 0) return@forEach
                val (lat, lng) = l.coordinate.useContents { latitude to longitude }
                onFix(Fix((l.timestamp.timeIntervalSince1970 * 1000).toLong(), lat, lng, l.horizontalAccuracy))
            }
        }

        // No signal for now: iOS keeps looking.
        override fun locationManager(manager: CLLocationManager, didFailWithError: NSError) = Unit
    }
}
