package io.fitplatform.shared.record

import androidx.compose.runtime.Composable
import io.fitplatform.domain.Strap
import kotlinx.coroutines.flow.StateFlow

data class StrapState(
    /** Straps nearby, while looking. */
    val found: List<Strap> = emptyList(),
    val connected: Boolean = false,
    /** The last beat it told; null without contact to the skin. */
    val bpm: Int? = null,
    val bluetoothOff: Boolean = false,
)

/** Any heart rate strap or watch that sends its pulse the way Bluetooth lays down (service 180D). Called on the main thread. */
interface HeartStrap {
    val state: StateFlow<StrapState>
    fun look()
    fun stopLooking()

    /** Connects now or as soon as it comes near, and again when it was lost. */
    fun connect(id: String)
    fun disconnect()
}

/** What a strap's message says: null when it isn't on the skin. */
fun heartRateIn(message: ByteArray): Int? {
    val flags = message.firstOrNull()?.toInt() ?: return null
    fun at(i: Int) = message.getOrNull(i)?.let { it.toInt() and 0xFF }
    val offSkin = flags and 0b110 == 0b100
    val bpm = if (flags and 1 == 0) at(1) else at(1)?.let { low -> at(2)?.let { low or (it shl 8) } }
    return bpm?.takeIf { !offSkin && it in 25..250 }
}

/** The phone's leave to use Bluetooth: [ask] shows its question, or answers at once when there is none. */
class StrapAccess(val ask: () -> Unit)

@Composable
expect fun rememberStrapAccess(onResult: (Boolean) -> Unit): StrapAccess
