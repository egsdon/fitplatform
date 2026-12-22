// UIKit sizes and NSData's bytes are C types.
@file:OptIn(ExperimentalForeignApi::class)

package io.fitplatform.shared.profile

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.uikit.LocalUIViewController
import io.fitplatform.shared.UiText
import kotlin.math.max
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.useContents
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.CGSizeMake
import platform.Foundation.NSData
import platform.UIKit.UIGraphicsBeginImageContextWithOptions
import platform.UIKit.UIGraphicsEndImageContext
import platform.UIKit.UIGraphicsGetImageFromCurrentImageContext
import platform.UIKit.UIImage
import platform.UIKit.UIImageJPEGRepresentation
import platform.UIKit.UIImagePickerController
import platform.UIKit.UIImagePickerControllerDelegateProtocol
import platform.UIKit.UIImagePickerControllerOriginalImage
import platform.UIKit.UIImagePickerControllerSourceType
import platform.UIKit.UINavigationControllerDelegateProtocol
import platform.darwin.NSObject
import platform.posix.memcpy

@Composable
actual fun rememberPhotoPicker(onPicked: (ImageBitmap) -> Unit, onError: (UiText) -> Unit): PhotoPicker {
    val controller = LocalUIViewController.current
    val scope = rememberCoroutineScope()
    val picked by rememberUpdatedState(onPicked)
    val failed by rememberUpdatedState(onError)
    // UIKit holds the delegate weakly; remembering it keeps it alive while the picker is open.
    val delegate = remember {
        PhotoDelegate { image ->
            scope.launch {
                val picture = withContext(Dispatchers.Default) { runCatching { image?.let(::upright) }.getOrNull() }
                if (picture == null) failed(PHOTO_UNREADABLE) else picked(picture)
            }
        }
    }
    return remember(controller) {
        fun open(from: UIImagePickerControllerSourceType) {
            val picker = UIImagePickerController()
            picker.sourceType = from
            picker.delegate = delegate
            controller.presentViewController(picker, animated = true, completion = null)
        }
        val camera = UIImagePickerControllerSourceType.UIImagePickerControllerSourceTypeCamera
        PhotoPicker(
            fromGallery = { open(UIImagePickerControllerSourceType.UIImagePickerControllerSourceTypePhotoLibrary) },
            fromCamera = if (UIImagePickerController.isSourceTypeAvailable(camera)) ({ open(camera) }) else null,
        )
    }
}

private class PhotoDelegate(private val onImage: (UIImage?) -> Unit) :
    NSObject(), UIImagePickerControllerDelegateProtocol, UINavigationControllerDelegateProtocol {
    override fun imagePickerController(picker: UIImagePickerController, didFinishPickingMediaWithInfo: Map<Any?, *>) {
        val image = didFinishPickingMediaWithInfo[UIImagePickerControllerOriginalImage] as? UIImage
        picker.dismissViewControllerAnimated(true) { onImage(image) }
    }

    override fun imagePickerControllerDidCancel(picker: UIImagePickerController) = picker.dismissViewControllerAnimated(true, null)
}

/** Drawn once more: UIKit turns it the way it was taken, and it gets no larger than [PICKED_MAX_SIDE]. */
private fun upright(image: UIImage): ImageBitmap? {
    val (width, height) = image.size.useContents { width to height }
    val shrink = minOf(1.0, PICKED_MAX_SIDE / max(width, height))
    UIGraphicsBeginImageContextWithOptions(CGSizeMake(width * shrink, height * shrink), true, 1.0)
    image.drawInRect(CGRectMake(0.0, 0.0, width * shrink, height * shrink))
    val drawn = UIGraphicsGetImageFromCurrentImageContext()
    UIGraphicsEndImageContext()
    val data = drawn?.let { UIImageJPEGRepresentation(it, 0.95) } ?: return null
    return Image.makeFromEncoded(data.toByteArray()).toComposeImageBitmap()
}

private fun NSData.toByteArray(): ByteArray {
    val out = ByteArray(length.toInt())
    if (out.isNotEmpty()) out.usePinned { memcpy(it.addressOf(0), bytes, length) }
    return out
}

actual fun ImageBitmap.toJpeg(quality: Int): ByteArray? = Image.makeFromBitmap(asSkiaBitmap()).encodeToData(EncodedImageFormat.JPEG, quality)?.bytes
