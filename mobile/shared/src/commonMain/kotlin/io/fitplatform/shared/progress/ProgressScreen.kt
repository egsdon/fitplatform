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
import io.fitplatform.shared.ui.TabPage
import io.fitplatform.shared.ui.TestTags
import kotlinx.datetime.TimeZone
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

    TabPage(title = "Progress", subtitle = "Your running, week by week") {
        RangeSwitch(s.weeks, vm::setRange)
        s.error?.let { MessageBanner(it, isError = true) }
        val p = s.progress
        when {
            p != null -> Progress(p, s, vm, onOpenActivity)
            s.loading -> Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            else -> EmptyState(
                icon = FitIcons.Progress,
                title = "Couldn't load it",
                message = "Your progress is worked out on the server, so it needs a connection.",
                action = { FitPrimaryButton(text = "Try again", onClick = vm::refresh) },
            )
        }
    }
}

@Composable
private fun ColumnScope.Progress(p: ProgressDto, s: ProgressState, vm: ProgressViewModel, onOpenActivity: (String) -> Unit) {
    if (p.weeks.none { it.runs > 0 } && p.records.isEmpty()) {
        EmptyState(
            icon = FitIcons.Progress,
            title = "No runs in these weeks",
            message = "Import runs in Activities: weekly volume, trends, predictions and records appear here.",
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
                label = { Text(ProgressFormat.rangeLabel(w)) },
            )
        }
    }
}

@Composable
private fun Running(p: ProgressDto, s: ProgressState, vm: ProgressViewModel) {
    val selected = (s.selectedWeek ?: p.weeks.lastIndex).coerceIn(0, p.weeks.lastIndex)
    val values = p.weeks.map { ProgressFormat.volume(it, s.measure, s.units) }
    SectionHeader("Running")
    FitCard(Modifier.testTag(TestTags.PROGRESS_RUNNING)) {
        SingleChoiceSegmentedButtonRow(Modifier.padding(bottom = 12.dp)) {
            VolumeMeasure.entries.forEachIndexed { i, m ->
                SegmentedButton(
                    selected = s.measure == m,
                    onClick = { vm.setMeasure(m) },
                    shape = SegmentedButtonDefaults.itemShape(i, VolumeMeasure.entries.size),
                    label = { Text(if (m == VolumeMeasure.TIME) "Time" else "Distance") },
                )
            }
        }
        FitBarChart(
            values = values,
            selected = selected,
            onSelect = vm::selectWeek,
            barDescription = { i -> ProgressFormat.weekDescription(p.weeks[i], s.units, i == p.weeks.lastIndex) },
            tickLabel = { ProgressFormat.volumeTick(it, s.measure, s.units) },
            xLabels = weekLabels(p),
            outlinedLast = true,
        )
        Text(
            ProgressFormat.weekDescription(p.weeks[selected], s.units, selected == p.weeks.lastIndex),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(top = 10.dp),
        )
        Note("Measured: what your runs recorded. Pace is time over distance. This week, outlined, isn't over.")
        p.notes["weeks"]?.let { Note(it) }
    }
}

/** First, middle and last week's Monday, so a long range stays readable. */
private fun weekLabels(p: ProgressDto): Map<Int, String> =
    listOf(0, p.weeks.lastIndex / 2, p.weeks.lastIndex).distinct().associateWith { ProgressFormat.shortDate(p.weeks[it].startsOn) }

@Composable
private fun Consistency(p: ProgressDto) {
    val c = p.consistency
    SectionHeader("Consistency")
    FitCard {
        Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            StatTile("${c.weeksWithRunning}", "WEEKS WITH RUNS", unit = "of ${c.fullWeeks}")
            StatTile("${c.currentStreakWeeks}", "STREAK NOW", unit = "wk")
            StatTile("${c.longestStreakWeeks}", "LONGEST", unit = "wk")
        }
        Note("Of the full weeks; this week counts once it has a run.")
    }
}

