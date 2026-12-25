package io.streethold.shared.auth

import android.app.NotificationManager
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import io.streethold.shared.record.rememberLocationAccess

/** Android asks for both in one go: see [rememberLocationAccess]. */
@Composable
actual fun rememberAskForBoth(onAsked: (notes: Boolean) -> Unit): () -> Unit {
    val context = LocalContext.current
    return rememberLocationAccess { onAsked(context.getSystemService(NotificationManager::class.java).areNotificationsEnabled()) }.ask
}
