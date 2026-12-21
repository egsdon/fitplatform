package io.fitplatform.shared.progress

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.fitplatform.contracts.api.progress.ProgressDto
import io.fitplatform.contracts.api.progress.RecoveryDto
import io.fitplatform.contracts.api.progress.RecoveryWeekDto
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitLineChart
import io.fitplatform.designsystem.FitSegments
import io.fitplatform.designsystem.LineSeries
import io.fitplatform.designsystem.SectionTitle
import io.fitplatform.designsystem.SmallNote
import io.fitplatform.designsystem.StatGrid
import io.fitplatform.designsystem.StatValue
import io.fitplatform.shared.UiText
import io.fitplatform.shared.calendar.TrainingFormat
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.home_last_night
import io.fitplatform.shared.resources.progress_recovery
import io.fitplatform.shared.resources.progress_recovery_description
import io.fitplatform.shared.resources.progress_recovery_note
import io.fitplatform.shared.resources.progress_week_value
import io.fitplatform.shared.resources.recovery_body_battery
import io.fitplatform.shared.resources.recovery_hrv
import io.fitplatform.shared.resources.recovery_hrv_balanced
import io.fitplatform.shared.resources.recovery_hrv_low
import io.fitplatform.shared.resources.recovery_hrv_poor
import io.fitplatform.shared.resources.recovery_hrv_unbalanced
import io.fitplatform.shared.resources.recovery_resting
import io.fitplatform.shared.resources.recovery_sleep
import io.fitplatform.shared.resources.recovery_sleep_score
import io.fitplatform.shared.resources.recovery_weight
import io.fitplatform.shared.resources.unit_bpm
import io.fitplatform.shared.resources.unit_kg
import io.fitplatform.shared.resources.unit_ms
import io.fitplatform.shared.uiText
import kotlin.math.roundToInt
import org.jetbrains.compose.resources.stringResource

/** What Garmin measured for each week, as the chart can show it. */
enum class RecoveryMeasure(val value: (RecoveryWeekDto) -> Double?) {
    SLEEP({ w -> w.sleepSeconds?.let { it / 3600.0 } }),
    HRV({ it.hrv?.toDouble() }),
    RESTING({ it.restingHr?.toDouble() }),
    WEIGHT({ it.weightKg }),
}

object RecoveryFormat {
    /** Last night's sleep, HRV and today's Body Battery, the ones Garmin sent. */
    fun night(r: RecoveryDto): List<Triple<UiText, UiText, UiText?>> = buildList {
        val n = r.lastNight
        n?.sleepSeconds?.let { add(Triple(TrainingFormat.hoursMinutesShort(it), uiText(Res.string.recovery_sleep), n.sleepScore?.let { s -> uiText(Res.string.recovery_sleep_score, s) })) }
        n?.hrv?.let { add(Triple(UiText.Number("$it"), uiText(Res.string.recovery_hrv), hrvStatus(n.hrvStatus))) }
        r.bodyBattery?.let { add(Triple(UiText.Number("$it"), uiText(Res.string.recovery_body_battery), null)) }
    }

    fun hrvStatus(status: String?): UiText? = when (status) {
        "BALANCED" -> uiText(Res.string.recovery_hrv_balanced)
        "UNBALANCED" -> uiText(Res.string.recovery_hrv_unbalanced)
        "LOW" -> uiText(Res.string.recovery_hrv_low)
        "POOR" -> uiText(Res.string.recovery_hrv_poor)
        else -> null
    }

    fun label(m: RecoveryMeasure): UiText = uiText(
        when (m) {
            RecoveryMeasure.SLEEP -> Res.string.recovery_sleep
            RecoveryMeasure.HRV -> Res.string.recovery_hrv
            RecoveryMeasure.RESTING -> Res.string.recovery_resting
            RecoveryMeasure.WEIGHT -> Res.string.recovery_weight
        },
    )

    /** A week's value as said: "7 h 12", "52 ms", "48 bpm", "72.4 kg". */
    fun value(m: RecoveryMeasure, v: Double): UiText = when (m) {
        RecoveryMeasure.SLEEP -> TrainingFormat.hoursMinutesShort((v * 3600).roundToInt())
        RecoveryMeasure.HRV -> UiText.Joined(listOf(UiText.Number("${v.roundToInt()}"), uiText(Res.string.unit_ms)))
        RecoveryMeasure.RESTING -> UiText.Joined(listOf(UiText.Number("${v.roundToInt()}"), uiText(Res.string.unit_bpm)))
        RecoveryMeasure.WEIGHT -> UiText.Joined(listOf(UiText.Number(ProgressFormat.decimal(v)), uiText(Res.string.unit_kg)))
    }
}

/** Last night's numbers side by side; nothing when Garmin sent none of them. */
@Composable
fun NightStats(r: RecoveryDto, modifier: Modifier = Modifier) {
    val stats = RecoveryFormat.night(r)
    if (stats.isEmpty()) return
    StatGrid(
        stats.map { (value, label, note) -> StatValue(value.resolve(), label.resolve(), note?.resolve()) },
        modifier,
        style = MaterialTheme.typography.titleLarge,
    )
}

/** Garmin's sleep, HRV, resting heart rate and weight: last night, then week by week, one at a time. */
@Composable
internal fun Recovery(p: ProgressDto, r: RecoveryDto) {
    SectionTitle(stringResource(Res.string.progress_recovery), remark = r.lastNight?.let { stringResource(Res.string.home_last_night) })
    NightStats(r)
    // Only what has two weeks or more to draw a line through.
    val measures = RecoveryMeasure.entries.filter { m -> r.weeks.count { m.value(it) != null } > 1 }
    if (measures.isEmpty()) return
    var chosen by rememberSaveable { mutableStateOf(measures.first()) }
    val measure = chosen.takeIf { it in measures } ?: measures.first()
    val byWeek = p.weeks.map { w -> r.weeks.firstOrNull { it.startsOn == w.startsOn }?.let(measure.value) }
    var picked by remember(measure, r) { mutableStateOf<Int?>(null) }
    val name = RecoveryFormat.label(measure).resolve()
    FitSegments(
        measures.map { it to RecoveryFormat.label(it).resolve() }, measure, { chosen = it },
        Modifier.padding(top = 20.dp), container = FitColors.Top,
    )
    FitLineChart(
        series = listOf(LineSeries(name, byWeek, FitColors.White)),
        selected = picked,
        onSelect = { i -> picked = i.takeIf { byWeek[it] != null } },
        xLabels = weekLabels(p),
        description = stringResource(Res.string.progress_recovery_description, name),
        height = 110.dp,
        modifier = Modifier.padding(top = 26.dp),
        selectedLabel = picked?.let { i ->
            byWeek[i]?.let { stringResource(Res.string.progress_week_value, RecoveryFormat.value(measure, it).resolve(), ProgressFormat.shortDate(p.weeks[i].startsOn).resolve()) }
        },
    )
    SmallNote(stringResource(Res.string.progress_recovery_note), Modifier.padding(top = 10.dp))
}
