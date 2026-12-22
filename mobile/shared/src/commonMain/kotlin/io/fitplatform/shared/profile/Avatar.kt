package io.fitplatform.shared.profile

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.fitplatform.designsystem.FitColors
import org.koin.compose.viewmodel.koinViewModel

/** Your picture in a circle, or your initials without one. Its name for screen readers is up to what holds it. */
@Composable
internal fun Avatar(name: String, photo: ImageBitmap?, size: Dp, modifier: Modifier = Modifier) {
    Box(modifier.size(size).clip(CircleShape).background(FitColors.Lifted).clearAndSetSemantics { }, contentAlignment = Alignment.Center) {
        if (photo != null) {
            Image(photo, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            val style = when {
                size >= 96.dp -> MaterialTheme.typography.headlineLarge
                size >= 56.dp -> MaterialTheme.typography.titleLarge
                else -> MaterialTheme.typography.titleSmall
            }
            Text(initials(name), style = style)
        }
    }
}

/** The small picture at the top of Home, leading to your profile. */
@Composable
internal fun AvatarButton(name: String, contentDescription: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val vm = koinViewModel<PhotoViewModel>()
    val s by vm.state.collectAsStateWithLifecycle()
    LifecycleResumeEffect(Unit) {
        vm.refresh()
        onPauseOrDispose { }
    }
    Surface(onClick, modifier.size(48.dp).semantics { this.contentDescription = contentDescription }, shape = CircleShape, color = FitColors.Lifted, contentColor = FitColors.White) {
        Avatar(name, s.photo, 48.dp)
    }
}
