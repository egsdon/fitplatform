package io.fitplatform.shared

import androidx.compose.runtime.Composable

/**
 * Keeps the platform's status/navigation bar icons readable when the in-app theme
 * differs from the system theme (e.g. the user picked Dark while the phone is in light mode).
 */
@Composable
expect fun SystemBarsEffect(darkTheme: Boolean)
