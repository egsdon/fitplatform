package io.fitplatform.shared.progress

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.contracts.api.progress.ProgressDto
import io.fitplatform.designsystem.ChartSeries
import io.fitplatform.designsystem.EmptyState
import io.fitplatform.designsystem.FitBarChart
import io.fitplatform.designsystem.FitCard
import io.fitplatform.designsystem.FitIcons
import io.fitplatform.designsystem.FitLineChart
import io.fitplatform.designsystem.FitPrimaryButton
import io.fitplatform.designsystem.MessageBanner
import io.fitplatform.designsystem.SectionHeader
import io.fitplatform.designsystem.StatTile
import io.fitplatform.designsystem.chartColors
import io.fitplatform.shared.activities.ActivityFormat
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.action_try_again
import io.fitplatform.shared.resources.progress_consistency
import io.fitplatform.shared.resources.progress_consistency_note
import io.fitplatform.shared.resources.progress_empty_text
import io.fitplatform.shared.resources.progress_empty_title
import io.fitplatform.shared.resources.progress_error_text
import io.fitplatform.shared.resources.progress_error_title
import io.fitplatform.shared.resources.progress_fatigue
import io.fitplatform.shared.resources.progress_fatigue_legend
import io.fitplatform.shared.resources.progress_fitness
import io.fitplatform.shared.resources.progress_fitness_estimate
import io.fitplatform.shared.resources.progress_fitness_legend
import io.fitplatform.shared.resources.progress_load
import io.fitplatform.shared.resources.progress_load_description
import io.fitplatform.shared.resources.progress_load_note
import io.fitplatform.shared.resources.progress_load_on
import io.fitplatform.shared.resources.progress_longest
import io.fitplatform.shared.resources.progress_measure_distance
import io.fitplatform.shared.resources.progress_measure_time
import io.fitplatform.shared.resources.progress_not_known
import io.fitplatform.shared.resources.progress_of_weeks
import io.fitplatform.shared.resources.progress_prediction_description
import io.fitplatform.shared.resources.progress_predictions
import io.fitplatform.shared.resources.progress_predictions_note
import io.fitplatform.shared.resources.progress_records
import io.fitplatform.shared.resources.progress_records_note
import io.fitplatform.shared.resources.progress_running
import io.fitplatform.shared.resources.progress_running_note
import io.fitplatform.shared.resources.progress_streak_now
import io.fitplatform.shared.resources.progress_subtitle
import io.fitplatform.shared.resources.progress_today
import io.fitplatform.shared.resources.progress_vo2max_description
import io.fitplatform.shared.resources.progress_vo2max_label
import io.fitplatform.shared.resources.progress_vo2max_note
import io.fitplatform.shared.resources.progress_vo2max_series
import io.fitplatform.shared.resources.progress_weeks_with_runs
import io.fitplatform.shared.resources.stat_calculated
import io.fitplatform.shared.resources.tab_progress
import io.fitplatform.shared.resources.unit_weeks_short
import io.fitplatform.shared.ui.GarminDerivedNote
import io.fitplatform.shared.ui.TabPage
import io.fitplatform.shared.ui.TestTags
import kotlinx.datetime.TimeZone
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

/** The Progress tab: weekly running, consistency, load, the VO2max estimate, race predictions and records. */
@Composable
fun ProgressScreen(onOpenActivity: (String) -> Unit) {
    val vm = koinViewModel<ProgressViewModel>()
    val s by vm.state.collectAsStateWithLifecycle()

    // Fetched again when you come back to the tab: a run uploaded meanwhile changes it.
    var shownBefore by rememberSaveable { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        if (shownBefore) vm.refresh() else shownBefore = true
        onPauseOrDispose { }
    }

    TabPage(title = stringResource(Res.string.tab_progress), subtitle = stringResource(Res.string.progress_subtitle)) {
        if (s.progress?.garminSourced == true) GarminDerivedNote()
        RangeSwitch(s.weeks, vm::setRange)
        s.error?.let { MessageBanner(it, isError = true) }
        val p = s.progress
        when {
            p != null -> Progress(p, s, vm, onOpenActivity)
            s.loading -> Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            else -> EmptyState(
                icon = FitIcons.Progress,
                title = stringResource(Res.string.progress_error_title),
                message = stringResource(Res.string.progress_error_text),
                action = { FitPrimaryButton(text = stringResource(Res.string.action_try_again), onClick = vm::refresh) },
            )
        }
    }
}

@Composable
private fun ColumnScope.Progress(p: ProgressDto, s: ProgressState, vm: ProgressViewModel, onOpenActivity: (String) -> Unit) {
    if (p.weeks.none { it.runs > 0 } && p.records.isEmpty()) {
        EmptyState(
            icon = FitIcons.Progress,
            title = stringResource(Res.string.progress_empty_title),
            message = stringResource(Res.string.progress_empty_text),
        )
        return
    }
    Running(p, s, vm)
    Consistency(p)
    Load(p, s, vm)
    Fitness(p, s.units)
    Records(p, onOpenActivity)
}

