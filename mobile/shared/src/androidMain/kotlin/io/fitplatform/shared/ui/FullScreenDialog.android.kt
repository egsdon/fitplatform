package io.fitplatform.shared.ui

import androidx.compose.ui.window.DialogProperties

actual fun fullScreenDialog(): DialogProperties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
