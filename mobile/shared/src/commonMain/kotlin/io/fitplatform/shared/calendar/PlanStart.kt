package io.fitplatform.shared.calendar

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.fitplatform.contracts.api.plan.PlanFocus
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
import kotlin.math.PI
import kotlin.math.sin
import org.jetbrains.compose.resources.stringResource

/** What a plan is for: a race, or a purpose without one. */
@Immutable
data class PlanAim(val goal: TrainingGoal, val focus: PlanFocus? = null)

/** How high the hill of a race is, of the marathon's. A picture, not a measure. */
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

/**
 * How high the way is at [t] of the width, 0 to 1. The longer the race, the higher it goes; a purpose has the way its
 * training feels: sharp climbs for VO2max, one steep one for speed, a long rise for endurance, level ground to stay as
 * fit as you are, and down before up after a break.
 */
internal fun goalHeight(aim: PlanAim, t: Float): Float {
    val up = (t / SUMMIT).coerceIn(0f, 1f)
    val rise = up * up * (3 - 2 * up)
    val down = ((t - SUMMIT) / (1 - SUMMIT)).coerceIn(0f, 1f)
    val rolling = 0.055f * sin(t * 15f)
    return when (aim.focus) {
        PlanFocus.VO2MAX -> {
            val climbs = sin(PI.toFloat() * 3.5f * up)
            0.4f * rise + (0.12f + 0.28f * up) * climbs * climbs - 0.3f * down
        }
        PlanFocus.SPEED -> 0.75f * up * up * up * up + rolling * (1 - rise) - 0.3f * down * down
        PlanFocus.ENDURANCE -> 0.7f * up + 0.3f * rolling - 0.12f * down * down
        PlanFocus.MAINTAIN -> 0.34f + 0.35f * rolling
        PlanFocus.COMEBACK -> 0.42f * (1 - up) * (1 - up) + 0.62f * rise - 0.15f * down * down
        PlanFocus.FITNESS, null -> climb(aim.goal) * (rise - 0.25f * down * down) + rolling * (1 - rise)
    }
}

/** The hill to a goal. It turns into the next one as another is picked. */
@Composable
internal fun goalHills(aim: PlanAim): SkyHills {
    val to = remember(aim) { FloatArray(HEIGHTS + 1) { goalHeight(aim, it.toFloat() / HEIGHTS) } }
    var from by remember { mutableStateOf(to) }
    var next by remember { mutableStateOf(to) }
    val turned = remember { Animatable(1f) }
    LaunchedEffect(to) {
        if (to === next) return@LaunchedEffect
        val (a, b, p) = Triple(from, next, turned.value)
        from = FloatArray(to.size) { a[it] + (b[it] - a[it]) * p }
        next = to
        turned.snapTo(0f)
        turned.animateTo(1f, tween(650, easing = FastOutSlowInEasing))
    }
    val p = turned.value
    return remember(from, next, p) {
        val (a, b) = from to next
        SkyHills.behind({ x, w ->
            val at = (x / w).coerceIn(0f, 1f) * HEIGHTS
            val i = at.toInt().coerceAtMost(HEIGHTS - 1)
            val was = a[i] + (a[i + 1] - a[i]) * (at - i)
            val will = b[i] + (b[i + 1] - b[i]) * (at - i)
            26f + 92f * (was + (will - was) * p)
        }, lift = 62f)
    }
}

/** Between how many heights a hill is drawn. */
private const val HEIGHTS = 64

/** The hill to a goal under the page's words, with someone on the way up. */
@Composable
internal fun GoalTop(aim: PlanAim, modifier: Modifier = Modifier, words: @Composable ColumnScope.() -> Unit) =
    SkyTop(modifier, goalHills(aim), room = 176.dp, lines = GoalLine, dots = listOf(GoalFlag), runner = SkyRunner(to = SUMMIT), content = words)

/** The top of Plan while there is none: the hill to the goal picked below, with someone on the way up. */
@Composable
internal fun PlanStartTop(aim: PlanAim) = GoalTop(aim) {
    Text(stringResource(Res.string.plan_start_title), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium)
}

/** Plan while there is none: what the next one is for, and any workouts of your own still to come. */
internal fun LazyListScope.planStartParts(
    s: CalendarUiState,
    aim: PlanAim,
    /** The sky above has other words. */
    titled: Boolean,
    onAim: (PlanAim) -> Unit,
    onNewPlan: (PlanAim) -> Unit,
    onOpenWorkout: (String) -> Unit,
) {
    if (titled) part(key = "goals-title") { SectionTitle(stringResource(Res.string.plan_start_title)) }
    part(key = "goals") { GoalTiles(aim, s.units, onAim) }
    part(key = "make", top = 14.dp) { FitPrimaryButton(stringResource(Res.string.home_make_plan), { onNewPlan(aim) }, Modifier.fillMaxWidth().testTag(TestTags.NEW_PLAN)) }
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
