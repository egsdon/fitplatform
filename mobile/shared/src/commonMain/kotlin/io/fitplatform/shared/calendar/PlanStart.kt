package io.fitplatform.shared.calendar

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.fitplatform.contracts.api.plan.TrainingGoal
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitPrimaryButton
import io.fitplatform.designsystem.RowLine
import io.fitplatform.designsystem.SectionTitle
import io.fitplatform.designsystem.SkyDot
import io.fitplatform.designsystem.SkyHills
import io.fitplatform.designsystem.SkyLine
import io.fitplatform.designsystem.SkyRunner
import io.fitplatform.designsystem.TrailColor
import io.fitplatform.designsystem.part
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.home_make_plan
import io.fitplatform.shared.resources.plan_coming_up
import io.fitplatform.shared.resources.plan_start_title
import io.fitplatform.shared.ui.SkyTop
import io.fitplatform.shared.ui.TestTags
import kotlin.math.sin
import org.jetbrains.compose.resources.stringResource

/** How high the hill of a goal is, of the marathon's. A picture, not a measure. */
private fun climb(goal: TrainingGoal) = when (goal) {
    TrainingGoal.FIRST_FIVE_K -> 0.15f
    TrainingGoal.FIVE_K -> 0.25f
    TrainingGoal.GENERAL_FITNESS -> 0.4f
    TrainingGoal.TEN_K -> 0.5f
    TrainingGoal.HALF_MARATHON -> 0.75f
    TrainingGoal.MARATHON -> 1f
}

/** Where the way up ends, of the width. */
private const val SUMMIT = 0.84f

internal val GoalLine = listOf(SkyLine(TrailColor, to = SUMMIT, dotted = true))
internal val GoalFlag = SkyDot(SUMMIT, 7.dp, FitColors.White)

/** The hill to a goal: the longer the race, the higher it goes. It grows and sinks as another one is picked. */
@Composable
internal fun goalHills(goal: TrainingGoal): SkyHills {
    val high by animateFloatAsState(climb(goal), tween(650, easing = FastOutSlowInEasing), label = "climb")
    return remember(high) {
        SkyHills.behind({ x, w ->
            val t = x / w
            val up = (t / SUMMIT).coerceIn(0f, 1f)
            val rise = up * up * (3 - 2 * up)
            val down = ((t - SUMMIT) / (1 - SUMMIT)).coerceAtLeast(0f)
            26f + 92f * high * (rise - 0.25f * down * down) + 5f * sin(t * 15f) * (1 - rise)
        }, lift = 62f)
    }
}

/** The top of Plan while there is none: the hill to the goal picked below, with someone on the way up. */
@Composable
internal fun PlanStartTop(goal: TrainingGoal) = SkyTop(
    hills = goalHills(goal), room = 176.dp, lines = GoalLine, dots = listOf(GoalFlag), runner = SkyRunner(to = SUMMIT),
) {
    Text(stringResource(Res.string.plan_start_title), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium)
}

/** Plan while there is none: what the next one is for, and any workouts of your own still to come. */
internal fun LazyListScope.planStartParts(
    s: CalendarUiState,
    goal: TrainingGoal,
    /** The sky above has other words. */
    titled: Boolean,
    onGoal: (TrainingGoal) -> Unit,
    onNewPlan: (TrainingGoal) -> Unit,
    onOpenWorkout: (String) -> Unit,
) {
    if (titled) part(key = "goals-title") { SectionTitle(stringResource(Res.string.plan_start_title)) }
    part(key = "goals") { GoalTiles(goal, s.units, onGoal) }
    part(key = "make", top = 14.dp) { FitPrimaryButton(stringResource(Res.string.home_make_plan), { onNewPlan(goal) }, Modifier.fillMaxWidth().testTag(TestTags.NEW_PLAN)) }
    val coming = s.coming
    if (coming.isEmpty()) return
    part(key = "coming", top = 26.dp) { Text(stringResource(Res.string.plan_coming_up), Modifier.padding(bottom = 2.dp), style = MaterialTheme.typography.titleLarge) }
    coming.forEachIndexed { i, day ->
        part(key = day.date.toString(), top = 0.dp) {
            if (i > 0) RowLine()
            DayRow(day.copy(activities = emptyList()), s, emptySet(), onOpenWorkout, {}, {})
        }
    }
}
