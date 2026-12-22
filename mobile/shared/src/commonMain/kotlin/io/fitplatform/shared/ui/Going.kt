package io.fitplatform.shared.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import io.fitplatform.designsystem.FitMotion

/** The way to [at], of the width, gone from the start as the page opens, and on from there when [at] moves. For drawing. */
@Composable
internal fun rememberGoing(at: Float): () -> Float {
    val along = remember { Animatable(0f) }
    LaunchedEffect(at) { along.animateTo(at, tween(GOING_MS, 200, FitMotion.Ease)) }
    return remember(along) { { along.value } }
}

private const val GOING_MS = 1_500