@Composable
private fun RangeSwitch(weeks: Int, onRange: (Int) -> Unit) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        ProgressDto.RANGES.forEachIndexed { i, w ->
            SegmentedButton(
                selected = weeks == w,
                onClick = { onRange(w) },
                shape = SegmentedButtonDefaults.itemShape(i, ProgressDto.RANGES.size),
                modifier = Modifier.testTag(TestTags.progressRange(w)),
                label = { Text(ProgressFormat.rangeLabel(w).resolve()) },
            )
        }
    }
}

@Composable
private fun Running(p: ProgressDto, s: ProgressState, vm: ProgressViewModel) {
    val selected = (s.selectedWeek ?: p.weeks.lastIndex).coerceIn(0, p.weeks.lastIndex)
    val values = p.weeks.map { ProgressFormat.volume(it, s.measure, s.units) }
    SectionHeader(stringResource(Res.string.progress_running))
    FitCard(Modifier.testTag(TestTags.PROGRESS_RUNNING)) {
        SingleChoiceSegmentedButtonRow(Modifier.padding(bottom = 12.dp)) {
            VolumeMeasure.entries.forEachIndexed { i, m ->
                SegmentedButton(
                    selected = s.measure == m,
                    onClick = { vm.setMeasure(m) },
                    shape = SegmentedButtonDefaults.itemShape(i, VolumeMeasure.entries.size),
                    label = {
                        Text(stringResource(if (m == VolumeMeasure.TIME) Res.string.progress_measure_time else Res.string.progress_measure_distance))
                    },
                )
            }
        }
        FitBarChart(
            values = values,
            selected = selected,
            onSelect = vm::selectWeek,
            barDescription = { i -> ProgressFormat.weekDescription(p.weeks[i], s.units, i == p.weeks.lastIndex).resolve() },
            tickLabel = { ProgressFormat.volumeTick(it, s.measure, s.units).resolve() },
            xLabels = weekLabels(p),
            outlinedLast = true,
        )
        Text(
            ProgressFormat.weekDescription(p.weeks[selected], s.units, selected == p.weeks.lastIndex).resolve(),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(top = 10.dp),
        )
        Note(stringResource(Res.string.progress_running_note))
        p.notes["weeks"]?.let { Note(it) }
    }
}

/** First, middle and last week's Monday, so a long range stays readable. */
@Composable
private fun weekLabels(p: ProgressDto): Map<Int, String> =
    listOf(0, p.weeks.lastIndex / 2, p.weeks.lastIndex).distinct().associateWith { ProgressFormat.shortDate(p.weeks[it].startsOn).resolve() }

@Composable
private fun Consistency(p: ProgressDto) {
    val c = p.consistency
    val weeks = stringResource(Res.string.unit_weeks_short)
    SectionHeader(stringResource(Res.string.progress_consistency))
    FitCard {
        Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            StatTile(
                "${c.weeksWithRunning}",
                stringResource(Res.string.progress_weeks_with_runs),
                unit = stringResource(Res.string.progress_of_weeks, c.fullWeeks),
            )
            StatTile("${c.currentStreakWeeks}", stringResource(Res.string.progress_streak_now), unit = weeks)
            StatTile("${c.longestStreakWeeks}", stringResource(Res.string.progress_longest), unit = weeks)
        }
        Note(stringResource(Res.string.progress_consistency_note))
    }
}

@Composable
private fun Load(p: ProgressDto, s: ProgressState, vm: ProgressViewModel) {
    SectionHeader(stringResource(Res.string.progress_load))
    FitCard(Modifier.testTag(TestTags.PROGRESS_LOAD)) {
        if (p.load.isEmpty()) {
            Text(stringResource(Res.string.progress_not_known), style = MaterialTheme.typography.titleMedium)
            p.notes["load"]?.let { Note(it) }
            return@FitCard
        }
        val colors = chartColors()
        val selected = (s.selectedDay ?: p.load.lastIndex).coerceIn(0, p.load.lastIndex)
        val point = p.load[selected]
        Legend(
            listOf(
                stringResource(Res.string.progress_fitness_legend) to (colors[0] to false),
                stringResource(Res.string.progress_fatigue_legend) to (colors[1] to true),
            ),
        )
        FitLineChart(
            series = listOf(
                ChartSeries(stringResource(Res.string.progress_fitness), p.load.map { it.fitness }, colors[0]),
                ChartSeries(stringResource(Res.string.progress_fatigue), p.load.map { it.fatigue }, colors[1], dashed = true),
            ),
            selected = selected,
            onSelect = vm::selectDay,
            tickLabel = { ProgressFormat.tick(it).resolve() },
            xLabels = listOf(0, p.load.lastIndex / 2, p.load.lastIndex).distinct().associateWith { ProgressFormat.shortDate(p.load[it].date).resolve() },
            description = stringResource(Res.string.progress_load_description, ProgressFormat.loadLine(p.load.last()).resolve()),
            modifier = Modifier.padding(top = 8.dp),
        )
        Text(
            stringResource(
                Res.string.progress_load_on,
                if (selected == p.load.lastIndex) stringResource(Res.string.progress_today) else ProgressFormat.shortDate(point.date).resolve(),
                ProgressFormat.loadLine(point).resolve(),
            ),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(top = 10.dp),
        )
        Note(stringResource(Res.string.progress_load_note))
        p.notes["load"]?.let { Note(it) }
    }
}

