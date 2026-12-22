package io.fitplatform.shared.home

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.fitplatform.contracts.api.progress.NightDto
import io.fitplatform.contracts.api.progress.ProgressDto
import io.fitplatform.designsystem.FitCard
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitMotion
import io.fitplatform.designsystem.FitSheet
import io.fitplatform.designsystem.FitTone
import io.fitplatform.designsystem.SmallNote
import io.fitplatform.designsystem.StatGrid
import io.fitplatform.designsystem.StatValue
import io.fitplatform.designsystem.rememberAppearing
import io.fitplatform.domain.Profile
import io.fitplatform.shared.Dates
import io.fitplatform.shared.UiText
import io.fitplatform.shared.calendar.TrainingFormat
import io.fitplatform.shared.progress.LevelBar
import io.fitplatform.shared.progress.ProgressFormat
import io.fitplatform.shared.progress.RecoveryByWeek
import io.fitplatform.shared.progress.RecoveryFormat
import io.fitplatform.shared.progress.RecoveryMeasure
import io.fitplatform.shared.progress.Vo2maxLevel
import io.fitplatform.shared.progress.WeekLine
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.insight_battery_high
import io.fitplatform.shared.resources.insight_hrv_range
import io.fitplatform.shared.resources.insight_stress_high
import io.fitplatform.shared.resources.insight_stress_low
import io.fitplatform.shared.resources.insight_stress_medium
import io.fitplatform.shared.resources.insight_stress_rest
import io.fitplatform.shared.resources.progress_vo2max
import io.fitplatform.shared.resources.recovery_intensity_goal
import io.fitplatform.shared.resources.recovery_intensity_week
import io.fitplatform.shared.resources.recovery_sleep_score
import io.fitplatform.shared.resources.recovery_step_goal
import io.fitplatform.shared.resources.sleep_awake
import io.fitplatform.shared.resources.sleep_deep
import io.fitplatform.shared.resources.sleep_light
import io.fitplatform.shared.resources.sleep_rem
import io.fitplatform.shared.ui.TestTags
import io.fitplatform.shared.uiText
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.stringResource

/** What Home has a card for, in order. [measure] is how it went week by week; VO2max has weeks of its own. */
internal enum class Insight(val measure: RecoveryMeasure?) {
    SLEEP(RecoveryMeasure.SLEEP),
    HRV(RecoveryMeasure.HRV),
    BATTERY(RecoveryMeasure.BATTERY),
    RESTING(RecoveryMeasure.RESTING),
    STRESS(RecoveryMeasure.STRESS),
    STEPS(RecoveryMeasure.STEPS),
    INTENSITY(RecoveryMeasure.INTENSITY),
    VO2MAX(null),
}

/** The small drawing at the foot of a card. */
internal sealed interface InsightMark {
    /** A night's deep, REM, light and awake seconds, side by side. */
    data class Stages(val seconds: List<Int>) : InsightMark

    /** How much of a whole, 0 to 1. */
    data class Level(val share: Float) : InsightMark

    /** A value against the range that is normal for you. */
    data class Between(val value: Int, val low: Int, val high: Int) : InsightMark

    /** Week by week; null for a week without a value. */
    data class Trend(val values: List<Double?>) : InsightMark
}

internal data class InsightCard(val insight: Insight, val value: UiText, val note: UiText? = null, val mark: InsightMark? = null, val level: Vo2maxLevel? = null) {
    private val tone: FitTone get() = insight.measure?.tone ?: FitTone.RUN
    val line: Color get() = level?.color ?: tone.line
    val text: Color get() = level?.color ?: tone.text
    val title: UiText get() = insight.measure?.let(RecoveryFormat::label) ?: uiText(Res.string.progress_vo2max)
}

