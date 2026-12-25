package io.fitplatform.shared.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.clearAndSetSemantics
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.LitStreet
import io.fitplatform.designsystem.SkyHills
import io.fitplatform.designsystem.SkyScene
import io.fitplatform.designsystem.SkyTime
import io.fitplatform.designsystem.SkyWeather
import io.fitplatform.designsystem.lessMovement
import io.fitplatform.domain.SessionState

/** Into the app or out of it, and how long that takes. */
internal enum class Passing(val ms: Int) { IN(1_150), OUT(1_050) }

/** Nothing when the app only finds out whether someone is signed in. */
internal fun passing(from: SessionState, to: SessionState): Passing? = when {
    from == SessionState.SignedOut && to is SessionState.SignedIn -> Passing.IN
    from is SessionState.SignedIn && to == SessionState.SignedOut -> Passing.OUT
    else -> null
}

/** Signing in, this much of the way the town covers the page, which can be changed for the other. */
internal const val COVERED = 0.18f

/** What shows of the town [at] a part of the way, from 0 to 1. */
internal class LightsFrame(private val way: Passing, private val at: Float) {
    private fun part(from: Float, to: Float) = ((at - from) / (to - from)).coerceIn(0f, 1f)

    /** Signing out, the page is gone at once, and the town is there from the first moment. */
    val shade = (if (way == Passing.IN) part(0f, COVERED) else 1f) * (1 - part(0.8f, 1f))
    val up = if (way == Passing.IN) part(COVERED, 0.46f) else part(0f, 0.28f)
    val lit = if (way == Passing.IN) part(0.34f, 0.76f) else 1 - part(0.3f, 0.76f)
}

/**
 * The [page] of a [session], and the way from one to the other: signing in, the town comes up and its windows light;
 * signing out, they go dark, yours last. Touches go through it: once the page has changed, it is there to use.
 */
@Composable
internal fun TownLights(session: SessionState, page: @Composable (SessionState) -> Unit) {
    var last by remember { mutableStateOf(session) }
    var changed by remember { mutableStateOf(false) }
    val at = remember { Animatable(0f) }
    // Known before anyone signs out, so that not one frame of it shows.
    var still by remember { mutableStateOf(false) }
    val way = if (still) null else passing(last, session)
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(session) {
        still = lessMovement()
        if (way != null && !still) {
            suspend fun go(to: Float) = at.animateTo(to, tween((way.ms * (to - at.value)).toInt(), easing = LinearEasing))
            if (way == Passing.IN) {
                keyboard?.hide()
                go(COVERED)
                changed = true
                // The app's first page is put together in these frames, before the houses come up: nothing moves that could stutter.
                repeat(3) { withFrameNanos { } }
            }
            go(1f)
        }
        at.snapTo(0f)
        last = session
        changed = false
    }
    page(if (way == Passing.IN && !changed) last else session)
    if (way != null) Town(way) { at.value }
}

@Composable
private fun Town(way: Passing, at: () -> Float) =
    Column(Modifier.fillMaxSize().graphicsLayer { alpha = LightsFrame(way, at()).shade }.background(FitColors.Ground).clearAndSetSemantics { }) {
        Box(Modifier.weight(0.64f).fillMaxWidth()) {
            SkyScene(Hills, Modifier.fillMaxSize(), DUSK, SkyWeather.CLEAR, living = false)
            LitStreet({ LightsFrame(way, at()).up }, { LightsFrame(way, at()).lit }, Modifier.fillMaxSize())
        }
        Spacer(Modifier.weight(0.36f))
    }

/** Low, behind the houses, which stand on the ground. */
private val Hills = SkyHills.behind({ _, _ -> 0f }, lift = 40f)

/** The hour lights go on, whatever the time: the sun is down, the first stars are there and the moon isn't up yet. */
private val DUSK = SkyTime(17.9f, 7f, 17f)
