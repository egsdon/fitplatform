package io.streethold.shared.auth

import androidx.compose.runtime.Composable
import io.streethold.shared.record.rememberLocationAccess
import io.streethold.shared.reminders.rememberAskToNotify

@Composable
actual fun rememberAskForBoth(onAsked: (notes: Boolean) -> Unit): () -> Unit {
    val notify = rememberAskToNotify(onAsked)
    return rememberLocationAccess { notify() }.ask
}
