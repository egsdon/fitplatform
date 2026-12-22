package io.fitplatform.shared.calendar

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.coach.HeartRateZoneDto
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.contracts.workout.EstimateContext
import io.fitplatform.contracts.workout.StepDuration
import io.fitplatform.contracts.workout.StepIntent
import io.fitplatform.contracts.workout.StepTarget
import io.fitplatform.contracts.workout.WorkoutDefinition
import io.fitplatform.contracts.workout.WorkoutStep
import io.fitplatform.designsystem.FitCard
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitIcons
import io.fitplatform.designsystem.FitPage
import io.fitplatform.designsystem.FitSecondaryButton
import io.fitplatform.designsystem.RoundButton
import io.fitplatform.designsystem.part
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.ProgressRepository
import io.fitplatform.domain.TrainingRepository
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.action_close
import io.fitplatform.shared.resources.start_blank
import io.fitplatform.shared.resources.start_easy
import io.fitplatform.shared.resources.start_easy_line
import io.fitplatform.shared.resources.start_intervals
import io.fitplatform.shared.resources.start_intervals_line
import io.fitplatform.shared.resources.start_long
import io.fitplatform.shared.resources.start_long_line
import io.fitplatform.shared.resources.start_strength
import io.fitplatform.shared.resources.start_strength_line
import io.fitplatform.shared.resources.start_tempo
import io.fitplatform.shared.resources.start_tempo_line
import io.fitplatform.shared.resources.start_title
import io.fitplatform.shared.ui.PageTitle
import io.fitplatform.shared.ui.SkyTop
import io.fitplatform.shared.ui.TestTags
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt

/** The shapes a new workout can begin as, to change from there. */
enum class WorkoutStart(val title: StringResource, val line: StringResource?, val sport: Sport = Sport.RUNNING) {
    EASY(Res.string.start_easy, Res.string.start_easy_line),
    LONG(Res.string.start_long, Res.string.start_long_line),
    INTERVALS(Res.string.start_intervals, Res.string.start_intervals_line),
    TEMPO(Res.string.start_tempo, Res.string.start_tempo_line),
    STRENGTH(Res.string.start_strength, Res.string.start_strength_line, Sport.STRENGTH),
    BLANK(Res.string.start_blank, null),
    ;

    /** Its steps, at the paces predicted for the athlete ([paces], meters to seconds per km) or by heart-rate zone without them. */
    internal fun steps(paces: Map<Int, Int> = emptyMap()): List<WorkoutStep> {
        fun at(meters: Int, zone: Int): StepTarget = paces[meters]?.let { StepTarget.Pace(it, toleranceSeconds = 5) } ?: StepTarget.HeartRateZone(zone)
        fun step(intent: StepIntent, duration: StepDuration, target: StepTarget = StepTarget.Open) = WorkoutStep.Single(intent, duration, target)
        return when (this) {
            EASY -> listOf(step(StepIntent.ACTIVE, StepDuration.Time(45 * 60), StepTarget.HeartRateZone(2)))
            LONG -> listOf(step(StepIntent.ACTIVE, StepDuration.Time(90 * 60), StepTarget.HeartRateZone(2)))
            INTERVALS -> listOf(
                step(StepIntent.WARMUP, StepDuration.Distance(2_000)),
                WorkoutStep.Repeat(5, listOf(step(StepIntent.ACTIVE, StepDuration.Distance(800), at(5_000, 5)), step(StepIntent.RECOVERY, StepDuration.Time(90)))),
                step(StepIntent.COOLDOWN, StepDuration.Distance(2_000)),
            )
            TEMPO -> listOf(
                step(StepIntent.WARMUP, StepDuration.Time(10 * 60)),
                step(StepIntent.ACTIVE, StepDuration.Time(20 * 60), at(21_097, 4)),
                step(StepIntent.COOLDOWN, StepDuration.Time(10 * 60)),
            )
            STRENGTH -> listOf(step(StepIntent.ACTIVE, StepDuration.Time(45 * 60)))
            BLANK -> listOf(step(StepIntent.ACTIVE, StepDuration.Time(30 * 60)))
        }
    }
}

/** What the server knows of the athlete's paces, to offer while a workout is written. Without a connection there are none. */
class KnownPaces(private val progress: ProgressRepository, private val training: TrainingRepository) {
    /** Race distance in meters to the pace you would run it at now, in seconds per km. */
    suspend fun race(): Map<Int, Int> =
        (progress.progress(12) as? Outcome.Success)?.value?.timesNow.orEmpty()
            .associate { it.distanceMeters.roundToInt() to (it.seconds * 1000.0 / it.distanceMeters).roundToInt() }

    suspend fun zones(): List<HeartRateZoneDto> = (training.runningZones() as? Outcome.Success)?.value?.heartRate.orEmpty()

    /** For a workout's time and distance: the current plan's zone paces. */
    suspend fun estimate(today: LocalDate): EstimateContext {
        val plan = training.cachedCalendar(today, today)?.currentPlan ?: return EstimateContext()
        val inputs = (training.plan(plan.id) as? Outcome.Success)?.value?.inputs ?: return EstimateContext()
        return EstimateContext(paceSecondsPerKmByZone = inputs.zonePacesSecondsPerKm, maxHr = inputs.maxHr)
    }
}

/** "What kind of workout?": each opens in the editor, ready to change. */
@Composable
fun NewWorkoutScreen(onBack: () -> Unit, onPick: (WorkoutStart) -> Unit) {
    FitPage(
        sky = true,
        top = { SkyTop(room = 72.dp) },
        bar = {
            RoundButton(FitIcons.Close, stringResource(Res.string.action_close), onBack, Modifier.testTag(TestTags.BACK))
            PageTitle(stringResource(Res.string.start_title))
        },
    ) {
        WorkoutStart.entries.filter { it != WorkoutStart.BLANK }.forEach { start ->
            part(key = start.name) {
                FitCard(Modifier.padding(bottom = 10.dp).testTag(TestTags.workoutStart(start.name)), onClick = { onPick(start) }) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(start.title), style = MaterialTheme.typography.headlineSmall)
                            start.line?.let { Text(stringResource(it), style = MaterialTheme.typography.bodyMedium, color = FitColors.Muted) }
                        }
                        Box(Modifier.width(104.dp).clearAndSetSemantics { }) {
                            WorkoutPicture(WorkoutDefinition(sport = start.sport, name = "", steps = start.steps()), UnitSystem.METRIC, height = 46.dp)
                        }
                    }
                }
            }
        }
        part(key = "blank", top = 6.dp) {
            FitSecondaryButton(
                stringResource(Res.string.start_blank), { onPick(WorkoutStart.BLANK) },
                Modifier.fillMaxWidth().testTag(TestTags.workoutStart(WorkoutStart.BLANK.name)), icon = FitIcons.Plus, container = FitColors.Ground,
            )
        }
    }
}
