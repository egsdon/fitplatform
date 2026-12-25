package io.fitplatform.shared.profile

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitIcons
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.plus_title
import org.jetbrains.compose.resources.stringResource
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

/** Your own picture, as this phone has it. */
@Composable
internal fun ownPhoto(): ImageBitmap? {
    val vm = koinViewModel<PhotoViewModel>()
    val s by vm.state.collectAsStateWithLifecycle()
    LifecycleResumeEffect(Unit) {
        vm.refresh()
        onPauseOrDispose { }
    }
    return s.photo
}

/** The small picture at the top of Home, leading to your profile. In gold with [plus]. */
@Composable
internal fun AvatarButton(name: String, contentDescription: String, onClick: () -> Unit, modifier: Modifier = Modifier, plus: Boolean = false) {
    val photo = ownPhoto()
    val has = stringResource(Res.string.plus_title)
    Box {
        Surface(
            onClick,
            modifier.size(48.dp).semantics {
                this.contentDescription = contentDescription
                if (plus) stateDescription = has
            },
            shape = CircleShape, color = if (plus) Color.Transparent else FitColors.Lifted, contentColor = FitColors.White,
        ) {
            Box(contentAlignment = Alignment.Center) { Avatar(name, photo, if (plus) 40.dp else 48.dp) }
        }
        if (plus) PlusRing(48.dp, 2.dp, 18.dp, Alignment.BottomEnd)
    }
}

/** What Plus puts around your picture: a ring as gold as the last sun, with a spark on it. */
@Composable
internal fun PlusRing(size: Dp, width: Dp, spark: Dp, at: Alignment, modifier: Modifier = Modifier) = Box(modifier.size(size)) {
    Spacer(Modifier.matchParentSize().border(width, Brush.sweepGradient(PlusGold), CircleShape))
    Box(Modifier.align(at).size(spark).background(FitColors.Done, CircleShape), Alignment.Center) { Icon(FitIcons.Sparkle, null, Modifier.size(spark * 0.72f), tint = FitColors.OnAccent) }
}

/** Round and back to where it began. */
internal val PlusGold = listOf(FitColors.Done, FitColors.Accent, FitColors.White, FitColors.Done, FitColors.Accent, FitColors.Done)
