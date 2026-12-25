package io.streethold.shared

import androidx.compose.ui.window.ComposeUIViewController
import io.streethold.data.api.ApiConfig
import io.streethold.shared.di.initKoin
import io.streethold.shared.health.HealthStore
import io.streethold.shared.health.IosHealth
import io.streethold.shared.plus.IosShop
import io.streethold.shared.plus.PlusShop
import io.streethold.shared.profile.PhoneCountry
import io.streethold.shared.record.Gps
import io.streethold.shared.record.HeartStrap
import io.streethold.shared.record.IosGps
import io.streethold.shared.record.IosHeartStrap
import io.streethold.shared.record.IosRunVoice
import io.streethold.shared.record.RunVoice
import io.streethold.shared.reminders.IosNotifier
import io.streethold.shared.reminders.Notifier
import org.koin.dsl.module
import platform.Foundation.NSBundle
import platform.Foundation.NSDateFormatter
import platform.Foundation.NSLocale
import platform.Foundation.countryCode
import platform.Foundation.currentLocale
import platform.UIKit.UIViewController

private var koinStarted = false

/**
 * Starts the app's services, once. Called from Swift as `MainViewControllerKt.startApp(baseUrl:debugLogging:)` when
 * the app launches, before any screen: a push can wake the app in the background, with no screen at all.
 * [baseUrl] comes from the app's Info.plist so builds can target different backends.
 */
fun startApp(baseUrl: String, debugLogging: Boolean) {
    if (!koinStarted) {
        val version = NSBundle.mainBundle.objectForInfoDictionaryKey("CFBundleShortVersionString") as? String ?: ""
        val crashes = IosCrashes(version).also { it.watch() }
        initKoin(ApiConfig(baseUrl = baseUrl, logging = debugLogging, version = version)) {
            modules(module { single<CrashFile> { crashes }; single { PhoneCountry { NSLocale.currentLocale.countryCode } }; single { PhoneHours { "a" !in NSDateFormatter.dateFormatFromTemplate("j", 0u, NSLocale.currentLocale).orEmpty() } }; single<Notifier> { IosNotifier() }; single<Gps> { IosGps() }; single<RunVoice> { IosRunVoice() }; single<HeartStrap> { IosHeartStrap() }; single<HealthStore> { IosHealth() }; IosShop.kit?.let { kit -> single<PlusShop> { IosShop(kit) } } })
        }
        koinStarted = true
    }
}

/** Entry point for the iOS app's UI (called from Swift as `MainViewControllerKt.MainViewController(baseUrl:debugLogging:)`). */
@Suppress("FunctionName", "unused")
fun MainViewController(baseUrl: String, debugLogging: Boolean): UIViewController {
    startApp(baseUrl, debugLogging)
    return ComposeUIViewController { App() }
}
