package io.fitplatform.shared

import androidx.compose.runtime.Composable

// On iOS, Compose Multiplatform's ComposeUIViewController derives the status bar style
// from the system appearance. Following an in-app theme override needs a custom
// UIViewController (preferredStatusBarStyle); not done yet, tracked for the iOS polish pass.
@Composable
actual fun SystemBarsEffect(darkTheme: Boolean) = Unit