internal object Insights {
    /** A card for each number there is; none is made up for one that is missing. */
    fun of(p: ProgressDto, today: LocalDate, me: Profile? = null): List<InsightCard> = buildList {
        val r = p.recovery
        val n = r?.lastNight
        // A night before the last one says which it was, in place of its score or status.
        val older = n?.date?.takeIf { it != today }?.let { Dates.dayWords(it, today) }
        n?.sleepSeconds?.let { s ->
            add(InsightCard(Insight.SLEEP, TrainingFormat.hoursMinutesShort(s), older ?: n.sleepScore?.let { uiText(Res.string.recovery_sleep_score, it) }, stages(n)))
        }
        n?.hrv?.let { v ->
            val low = n.hrvLow
            val high = n.hrvHigh
            add(
                InsightCard(
                    Insight.HRV, RecoveryFormat.value(RecoveryMeasure.HRV, v.toDouble()), older ?: RecoveryFormat.hrvStatus(n.hrvStatus),
                    if (low != null && high != null && low < high) InsightMark.Between(v, low, high) else null,
                ),
            )
        }
        r?.bodyBattery?.let { v ->
            add(InsightCard(Insight.BATTERY, UiText.Number("$v"), r.bodyBatteryHigh?.let { uiText(Res.string.insight_battery_high, it) }, InsightMark.Level(v / 100f)))
        }
        r?.restingHr?.let { v ->
            add(InsightCard(Insight.RESTING, RecoveryFormat.value(RecoveryMeasure.RESTING, v.toDouble()), mark = trend(r.weeks.map { it.restingHr?.toDouble() })))
        }
        r?.stress?.let { v -> add(InsightCard(Insight.STRESS, UiText.Number("$v"), stressWord(v), InsightMark.Level(v / 100f))) }
        r?.steps?.let { v ->
            add(InsightCard(Insight.STEPS, UiText.Plain(RecoveryFormat.grouped(v)), r.stepGoal?.let { uiText(Res.string.recovery_step_goal, RecoveryFormat.grouped(it)) }, level(v, r.stepGoal)))
        }
        r?.intensityMinutes?.let { v ->
            add(
                InsightCard(
                    Insight.INTENSITY, RecoveryFormat.value(RecoveryMeasure.INTENSITY, v.toDouble()),
                    r.intensityGoal?.let { uiText(Res.string.recovery_intensity_goal, "$it") } ?: uiText(Res.string.recovery_intensity_week), level(v, r.intensityGoal),
                ),
            )
        }
        p.garminVo2max?.let { v ->
            val level = Vo2maxLevel.of(p, me, today)
            add(InsightCard(Insight.VO2MAX, UiText.Number("${v.value}"), level?.let { uiText(it.title) }, trend(vo2maxByWeek(p)), level))
        }
    }

    fun vo2maxByWeek(p: ProgressDto): List<Double?> = p.weeks.map { w -> p.garminVo2max?.weeks?.firstOrNull { it.weekOf == w.startsOn }?.vo2max }

    /** Garmin's own words for its stress levels: rest to 25, low to 50, medium to 75, then high. */
    fun stressWord(level: Int): UiText = uiText(
        when {
            level <= 25 -> Res.string.insight_stress_rest
            level <= 50 -> Res.string.insight_stress_low
            level <= 75 -> Res.string.insight_stress_medium
            else -> Res.string.insight_stress_high
        },
    )

    private fun stages(n: NightDto): InsightMark? =
        listOf(n.deepSeconds, n.remSeconds, n.lightSeconds, n.awakeSeconds).map { it ?: 0 }.takeIf { it.sum() > 0 }?.let(InsightMark::Stages)

    private fun level(value: Int, goal: Int?): InsightMark? = goal?.takeIf { it > 0 }?.let { InsightMark.Level((value.toFloat() / it).coerceAtMost(1f)) }

    private fun trend(values: List<Double?>): InsightMark? = values.takeIf { v -> v.count { it != null } > 1 }?.let(InsightMark::Trend)
}

/** The cards two by two, the last one wide when it is alone. A tap opens the number's weeks. */
@Composable
internal fun InsightGrid(p: ProgressDto, cards: List<InsightCard>, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf<Insight?>(null) }
    Column(modifier.testTag(TestTags.HOME_INSIGHTS), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        cards.chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { c -> OneCard(c, Modifier.weight(1f).fillMaxHeight().testTag(TestTags.insight(c.insight.name))) { open = c.insight } }
            }
        }
    }
    cards.firstOrNull { it.insight == open }?.let { c -> InsightSheet(p, c) { open = null } }
}

