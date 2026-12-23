package io.fitplatform.shared.friends

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.uikit.LocalUIViewController
import platform.UIKit.UIActivityViewController
import platform.UIKit.popoverPresentationController

@Composable
actual fun rememberTextSharer(): (text: String) -> Unit {
    val controller = LocalUIViewController.current
    return remember(controller) {
        { text ->
            val sheet = UIActivityViewController(activityItems = listOf(text), applicationActivities = null)
            // On an iPad the sheet is a popover and needs something to point at.
            sheet.popoverPresentationController?.sourceView = controller.view
            controller.presentViewController(sheet, animated = true, completion = null)
        }
    }
}
