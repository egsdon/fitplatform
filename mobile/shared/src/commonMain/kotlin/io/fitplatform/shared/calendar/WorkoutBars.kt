package io.fitplatform.shared.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.contracts.workout.StepIntent
import io.fitplatform.contracts.workout.StepTarget
import io.fitplatform.contracts.workout.WorkoutDefinition
import io.fitplatform.contracts.workout.WorkoutStep
import io.fitplatform.contracts.workout.WorkoutText
import io.fitplatform.designsystem.FitColors
import io.fitplatform.shared.resolve

/**
 * A workout as it will feel: a bar per step, as wide as it is long and as tall as it is hard, the work in orange.
 * With [labels] the parts are named under it while there are few enough to fit.
 */
@Composable
internal fun WorkoutBars(definition: WorkoutDefinition, units: UnitSystem, height: Dp, modifier: Modifier = Modifier, labels: Boolean = false) {
    val blocks = remember(definition) { definition.blocks().map { steps -> steps.map { it to WorkoutWords.seconds(it.duration).toFloat() } } }
    val all = blocks.flatten()
    if (all.isEmpty()) return
    val least = all.sumOf { it.second.toDouble() }.toFloat() * 0.012f
    val gap = if (all.size > 24) 2.dp else 4.dp
    val named = labels && blocks.size <= 4
    Row(
        modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = WorkoutText.summary(definition, units) },
        horizontalArrangement = Arrangement.spacedBy(gap),
    ) {
        blocks.forEachIndexed { i, steps ->
            if (steps.isEmpty()) return@forEachIndexed
            Column(Modifier.weight(steps.sumOf { maxOf(it.second, least).toDouble() }.toFloat())) {
                Row(Modifier.fillMaxWidth().height(height), horizontalArrangement = Arrangement.spacedBy(gap), verticalAlignment = Alignment.Bottom) {
                    steps.forEach { (step, seconds) ->
                        Box(
                            Modifier.weight(maxOf(seconds, least)).fillMaxHeight(effort(step))
                                .background(if (step.intent == StepIntent.ACTIVE) FitColors.Accent else FitColors.Bar, RoundedCornerShape(if (height > 60.dp) 9.dp else 4.dp)),
                        )
                    }
                }
                if (named) {
                    val work = steps.any { it.first.intent == StepIntent.ACTIVE }
                    Text(
                        WorkoutWords.label(definition.steps[i]).resolve(),
                        Modifier.fillMaxWidth().padding(top = 8.dp),
                        style = MaterialTheme.typography.labelMedium,
                        color = if (work) FitColors.Accent else FitColors.Muted,
                        textAlign = when {
                            blocks.size == 1 -> TextAlign.Center
                            i == 0 -> TextAlign.Start
                            i == blocks.lastIndex -> TextAlign.End
                            else -> TextAlign.Center
                        },
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
    }
}

/** How tall a step stands, 0 to 1: a drawing of its target, not a measurement. */
private fun effort(step: WorkoutStep.Single): Float = when (step.intent) {
    StepIntent.WARMUP, StepIntent.COOLDOWN -> 0.34f
    StepIntent.RECOVERY -> 0.2f
    StepIntent.REST -> 0.1f
    StepIntent.ACTIVE, StepIntent.OTHER -> when (val t = step.target) {
        is StepTarget.HeartRateZone -> 0.2f + 0.16f * t.zone.coerceIn(1, 5)
        StepTarget.Open -> 0.6f
        else -> 1f
    }
}