@Composable
private fun OneCard(c: InsightCard, modifier: Modifier, onClick: () -> Unit) {
    FitCard(modifier, onClick = onClick, padding = PaddingValues(horizontal = 16.dp, vertical = 14.dp)) {
        Text(c.title.resolve(), style = MaterialTheme.typography.titleSmall, color = FitColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(c.value.resolve(), Modifier.padding(top = 4.dp), style = MaterialTheme.typography.headlineMedium, color = c.text, maxLines = 1, softWrap = false)
        // Kept when empty, so that the drawings of a row stand level.
        Text(c.note?.resolve().orEmpty(), style = MaterialTheme.typography.bodyMedium, color = FitColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        c.mark?.let { Mark(it, c.line) }
    }
}

@Composable
private fun Mark(mark: InsightMark, tone: Color) {
    val drawn = rememberAppearing(easing = FitMotion.Ease)
    Canvas(Modifier.fillMaxWidth().padding(top = 12.dp).height(22.dp)) {
        when (mark) {
            is InsightMark.Stages -> clipRect(right = size.width * drawn()) {
                val gap = 3.dp.toPx()
                val shown = mark.seconds.zip(stageColors()).filter { it.first > 0 }
                val room = size.width - gap * (shown.size - 1)
                val total = shown.sumOf { it.first }.toFloat()
                var x = 0f
                shown.forEach { (seconds, color) ->
                    val w = room * seconds / total
                    pill(color, x, w)
                    x += w + gap
                }
            }
            is InsightMark.Level -> {
                pill(FitColors.Field, 0f, size.width)
                if (mark.share > 0) pill(tone, 0f, (size.width * mark.share * drawn()).coerceAtLeast(BAR.toPx()))
            }
            is InsightMark.Between -> {
                // As much room on either side as the range is wide, and more for a value further out.
                val width = (mark.high - mark.low).toFloat()
                val from = minOf(mark.low - width, mark.value.toFloat())
                val to = maxOf(mark.high + width, mark.value.toFloat())
                fun x(v: Float) = (v - from) / (to - from) * size.width
                pill(FitColors.Field, 0f, size.width)
                pill(tone, x(mark.low.toFloat()), x(mark.high.toFloat()) - x(mark.low.toFloat()))
                val r = 7.dp.toPx()
                val at = Offset(x(mark.value.toFloat()).coerceIn(r, size.width - r), size.height / 2)
                drawCircle(FitColors.Top, r + 3.dp.toPx(), at, alpha = drawn())
                drawCircle(FitColors.White, r, at, alpha = drawn())
            }
            is InsightMark.Trend -> trend(mark.values, drawn(), tone)
        }
    }
}

private val BAR = 8.dp
/** Deep, REM, light, awake: the deeper the sleep, the brighter the moon. */
private fun stageColors() = listOf(FitColors.Night, Color(0xFF9C94BC), Color(0xFF645D80), FitColors.Field)

private fun DrawScope.pill(color: Color, x: Float, width: Float) =
    drawRoundRect(color, Offset(x, (size.height - BAR.toPx()) / 2), Size(width, BAR.toPx()), CornerRadius(BAR.toPx() / 2))

private fun DrawScope.trend(values: List<Double?>, drawn: Float, tone: Color) {
    val known = values.filterNotNull()
    val low = known.min()
    val span = (known.max() - low).takeIf { it > 0 }
    val inset = 4.dp.toPx()
    val step = (size.width - 2 * inset) / (values.size - 1)
    val points = values.mapIndexedNotNull { i, v ->
        v?.let { Offset(inset + i * step, if (span == null) size.height / 2 else inset + ((1 - (it - low) / span) * (size.height - 2 * inset)).toFloat()) }
    }
    val line = Path().apply { points.forEachIndexed { i, o -> if (i == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y) } }
    clipRect(right = size.width * drawn) {
        drawPath(line, tone, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawCircle(FitColors.White, inset, points.last())
    }
}

/** One number by itself: what it is made of, and how it went week by week. */
@Composable
private fun InsightSheet(p: ProgressDto, c: InsightCard, onDismiss: () -> Unit) {
    val r = p.recovery
    FitSheet(
        title = c.title.resolve(),
        subtitle = listOfNotNull(c.value.resolve(), c.note?.resolve()).joinToString(" · "),
        onDismiss = onDismiss,
    ) {
        val n = r?.lastNight
        if (c.insight == Insight.SLEEP && n != null) {
            val stages = listOf(n.deepSeconds to Res.string.sleep_deep, n.remSeconds to Res.string.sleep_rem, n.lightSeconds to Res.string.sleep_light, n.awakeSeconds to Res.string.sleep_awake)
                .mapNotNull { (s, name) -> s?.let { StatValue(TrainingFormat.hoursMinutesShort(it).resolve(), stringResource(name)) } }
            if (stages.isNotEmpty()) StatGrid(stages, Modifier.padding(bottom = 16.dp), columns = 2, style = MaterialTheme.typography.titleLarge)
        }
        if (c.mark is InsightMark.Between) SmallNote(stringResource(Res.string.insight_hrv_range, c.mark.low, c.mark.high))
        c.level?.let { LevelBar(it) }
        val measure = c.insight.measure
        if (measure != null && r != null) {
            RecoveryByWeek(p, r, measure, modifier = Modifier.padding(top = 26.dp))
        } else if (measure == null) {
            WeekLine(p, c.title.resolve(), Insights.vo2maxByWeek(p), ProgressFormat::asSentText, c.line, Modifier.padding(top = 26.dp))
        }
    }
}
