package io.fitplatform.shared

import kotlin.experimental.ExperimentalNativeApi
import platform.Foundation.NSUserDefaults
import platform.UIKit.UIDevice

/** Writes down what stops the app, then stops it as always. */
class IosCrashes(private val version: String) : CrashFile {
    @OptIn(ExperimentalNativeApi::class)
    fun watch() {
        val system = "iOS ${UIDevice.currentDevice.systemVersion}"
        val device = UIDevice.currentDevice.model
        setUnhandledExceptionHook { error ->
            runCatching { write(CrashReports.words(error, "IOS", version, system, device) { t -> t.getStackTrace().toList() }) }
            terminateWithUnhandledException(error)
        }
    }

    override fun read(): String? = NSUserDefaults.standardUserDefaults.stringForKey(KEY)

    override fun write(text: String) {
        NSUserDefaults.standardUserDefaults.setObject(text, KEY)
        // The app is about to end: now, not a little later.
        NSUserDefaults.standardUserDefaults.synchronize()
    }

    override fun delete() = NSUserDefaults.standardUserDefaults.removeObjectForKey(KEY)

    private companion object {
        const val KEY = "crash"
    }
}
