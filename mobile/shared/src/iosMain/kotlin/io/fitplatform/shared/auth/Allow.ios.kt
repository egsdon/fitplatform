package io.fitplatform.shared.auth

import androidx.compose.runtime.Composable
import io.fitplatform.shared.record.rememberLocationAccess
import io.fitplatform.shared.reminders.rememberAskToNotify

@Composable
actual fun rememberAskForBoth(onAsked: (notes: Boolean) -> Unit): () -> Unit {
    val notify = rememberAskToNotify(onAsked)
    return rememberLocationAccess { notify() }.ask
}
