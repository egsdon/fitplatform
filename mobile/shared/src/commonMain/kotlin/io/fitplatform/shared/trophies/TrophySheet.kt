package io.fitplatform.shared.trophies

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.designsystem.FitBar
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitMotion
import io.fitplatform.designsystem.FitPrimaryButton
import io.fitplatform.designsystem.FitSheet
import io.fitplatform.shared.Dates
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.trophy_earned_on
import io.fitplatform.shared.resources.trophy_open_run
import io.fitplatform.shared.resources.trophy_spin
import io.fitplatform.shared.ui.TestTags
import org.jetbrains.compose.resources.stringResource

/** One trophy: its badge, large, what earns it, and when it was earned or how far along it is. A tap spins the badge. */
@Composable
internal fun TrophySheet(t: Trophy, units: UnitSystem, onOpenRun: (String) -> Unit, onDismiss: () -> Unit) {
    val run = t.runId?.takeIf { t.earned }
    FitSheet(
        title = TrophyWords.title(t.kind, units).resolve(),
        subtitle = TrophyWords.text(t.kind, units).resolve(),
        onDismiss = onDismiss,
        buttons = if (run == null) null else { sheet ->
            FitPrimaryButton(stringResource(Res.string.trophy_open_run), { sheet.close { onOpenRun(run) } }, Modifier.weight(1f).testTag(TestTags.TROPHY_RUN))
        },
    ) {
        var spins by remember { mutableIntStateOf(0) }
        val turn = remember { Animatable(-180f) }
        LaunchedEffect(spins) {
            if (spins > 0) turn.snapTo(0f)
            turn.animateTo(if (spins > 0) 360f else 0f, tween(if (spins > 0) 900 else 700, easing = FitMotion.Ease))
        }
        Box(Modifier.fillMaxWidth().padding(vertical = 14.dp), Alignment.Center) {
            TrophyBadge(
                t,
                Modifier.graphicsLayer {
                    rotationY = turn.value
                    cameraDistance = 14f * density
                }.clickable(interactionSource = null, indication = null, onClickLabel = stringResource(Res.string.trophy_spin)) { spins++ },
                size = 168.dp,
            )
        }
        val on = t.on
        if (on != null) {
            Text(
                stringResource(Res.string.trophy_earned_on, Dates.dayMonthYear(on).resolve()), Modifier.fillMaxWidth().testTag(TestTags.TROPHY_STATE),
                style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center,
            )
        } else if (t.best > 0.0) {
            FitBar(t.share, color = FitColors.Accent)
            Text(
                TrophyWords.under(t, units, 0).resolve(), Modifier.fillMaxWidth().padding(top = 10.dp).testTag(TestTags.TROPHY_STATE),
                style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center,
            )
        }
    }
}
