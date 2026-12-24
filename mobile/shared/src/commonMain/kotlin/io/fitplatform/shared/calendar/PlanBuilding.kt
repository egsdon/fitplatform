package io.fitplatform.shared.calendar

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.fitplatform.contracts.api.plan.PlanStatus
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitMotion
import io.fitplatform.designsystem.FitPrimaryButton
import io.fitplatform.designsystem.LocalSky
import io.fitplatform.designsystem.SkyDot
import io.fitplatform.designsystem.SkyLine
import io.fitplatform.designsystem.SkyScene
import io.fitplatform.designsystem.SkyTime
import io.fitplatform.designsystem.SkyWeather
import io.fitplatform.designsystem.TrailColor
import io.fitplatform.designsystem.pageTopPadding
import io.fitplatform.domain.Plan
import io.fitplatform.shared.Dates
import io.fitplatform.shared.reminders.RunDayReminderRow
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.count_weeks
import io.fitplatform.shared.resources.plan_building
import io.fitplatform.shared.resources.plan_building_week
import io.fitplatform.shared.resources.plan_built
import io.fitplatform.shared.resources.plan_first_run
import io.fitplatform.shared.resources.plan_see
import io.fitplatform.shared.resources.runs_count
import io.fitplatform.shared.ui.SkyLineText
import io.fitplatform.shared.ui.TestTags
import kotlinx.coroutines.flow.first
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/**
 * A plan on its way onto the calendar: the road through its weeks is run from the first to the last while the night over
 * it turns to morning. It gets to the end only once the server has the plan, and then says what it comes to.
 */
@Composable
internal fun PlanBuilding(plan: Plan, today: LocalDate, units: UnitSystem, onDone: () -> Unit) {
    val weeks = plan.weeks
    val approved by rememberUpdatedState(plan.summary.status != PlanStatus.DRAFT)
    val road = remember { Animatable(0f) }
    var ready by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        road.animateTo(ALMOST, tween(ROAD_MS, easing = LinearEasing))
        snapshotFlow { approved }.first { it }
        road.animateTo(1f, tween(LAST_MS, easing = FitMotion.Ease))
        ready = true
    }
    // The last week, with room for its dot.
    val end = minOf(1 - 0.5f / weeks.size.coerceAtLeast(1), 0.95f)
    // The weeks as they were when it opened: the answer replaces the plan on the way.
    val hills = remember { planHills(weeks.map { it.planned.seconds }.let { if (it.size < 2) listOf(1, 2) else it }, foot = 190f, tall = 150f, lift = 310f) }
    val lines = remember { listOf(SkyLine(TrailColor, to = end, dotted = true), SkyLine(FitColors.Accent, to = end)) }
    val dots = remember { listOf(SkyDot(end, 7.dp, FitColors.White), SkyDot(end, 9.dp, FitColors.Accent, pulse = true)) }
    val gone = remember { { road.value * end } }
    val living = LocalSky.current.living
    Box(Modifier.fillMaxSize().background(FitColors.Ground)) {
        // Two skies over the same hills, one coming through the other: nothing is worked out again on the way.
        SkyScene(hills, Modifier.fillMaxSize(), NIGHT, SkyWeather.CLEAR, living, lines, gone = gone, wordsDownTo = WORDS)
        SkyScene(
            hills, Modifier.fillMaxSize().graphicsLayer { alpha = ((road.value - 0.25f) / 0.75f).coerceIn(0f, 1f) }, MORNING, SkyWeather.CLEAR, living, lines, dots, gone = gone, wordsDownTo = WORDS,
        )
        Column(Modifier.align(Alignment.TopCenter).widthIn(max = 720.dp).fillMaxWidth().padding(horizontal = 22.dp).padding(top = pageTopPadding())) {
            AnimatedContent(ready, transitionSpec = { (fadeIn(tween(320)) + slideInVertically(tween(420, easing = FitMotion.Ease)) { it / 6 }) togetherWith fadeOut(tween(140)) using SizeTransform(clip = false) }, label = "words") { done ->
                Column {
                    Text(
                        stringResource(if (done) Res.string.plan_built else Res.string.plan_building),
                        Modifier.semantics { heading(); liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.displaySmall,
                    )
                    if (done) Built(plan, today, units) else WeekPassing(plan) { road.value }
                }
            }
        }
        AnimatedVisibility(
            ready, Modifier.align(Alignment.BottomCenter).widthIn(max = 720.dp),
            enter = fadeIn(tween(320, 180)) + slideInVertically(tween(420, 180, FitMotion.Ease)) { it / 2 },
        ) {
            Column(Modifier.navigationBarsPadding().padding(horizontal = 22.dp, vertical = 18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                RunDayReminderRow()
                FitPrimaryButton(stringResource(Res.string.plan_see), onDone, Modifier.fillMaxWidth().testTag(TestTags.PLAN_BUILT))
            }
        }
    }
}

/** The week the road is at, and what that part of the plan is for. */
@Composable
private fun WeekPassing(plan: Plan, along: () -> Float) {
    val weeks = plan.weeks
    val now by remember(weeks.size) { derivedStateOf { (along() * weeks.size).toInt().coerceIn(0, (weeks.size - 1).coerceAtLeast(0)) } }
    Column(Modifier.clearAndSetSemantics { }) {
        SkyLineText(stringResource(Res.string.plan_building_week, now + 1, weeks.size))
        val phase = weeks.getOrNull(now)?.phase ?: return@Column
        AnimatedContent(phase, transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(90)) using SizeTransform(clip = false) }, label = "phase") {
            Text(TrainingFormat.phase(it).resolve(), Modifier.padding(top = 2.dp), style = MaterialTheme.typography.titleLarge, color = FitColors.Accent)
        }
    }
}

/** "37 weeks, 148 runs", and the first of them. */
@Composable
private fun Built(plan: Plan, today: LocalDate, units: UnitSystem) {
    val workouts = plan.weeks.flatMap { it.workouts }.filterNot { it.isStrength }
    val size = listOf(
        pluralStringResource(Res.plurals.count_weeks, plan.weeks.size, plan.weeks.size),
        pluralStringResource(Res.plurals.runs_count, workouts.size, workouts.size),
    )
    SkyLineText(size.joinToString(", "))
    workouts.filter { it.scheduledOn >= today }.minByOrNull { it.scheduledOn }?.let { first ->
        SkyLineText(stringResource(Res.string.plan_first_run, Dates.comingWords(first.scheduledOn, today).resolve(), WorkoutWords.nameAndSize(first, units).resolve()))
    }
}

/** How far the road goes before the server has answered. */
private const val ALMOST = 0.86f
private const val ROAD_MS = 2_600
private const val LAST_MS = 700
private val WORDS = 380.dp
private val NIGHT = SkyTime(4.6f, 7f, 18f, moonAge = 0.4f)
private val MORNING = SkyTime(7.9f, 7f, 18f, moonAge = 0.4f)
