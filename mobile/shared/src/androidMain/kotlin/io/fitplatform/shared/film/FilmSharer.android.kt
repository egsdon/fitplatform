package io.fitplatform.shared.film

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.view.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import io.fitplatform.shared.activities.send
import io.fitplatform.shared.activities.sharedFile
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File

@Composable
actual fun rememberFilmSharer(): FilmSharer {
    val context = LocalContext.current
    return remember(context) {
        FilmSharer { name, onProgress, draw ->
            val file = withContext(Dispatchers.Default) {
                val file = sharedFile(context, "$name.mp4")
                try {
                    FilmFile(file).use { film ->
                        repeat(Film.FRAMES) { i ->
                            ensureActive()
                            film.add { draw(i / Film.PER_SECOND.toFloat()) }
                            onProgress((i + 1f) / Film.FRAMES)
                        }
                        film.finish()
                    }
                    file
                } catch (e: CancellationException) {
                    file.delete()
                    throw e
                } catch (_: Exception) {
                    file.delete()
                    null
                }
            }
            file != null && context.send(file, "video/mp4")
        }
    }
}

/** An MP4 written picture by picture, by the phone's own video encoder. */
internal class FilmFile(file: File) : AutoCloseable {
    private val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
    private val muxer = MediaMuxer(file.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
    private val surface: Surface
    private val info = MediaCodec.BufferInfo()
    private val scope = CanvasDrawScope()
    private var track = -1

    /** Pictures in the file so far. */
    var written = 0
        private set

    init {
        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, FILM_WIDTH, FILM_HEIGHT).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, FILM_BITS_PER_SECOND)
            setInteger(MediaFormat.KEY_FRAME_RATE, Film.PER_SECOND)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }
        codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        surface = codec.createInputSurface()
        codec.start()
    }

    fun add(draw: DrawScope.() -> Unit) {
        val canvas = surface.lockHardwareCanvas()
        try {
            scope.draw(Density(1f), LayoutDirection.Ltr, Canvas(canvas), Size(FILM_WIDTH.toFloat(), FILM_HEIGHT.toFloat()), draw)
        } finally {
            surface.unlockCanvasAndPost(canvas)
        }
        write(untilTheEnd = false)
    }

    fun finish() {
        codec.signalEndOfInputStream()
        write(untilTheEnd = true)
        muxer.stop()
        check(written > 0)
    }

    private fun write(untilTheEnd: Boolean) {
        val giveUp = System.nanoTime() + 10_000_000_000
        while (true) {
            val i = codec.dequeueOutputBuffer(info, if (untilTheEnd) 10_000 else 0)
            when {
                i == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    track = muxer.addTrack(codec.outputFormat)
                    muxer.start()
                }
                i >= 0 -> {
                    if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                        // Stamped with when it was drawn; the film has its own time.
                        info.presentationTimeUs = written * 1_000_000L / Film.PER_SECOND
                        muxer.writeSampleData(track, codec.getOutputBuffer(i)!!, info)
                        written++
                    }
                    codec.releaseOutputBuffer(i, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
                }
                i == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                    if (!untilTheEnd) return
                    check(System.nanoTime() < giveUp) { "The encoder didn't finish" }
                }
            }
        }
    }

    override fun close() {
        val _ = runCatching { codec.stop() }
        codec.release()
        surface.release()
        val _ = runCatching { muxer.release() }
    }
}
