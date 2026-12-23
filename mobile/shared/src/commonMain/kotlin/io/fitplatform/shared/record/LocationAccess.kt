package io.fitplatform.shared.record

import androidx.compose.runtime.Composable

/** Whether the app may know exactly where the phone is while it is used, and the way to ask. */
class LocationAccess(val allowed: () -> Boolean, val ask: () -> Unit)

/** [onResult] is false when it isn't allowed, or only roughly: a run can't be measured with that. */
@Composable
expect fun rememberLocationAccess(onResult: (Boolean) -> Unit): LocationAccess
