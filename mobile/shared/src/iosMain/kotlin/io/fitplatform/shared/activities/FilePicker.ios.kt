// Foundation calls with C pointer arguments (the NSError out-parameter, NSData.bytes) need this opt-in.
@file:OptIn(ExperimentalForeignApi::class)

package io.fitplatform.shared.activities

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.uikit.LocalUIViewController
import io.fitplatform.shared.UiText
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import platform.Foundation.NSData
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileSize
import platform.Foundation.NSNumber
import platform.Foundation.NSURL
import platform.Foundation.dataWithContentsOfURL
import platform.UIKit.UIDocumentPickerDelegateProtocol
import platform.UIKit.UIDocumentPickerViewController
import platform.UniformTypeIdentifiers.UTTypeData
import platform.darwin.NSObject
import platform.posix.memcpy

@Composable
actual fun rememberFilePicker(onPicked: (PickedFile) -> Unit, onError: (UiText) -> Unit): () -> Unit {
    val controller = LocalUIViewController.current
    val scope = rememberCoroutineScope()
    val picked by rememberUpdatedState(onPicked)
    val failed by rememberUpdatedState(onError)
    // UIKit holds the delegate weakly; remembering it keeps it alive while the picker is open.
    val delegate = remember {
        PickerDelegate { url ->
            scope.launch {
                val result = withContext(Dispatchers.Default) { runCatching { read(url) } }
                result.fold(
                    onSuccess = { file -> if (file == null) failed(FILE_TOO_LARGE) else picked(file) },
                    onFailure = { failed(FILE_UNREADABLE) },
                )
            }
        }
    }
    return {
        // asCopy: the system copies the file into the app's sandbox, so no security-scoped access is needed.
        // FIT files have no system type; public.data covers every file, and the server checks the content.
        val picker = UIDocumentPickerViewController(forOpeningContentTypes = listOf(UTTypeData), asCopy = true)
        picker.delegate = delegate
        picker.allowsMultipleSelection = false
        controller.presentViewController(picker, animated = true, completion = null)
    }
}

private class PickerDelegate(private val onPicked: (NSURL) -> Unit) : NSObject(), UIDocumentPickerDelegateProtocol {
    override fun documentPicker(controller: UIDocumentPickerViewController, didPickDocumentsAtURLs: List<*>) {
        (didPickDocumentsAtURLs.firstOrNull() as? NSURL)?.let(onPicked)
    }

    override fun documentPickerWasCancelled(controller: UIDocumentPickerViewController) = Unit
}

/** Reads the copied file, or returns null if it is over [MAX_UPLOAD_BYTES]. */
private fun read(url: NSURL): PickedFile? {
    val path = url.path ?: error("no path")
    val size = (NSFileManager.defaultManager.attributesOfItemAtPath(path, null)?.get(NSFileSize) as? NSNumber)?.longLongValue
    if (size != null && size > MAX_UPLOAD_BYTES) return null
    val data = NSData.dataWithContentsOfURL(url) ?: error("unreadable")
    if (data.length.toLong() > MAX_UPLOAD_BYTES) return null
    return PickedFile(url.lastPathComponent ?: "upload", data.toByteArray())
}

private fun NSData.toByteArray(): ByteArray {
    val out = ByteArray(length.toInt())
    if (out.isNotEmpty()) out.usePinned { memcpy(it.addressOf(0), bytes, length) }
    return out
}
