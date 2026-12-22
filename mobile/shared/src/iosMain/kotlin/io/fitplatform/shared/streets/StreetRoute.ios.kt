// writeToURL takes an NSError out-parameter (a C pointer), which needs this opt-in.
@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package io.fitplatform.shared.streets

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.uikit.LocalUIViewController
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSString
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.create
import platform.Foundation.writeToURL
import platform.UIKit.UIActivityViewController
import platform.UIKit.popoverPresentationController

@Composable
actual fun rememberGpxSharer(): GpxSharer {
    val controller = LocalUIViewController.current
    return remember(controller) {
        GpxSharer { name, gpx ->
            val url = NSURL.fileURLWithPath(NSTemporaryDirectory() + "$name.gpx")
            val saved = NSString.create(string = gpx).writeToURL(url, atomically = true, encoding = NSUTF8StringEncoding, error = null)
            if (saved) {
                // Garmin Connect is in the sheet, at first under "More".
                val sheet = UIActivityViewController(activityItems = listOf(url), applicationActivities = null)
                sheet.popoverPresentationController?.sourceView = controller.view
                controller.presentViewController(sheet, animated = true, completion = null)
            }
            saved
        }
    }
}
