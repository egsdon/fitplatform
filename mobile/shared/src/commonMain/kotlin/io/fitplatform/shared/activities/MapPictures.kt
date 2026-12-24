package io.fitplatform.shared.activities

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import io.fitplatform.designsystem.LocalPageMoving
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import org.maplibre.compose.camera.CameraPosition
import org.maplibre.compose.map.DefaultMapRuntime
import org.maplibre.compose.map.MapSnapshotter
import org.maplibre.compose.style.BaseStyle
import org.maplibre.spatialk.geojson.Position
import kotlin.time.Duration.Companion.seconds

/**
 * Still pictures of the map, for pages that scroll: a live map there would be a second thing to scroll, and costs a
 * weak phone more than the page itself. The last ones stay in memory; the map keeps its tiles on disk, so a street seen
 * before shows offline too.
 */
internal abstract class StillMaps<K : Any>(/** Of all that are kept, at 4 bytes each. */ private val maxPixels: Long) {
    private data class Key<K>(val of: K, val density: Float)

    /** Oldest use first. */
    private val kept = LinkedHashMap<Key<K>, ImageBitmap>()
    private var snapshotter: MapSnapshotter? = null

    protected abstract fun open(): MapSnapshotter
    protected abstract suspend fun MapSnapshotter.draw(of: K, density: Density): ImageBitmap

    fun kept(of: K, density: Density): ImageBitmap? {
        val key = Key(of, density.density)
        return kept.remove(key)?.also { kept[key] = it }
    }

    /**
     * The picture [of] this, or null when the map can't be had now. One at a time, and each once [rest] returns: it is
     * the phone's work to draw it, partly on the thread that scrolls.
     */
    suspend fun load(of: K, density: Density, rest: suspend () -> Unit): ImageBitmap? = one.withLock {
        kept(of, density)?.let { return it }
        rest()
        try {
            val from = snapshotter ?: open().also { snapshotter = it }
            val picture = withTimeout(PATIENCE) { from.draw(of, density) }
            kept[Key(of, density.density)] = picture
            var held = kept.values.sumOf { it.width.toLong() * it.height }
            while (held > maxPixels && kept.size > 1) {
                val oldest = kept.keys.first()
                held -= kept.remove(oldest)!!.let { it.width.toLong() * it.height }
            }
            picture
        } catch (e: CancellationException) {
            if (e !is TimeoutCancellationException) throw e
            startOver()
        } catch (_: Exception) {
            startOver()
        }
    }

    /** A snapshotter that failed, for want of a connection for one, is not asked again. */
    private fun startOver(): ImageBitmap? {
        snapshotter?.close()
        snapshotter = null
        return null
    }

    private companion object {
        val one = Mutex()
        val PATIENCE = 20.seconds
    }
}

/** Some 32 MB: the maps of several screens. */
internal object MapPictures : StillMaps<MapFrame>(8_000_000L) {
    override fun open() = DefaultMapRuntime.instance.createSnapshotter(BaseStyle.Json(MapStyle.PLAIN))

    override suspend fun MapSnapshotter.draw(of: MapFrame, density: Density) = capture(of.size) {
        cameraPosition = CameraPosition(center = Position(longitude = of.longitude, latitude = of.latitude), zoom = of.zoom)
        this.density = density
    }
}

/** The picture [of] this once there is one; tried again, ever less often, while it can't be had. */
@Composable
internal fun <K : Any> StillMaps<K>.remembered(of: K): ImageBitmap? {
    val density = LocalDensity.current
    val moving = LocalPageMoving.current
    var picture by remember(of, density) { mutableStateOf(kept(of, density)) }
    LaunchedEffect(of, density) {
        var wait = 4
        while (picture == null) {
            picture = load(of, density, rest = { snapshotFlow(moving).first { !it } })
            if (picture == null) delay(wait.seconds)
            wait = minOf(wait * 2, 60)
        }
    }
    return picture
}
