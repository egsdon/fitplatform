package io.fitplatform.shared.ui

import androidx.compose.ui.window.DialogProperties

/**
 * A dialog over the whole screen, under the status bar and the navigation bar too, so nothing of the page behind
 * shows above or below it. Its content keeps clear of those bars itself (`WindowInsets.safeDrawing`).
 */
expect fun fullScreenDialog(): DialogProperties
