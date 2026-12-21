package io.fitplatform.shared.ui

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.window.DialogProperties

@OptIn(ExperimentalComposeUiApi::class)
actual fun fullScreenDialog(): DialogProperties = DialogProperties(usePlatformDefaultWidth = false, usePlatformInsets = false)
