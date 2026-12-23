package io.fitplatform.shared.record

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState

/** iOS asks by itself the first time Bluetooth is used; a no shows as Bluetooth being off. */
@Composable
actual fun rememberStrapAccess(onResult: (Boolean) -> Unit): StrapAccess {
    val latest by rememberUpdatedState(onResult)
    return remember { StrapAccess { latest(true) } }
}
