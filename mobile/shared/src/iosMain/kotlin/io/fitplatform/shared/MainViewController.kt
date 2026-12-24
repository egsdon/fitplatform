package io.fitplatform.shared

import androidx.compose.ui.window.ComposeUIViewController
import io.fitplatform.data.api.ApiConfig
import io.fitplatform.shared.di.initKoin
import io.fitplatform.shared.health.HealthStore
import io.fitplatform.shared.health.IosHealth
import io.fitplatform.shared.plus.IosShop
import io.fitplatform.shared.plus.PlusShop
import io.fitplatform.shared.profile.PhoneCountry
import io.fitplatform.shared.record.Gps
import io.fitplatform.shared.record.HeartStrap
import io.fitplatform.shared.record.IosGps
import io.fitplatform.shared.record.IosHeartStrap
import io.fitplatform.shared.record.IosRunVoice
import io.fitplatform.shared.record.RunVoice
import io.fitplatform.shared.reminders.IosNotifier
import io.fitplatform.shared.reminders.Notifier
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
