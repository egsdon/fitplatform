// NSData from a Kotlin byte array needs a C pointer to its bytes.
@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package io.fitplatform.shared.activities

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.uikit.LocalUIViewController
import io.fitplatform.shared.UiText
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import platform.Foundation.NSData
import platform.Foundation.create
import platform.UIKit.UIActivityViewController
import platform.UIKit.UIImage
import platform.UIKit.popoverPresentationController

@Composable
actual fun rememberPictureSharer(onError: (UiText) -> Unit): (picture: ImageBitmap, name: String) -> Unit {
    val controller = LocalUIViewController.current
    val error by rememberUpdatedState(onError)
    return remember(controller) {
        { picture, _ ->
            val png = runCatching { Image.makeFromBitmap(picture.asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)?.bytes }.getOrNull()
            val image = png?.let { UIImage.imageWithData(it.toNSData()) }
            if (image == null) {
                error(PICTURE_NOT_SHARED)
            } else {
                // The share sheet: Messages, WhatsApp, Instagram, Save Image to Photos…
                val sheet = UIActivityViewController(activityItems = listOf(image), applicationActivities = null)
                // On an iPad the sheet is a popover and needs something to point at.
                sheet.popoverPresentationController?.sourceView = controller.view
                controller.presentViewController(sheet, animated = true, completion = null)
            }
        }
    }
}

private fun ByteArray.toNSData(): NSData = usePinned { NSData.create(bytes = it.addressOf(0), length = size.toULong()) }
