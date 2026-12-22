package io.fitplatform.shared.film

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.drawscope.DrawScope

/** The video's size in pixels: sharp on a phone, and small enough to send. */
internal const val FILM_WIDTH = 720
internal const val FILM_HEIGHT = 1280
internal const val FILM_BITS_PER_SECOND = 6_000_000

/** Makes the video called [name] out of [Film.FRAMES] pictures and opens the share sheet with it. False when it couldn't. */
fun interface FilmSharer {
    suspend fun share(name: String, onProgress: (Float) -> Unit, draw: DrawScope.(seconds: Float) -> Unit): Boolean
}

/** Android: MediaCodec and the system's chooser. iOS: AVAssetWriter and the share sheet, which can also save it to Photos. */
@Composable
expect fun rememberFilmSharer(): FilmSharer
