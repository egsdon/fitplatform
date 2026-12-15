package io.fitplatform.shared

import androidx.compose.ui.window.ComposeUIViewController
import io.fitplatform.data.api.ApiConfig
import io.fitplatform.shared.di.initKoin
import platform.UIKit.UIViewController

private var koinStarted = false

/**
 * Starts the app's services, once. Called from Swift as `MainViewControllerKt.startApp(baseUrl:debugLogging:)` when
 * the app launches, before any screen: a push can wake the app in the background, with no screen at all.
 * [baseUrl] comes from the app's Info.plist so builds can target different backends.
 */
fun startApp(baseUrl: String, debugLogging: Boolean) {
    if (!koinStarted) {
        initKoin(ApiConfig(baseUrl = baseUrl, logging = debugLogging))
        koinStarted = true
    }
}

/** Entry point for the iOS app's UI (called from Swift as `MainViewControllerKt.MainViewController(baseUrl:debugLogging:)`). */
@Suppress("FunctionName", "unused")
fun MainViewController(baseUrl: String, debugLogging: Boolean): UIViewController {
    startApp(baseUrl, debugLogging)
    return ComposeUIViewController { App() }
}