@Composable
private fun Legend(items: List<Pair<String, Pair<Color, Boolean>>>) {
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.clearAndSetSemantics { }) {
        items.forEach { (name, style) ->
            val (color, dashed) = style
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Canvas(Modifier.size(width = 18.dp, height = 10.dp)) {
                    drawLine(
                        color, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), strokeWidth = 2.dp.toPx(),
                        pathEffect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx())) else null,
                    )
                }
                Text(name, style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@Composable
private fun Fitness(p: ProgressDto, units: UnitSystem) {
    SectionHeader(stringResource(Res.string.progress_fitness_estimate))
    FitCard(Modifier.testTag(TestTags.PROGRESS_FITNESS)) {
        val latest = p.vo2max.lastOrNull()
        if (latest == null) {
            Text(stringResource(Res.string.progress_not_known), style = MaterialTheme.typography.titleMedium)
            p.notes["vo2max"]?.let { Note(it) }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatTile(ProgressFormat.decimalText(latest.vo2max).resolve(), stringResource(Res.string.progress_vo2max_label), unit = "ml/kg/min", modifier = Modifier.weight(1f))
                CalculatedPill()
            }
            if (p.vo2max.size > 1) {
                val byWeek = p.weeks.map { w -> p.vo2max.firstOrNull { it.weekOf == w.startsOn }?.vo2max }
                FitLineChart(
                    series = listOf(ChartSeries(stringResource(Res.string.progress_vo2max_series), byWeek, chartColors()[0])),
                    selected = null,
                    onSelect = {},
                    tickLabel = { ProgressFormat.tick(it).resolve() },
                    xLabels = weekLabels(p),
                    description = stringResource(
                        Res.string.progress_vo2max_description,
                        ProgressFormat.decimalText(p.vo2max.first().vo2max).resolve(),
                        ProgressFormat.decimalText(latest.vo2max).resolve(),
                    ),
                    zeroBased = false,
                    height = 120.dp,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            Note(stringResource(Res.string.progress_vo2max_note))
        }

        Text(stringResource(Res.string.progress_predictions), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 16.dp))
        if (p.predictions.isEmpty()) {
            p.notes["predictions"]?.let { Note(it) }
        } else {
            p.predictions.forEach { r ->
                val name = ProgressFormat.raceName(r.distanceMeters, units).resolve()
                val value = ProgressFormat.prediction(r.distanceMeters, r.seconds, units).resolve()
                val description = stringResource(Res.string.progress_prediction_description, name, value)
                Row(Modifier.fillMaxWidth().padding(top = 6.dp).semantics(mergeDescendants = true) { contentDescription = description }) {
                    Text(name, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Text(value, style = MaterialTheme.typography.titleSmall)
                }
            }
            p.predictionSource?.let { Note(stringResource(Res.string.progress_predictions_note, it)) }
        }
    }
}

@Composable
private fun CalculatedPill() {
    Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.clearAndSetSemantics { }) {
        Text(stringResource(Res.string.stat_calculated), style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp))
    }
}

@Composable
private fun Records(p: ProgressDto, onOpenActivity: (String) -> Unit) {
    if (p.records.isEmpty()) return
    SectionHeader(stringResource(Res.string.progress_records))
    FitCard(Modifier.testTag(TestTags.PROGRESS_RECORDS)) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            p.records.forEach { r ->
                val name = ActivityFormat.fastest(r.type).resolve()
                Surface(
                    onClick = { onOpenActivity(r.activityId) },
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(0.dp, Color.Transparent),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(vertical = 8.dp)) {
                        Text(name, style = MaterialTheme.typography.bodyMedium)
                        Text(ProgressFormat.record(r, TimeZone.currentSystemDefault()).resolve(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        Note(stringResource(Res.string.progress_records_note))
    }
}

@Composable
private fun Note(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
}
