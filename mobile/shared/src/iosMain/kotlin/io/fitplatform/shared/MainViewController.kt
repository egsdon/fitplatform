package io.fitplatform.shared

import androidx.compose.ui.window.ComposeUIViewController
import io.fitplatform.data.api.ApiConfig
import io.fitplatform.shared.di.initKoin
import platform.UIKit.UIViewController

private var koinStarted = false

/**
 * Entry point for the iOS app (called from Swift as `MainViewControllerKt.MainViewController(baseUrl:)`).
 * [baseUrl] comes from the app's Info.plist so builds can target different backends.
 */
@Suppress("FunctionName", "unused")
fun MainViewController(baseUrl: String, debugLogging: Boolean): UIViewController {
    if (!koinStarted) {
        initKoin(ApiConfig(baseUrl = baseUrl, logging = debugLogging))
        koinStarted = true
    }
    return ComposeUIViewController { App() }
}
