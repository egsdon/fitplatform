// removeItemAtURL takes an NSError out-parameter (a C pointer), which needs this opt-in.
@file:OptIn(ExperimentalForeignApi::class)

package io.fitplatform.shared.profile

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.uikit.LocalUIViewController
import io.fitplatform.domain.LocalFile
import io.fitplatform.shared.UiText
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSFileManager
import platform.Foundation.NSURL
import platform.UIKit.UIDocumentPickerDelegateProtocol
import platform.UIKit.UIDocumentPickerViewController
import platform.darwin.NSObject

@Composable
actual fun rememberFileSaver(onDone: (saved: Boolean, error: UiText?) -> Unit): (LocalFile) -> Unit {
    val controller = LocalUIViewController.current
    val done by rememberUpdatedState(onDone)
    // UIKit holds the delegate weakly; remembering it keeps it alive while the sheet is open.
    val delegate = remember { SaverDelegate() }
    return { file ->
        val url = NSURL.fileURLWithPath(file.path)
        delegate.onFinish = { saved ->
            NSFileManager.defaultManager.removeItemAtURL(url, null)
            done(saved, null)
        }
        // asCopy: the Files app gets its own copy, so the temporary file can go once it's done.
        val picker = UIDocumentPickerViewController(forExportingURLs = listOf(url), asCopy = true)
        picker.delegate = delegate
        controller.presentViewController(picker, animated = true, completion = null)
    }
}

private class SaverDelegate : NSObject(), UIDocumentPickerDelegateProtocol {
    var onFinish: (Boolean) -> Unit = {}

    override fun documentPicker(controller: UIDocumentPickerViewController, didPickDocumentsAtURLs: List<*>) = onFinish(true)

    override fun documentPickerWasCancelled(controller: UIDocumentPickerViewController) = onFinish(false)
}
