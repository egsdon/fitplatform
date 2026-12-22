// Video frames are C buffers, filled through pointers.
@file:OptIn(ExperimentalForeignApi::class)

package io.fitplatform.shared.film

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.uikit.LocalUIViewController
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import kotlin.coroutines.resume
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.plus
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.ImageInfo
import platform.AVFoundation.AVAssetWriter
import platform.AVFoundation.AVAssetWriterInput
import platform.AVFoundation.AVAssetWriterInputPixelBufferAdaptor
import platform.AVFoundation.AVAssetWriterStatusCompleted
import platform.AVFoundation.AVFileTypeMPEG4
import platform.AVFoundation.AVMediaTypeVideo
import platform.AVFoundation.AVVideoAverageBitRateKey
import platform.AVFoundation.AVVideoCodecKey
import platform.AVFoundation.AVVideoCodecTypeH264
import platform.AVFoundation.AVVideoCompressionPropertiesKey
import platform.AVFoundation.AVVideoHeightKey
import platform.AVFoundation.AVVideoWidthKey
import platform.CoreMedia.CMTimeMake
import platform.CoreVideo.CVPixelBufferCreate
import platform.CoreVideo.CVPixelBufferGetBaseAddress
import platform.CoreVideo.CVPixelBufferGetBytesPerRow
import platform.CoreVideo.CVPixelBufferLockBaseAddress
import platform.CoreVideo.CVPixelBufferRefVar
import platform.CoreVideo.CVPixelBufferRelease
import platform.CoreVideo.CVPixelBufferUnlockBaseAddress
import platform.CoreVideo.kCVPixelFormatType_32BGRA
import platform.Foundation.NSFileManager
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.UIKit.UIActivityViewController
import platform.UIKit.popoverPresentationController
import platform.posix.memcpy

@Composable
actual fun rememberFilmSharer(): FilmSharer {
    val controller = LocalUIViewController.current
    return remember(controller) {
        FilmSharer { name, onProgress, draw ->
            val url = NSURL.fileURLWithPath(NSTemporaryDirectory() + name + ".mp4")
            val made = withContext(Dispatchers.Default) { make(url, onProgress, draw) }
            if (made) {
                val sheet = UIActivityViewController(activityItems = listOf(url), applicationActivities = null)
                // On an iPad the sheet is a popover and needs something to point at.
                sheet.popoverPresentationController?.sourceView = controller.view
                controller.presentViewController(sheet, animated = true, completion = null)
            }
            made
        }
    }
}

private suspend fun make(url: NSURL, onProgress: (Float) -> Unit, draw: DrawScope.(Float) -> Unit): Boolean {
    NSFileManager.defaultManager.removeItemAtURL(url, null)
    val writer = AVAssetWriter.assetWriterWithURL(url, AVFileTypeMPEG4, null) ?: return false
    val input = AVAssetWriterInput(
        AVMediaTypeVideo,
        mapOf<Any?, Any?>(
            AVVideoCodecKey to AVVideoCodecTypeH264, AVVideoWidthKey to FILM_WIDTH, AVVideoHeightKey to FILM_HEIGHT,
            AVVideoCompressionPropertiesKey to mapOf<Any?, Any?>(AVVideoAverageBitRateKey to FILM_BITS_PER_SECOND),
        ),
    )
    val frames = AVAssetWriterInputPixelBufferAdaptor(input, null)
    if (!writer.canAddInput(input)) return false
    writer.addInput(input)
    if (!writer.startWriting()) return false
    writer.startSessionAtSourceTime(CMTimeMake(0, Film.PER_SECOND))
    var finished = false
    try {
        val picture = ImageBitmap(FILM_WIDTH, FILM_HEIGHT)
        val canvas = Canvas(picture)
        val scope = CanvasDrawScope()
        repeat(Film.FRAMES) { i ->
            while (!input.readyForMoreMediaData) delay(5)
            kotlinx.coroutines.currentCoroutineContext().ensureActive()
            scope.draw(Density(1f), LayoutDirection.Ltr, canvas, Size(FILM_WIDTH.toFloat(), FILM_HEIGHT.toFloat())) { draw(i / Film.PER_SECOND.toFloat()) }
            if (!frames.add(picture, i)) return false
            onProgress((i + 1f) / Film.FRAMES)
        }
        input.markAsFinished()
        suspendCancellableCoroutine { done -> writer.finishWritingWithCompletionHandler { done.resume(Unit) } }
        finished = writer.status == AVAssetWriterStatusCompleted
        return finished
    } finally {
        if (!finished) writer.cancelWriting()
    }
}

/** Copies [picture] into a video frame, the [index]th. */
private fun AVAssetWriterInputPixelBufferAdaptor.add(picture: ImageBitmap, index: Int): Boolean = memScoped {
    val row = FILM_WIDTH * 4
    val info = ImageInfo(FILM_WIDTH, FILM_HEIGHT, ColorType.BGRA_8888, ColorAlphaType.PREMUL)
    val pixels = picture.asSkiaBitmap().readPixels(info, row) ?: return false
    val made = alloc<CVPixelBufferRefVar>()
    CVPixelBufferCreate(null, FILM_WIDTH.toULong(), FILM_HEIGHT.toULong(), kCVPixelFormatType_32BGRA, null, made.ptr)
    val buffer = made.value ?: return false
    try {
        CVPixelBufferLockBaseAddress(buffer, 0u)
        val to = CVPixelBufferGetBaseAddress(buffer)?.reinterpret<ByteVar>()
        val toRow = CVPixelBufferGetBytesPerRow(buffer).toLong()
        if (to != null) pixels.usePinned { from -> for (y in 0 until FILM_HEIGHT) memcpy(to + y * toRow, from.addressOf(y * row), row.toULong()) }
        CVPixelBufferUnlockBaseAddress(buffer, 0u)
        to != null && appendPixelBuffer(buffer, CMTimeMake(index.toLong(), Film.PER_SECOND))
    } finally {
        CVPixelBufferRelease(buffer)
    }
}