@Composable
private fun Load(p: ProgressDto, s: ProgressState, vm: ProgressViewModel) {
    SectionHeader("Fitness and fatigue")
    FitCard(Modifier.testTag(TestTags.PROGRESS_LOAD)) {
        if (p.load.isEmpty()) {
            Text("Not known", style = MaterialTheme.typography.titleMedium)
            p.notes["load"]?.let { Note(it) }
            return@FitCard
        }
        val colors = chartColors()
        val selected = (s.selectedDay ?: p.load.lastIndex).coerceIn(0, p.load.lastIndex)
        val point = p.load[selected]
        Legend(listOf("Fitness (42 days)" to (colors[0] to false), "Fatigue (7 days)" to (colors[1] to true)))
        FitLineChart(
            series = listOf(
                ChartSeries("Fitness", p.load.map { it.fitness }, colors[0]),
                ChartSeries("Fatigue", p.load.map { it.fatigue }, colors[1], dashed = true),
            ),
            selected = selected,
            onSelect = vm::selectDay,
            tickLabel = { ProgressFormat.decimal(it).removeSuffix(".0") },
            xLabels = listOf(0, p.load.lastIndex / 2, p.load.lastIndex).distinct().associateWith { ProgressFormat.shortDate(p.load[it].date) },
            description = "Fitness and fatigue, daily. Today: ${ProgressFormat.loadLine(p.load.last())}.",
            modifier = Modifier.padding(top = 8.dp),
        )
        Text(
            "${if (selected == p.load.lastIndex) "Today" else ProgressFormat.shortDate(point.date)}: ${ProgressFormat.loadLine(point)}",
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(top = 10.dp),
        )
        Note(
            "Calculated from each activity's load (Edwards, from heart rate): fitness is its 42-day average, fatigue its " +
                "7-day average, form the difference. Positive form: fresher than your usual training; negative: more tired.",
        )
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
    SectionHeader("Fitness estimate")
    FitCard(Modifier.testTag(TestTags.PROGRESS_FITNESS)) {
        val latest = p.vo2max.lastOrNull()
        if (latest == null) {
            Text("Not known", style = MaterialTheme.typography.titleMedium)
            p.notes["vo2max"]?.let { Note(it) }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatTile(ProgressFormat.decimal(latest.vo2max), "VO2MAX ESTIMATE", unit = "ml/kg/min", modifier = Modifier.weight(1f))
                CalculatedPill()
            }
            if (p.vo2max.size > 1) {
                val byWeek = p.weeks.map { w -> p.vo2max.firstOrNull { it.weekOf == w.startsOn }?.vo2max }
                FitLineChart(
                    series = listOf(ChartSeries("VO2max estimate", byWeek, chartColors()[0])),
                    selected = null,
                    onSelect = {},
                    tickLabel = { ProgressFormat.decimal(it).removeSuffix(".0") },
                    xLabels = weekLabels(p),
                    description = "VO2max estimate by week, from ${ProgressFormat.decimal(p.vo2max.first().vo2max)} to ${ProgressFormat.decimal(latest.vo2max)}.",
                    zeroBased = false,
                    height = 120.dp,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            Note("Calculated (Daniels–Gilbert) from the best effort, race or entered result of the 12 weeks before each week. Not a lab test, and not your watch's figure.")
        }

        Text("Race predictions", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 16.dp))
        if (p.predictions.isEmpty()) {
            p.notes["predictions"]?.let { Note(it) }
        } else {
            p.predictions.forEach { r ->
                val name = ProgressFormat.raceName(r.distanceMeters, units)
                val value = ProgressFormat.prediction(r.distanceMeters, r.seconds, units)
                Row(Modifier.fillMaxWidth().padding(top = 6.dp).semantics(mergeDescendants = true) { contentDescription = "$name: $value, predicted" }) {
                    Text(name, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Text(value, style = MaterialTheme.typography.titleSmall)
                }
            }
            p.predictionSource?.let { Note("Calculated from today's estimate. $it A prediction assumes training for that distance.") }
        }
    }
}

@Composable
private fun CalculatedPill() {
    Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.clearAndSetSemantics { }) {
        Text("Calculated", style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp))
    }
}

@Composable
private fun Records(p: ProgressDto, onOpenActivity: (String) -> Unit) {
    if (p.records.isEmpty()) return
    SectionHeader("Records")
    FitCard(Modifier.testTag(TestTags.PROGRESS_RECORDS)) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            p.records.forEach { r ->
                val name = "Fastest ${ActivityFormat.effortLabel(r.type).lowercase()}"
                Surface(
                    onClick = { onOpenActivity(r.activityId) },
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(0.dp, Color.Transparent),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(vertical = 8.dp)) {
                        Text(name, style = MaterialTheme.typography.bodyMedium)
                        Text(ProgressFormat.record(r, TimeZone.currentSystemDefault()), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        Note("Measured: the fastest stretch of each distance within a run, of all time. Tap one to open its run.")
    }
}

@Composable
private fun Note(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
}
