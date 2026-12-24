package io.fitplatform.shared.calendar

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.fitplatform.contracts.api.plan.AdviceKind
import io.fitplatform.contracts.api.plan.BreakReason
import io.fitplatform.contracts.api.plan.PlanBreakDto
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.designsystem.FitCard
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitPrimaryButton
import io.fitplatform.designsystem.FitSecondaryButton
import io.fitplatform.designsystem.FitSegments
import io.fitplatform.designsystem.FitSheet
import io.fitplatform.designsystem.FitWheels
import io.fitplatform.designsystem.SmallNote
import io.fitplatform.designsystem.WheelColumn
import io.fitplatform.designsystem.part
import io.fitplatform.domain.PlanAdvice
import io.fitplatform.shared.Dates
import io.fitplatform.shared.UiText
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.action_cancel
import io.fitplatform.shared.resources.advice_change
import io.fitplatform.shared.resources.advice_drop_text
import io.fitplatform.shared.resources.advice_drop_title
import io.fitplatform.shared.resources.advice_drop_yesterday_title
import io.fitplatform.shared.resources.advice_easier_title
import io.fitplatform.shared.resources.advice_faster_title
import io.fitplatform.shared.resources.advice_fit_text
import io.fitplatform.shared.resources.advice_fit_title
import io.fitplatform.shared.resources.advice_from
import io.fitplatform.shared.resources.advice_harder_title
import io.fitplatform.shared.resources.advice_instead_of
import io.fitplatform.shared.resources.advice_keep
import io.fitplatform.shared.resources.advice_let_go
import io.fitplatform.shared.resources.advice_missed_title
import io.fitplatform.shared.resources.advice_missed_yesterday_title
import io.fitplatform.shared.resources.advice_move
import io.fitplatform.shared.resources.advice_new_weeks
import io.fitplatform.shared.resources.advice_night_hrv
import io.fitplatform.shared.resources.advice_night_sleep
import io.fitplatform.shared.resources.advice_night_title
import io.fitplatform.shared.resources.advice_now_then
import io.fitplatform.shared.resources.advice_slower_title
import io.fitplatform.shared.resources.break_away
import io.fitplatform.shared.resources.break_back
import io.fitplatform.shared.resources.break_cancel
import io.fitplatform.shared.resources.break_coming
import io.fitplatform.shared.resources.break_days
import io.fitplatform.shared.resources.break_days_unit
import io.fitplatform.shared.resources.break_from
import io.fitplatform.shared.resources.break_note
import io.fitplatform.shared.resources.break_sick
import io.fitplatform.shared.resources.break_start
import io.fitplatform.shared.resources.break_then_easy
import io.fitplatform.shared.resources.break_title
import io.fitplatform.shared.resources.break_until
import io.fitplatform.shared.resources.plan_pace_intervals
import io.fitplatform.shared.resources.plan_pace_tempo
import io.fitplatform.shared.ui.TestTags
import io.fitplatform.shared.ui.messagePart
import io.fitplatform.shared.uiText
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.plus
import org.jetbrains.compose.resources.stringResource

/** What a suggestion says: the question, the measured reason if there is one, and what each day or pace would become. */
internal class AdviceWords(val title: UiText, val line: UiText?, val rows: List<Pair<UiText, UiText>>, val yes: UiText)

internal fun adviceWords(a: PlanAdvice, today: LocalDate, units: UnitSystem): AdviceWords {
    val rows = a.changes.mapNotNull { it.after }.sortedBy { it.scheduledOn }
        .map { Dates.comingWords(it.scheduledOn, today) to WorkoutWords.nameAndSize(it, units) }
    fun missed(yesterday: UiText, day: (UiText) -> UiText): UiText {
        val on = a.changes.first().before.scheduledOn
        return if (on.daysUntil(today) == 1) yesterday else day(Dates.weekday(on.dayOfWeek))
    }
    return when (a.kind) {
        AdviceKind.EASE_TODAY -> AdviceWords(
            uiText(Res.string.advice_night_title),
            a.night?.let { n ->
                val hrv = n.hrv
                val low = n.hrvLow
                val sleep = n.sleepSeconds
                when {
                    n.lowHrv && hrv != null && low != null -> uiText(Res.string.advice_night_hrv, hrv, low)
                    sleep != null -> uiText(Res.string.advice_night_sleep, TrainingFormat.hoursMinutes(sleep))
                    else -> null
                }
            },
            rows, uiText(Res.string.advice_change),
        )
        AdviceKind.MISSED_RUN -> AdviceWords(
            missed(uiText(Res.string.advice_missed_yesterday_title)) { uiText(Res.string.advice_missed_title, it) },
            a.changes.firstOrNull { it.after == null }?.let { uiText(Res.string.advice_instead_of, WorkoutWords.nameAndSize(it.before, units)) },
            rows, uiText(Res.string.advice_move),
        )
        AdviceKind.DROP_MISSED -> AdviceWords(
            missed(uiText(Res.string.advice_drop_yesterday_title)) { uiText(Res.string.advice_drop_title, it) },
            uiText(Res.string.advice_drop_text), emptyList(), uiText(Res.string.advice_let_go),
        )
        AdviceKind.FASTER_PACES, AdviceKind.SLOWER_PACES -> {
            val now = a.pacesNow
            val new = a.pacesNew
            fun pace(from: Int, to: Int) = uiText(Res.string.advice_now_then, WorkoutDrafts.paceText(to, units), WorkoutDrafts.paceText(from, units))
            AdviceWords(
                uiText(if (a.kind == AdviceKind.FASTER_PACES) Res.string.advice_faster_title else Res.string.advice_slower_title), null,
                if (now == null || new == null) emptyList() else listOf(
                    uiText(Res.string.plan_pace_tempo) to pace(now.tempoSecondsPerKm, new.tempoSecondsPerKm),
                    uiText(Res.string.plan_pace_intervals) to pace(now.intervalSecondsPerKm, new.intervalSecondsPerKm),
                ),
                uiText(Res.string.advice_change),
            )
        }
        AdviceKind.FIT_TO_RUNS, AdviceKind.EASIER_PLAN, AdviceKind.HARDER_PLAN -> {
            val planned = a.plannedSeconds
            val ran = a.ranSeconds
            AdviceWords(
                uiText(
                    when (a.kind) {
                        AdviceKind.FIT_TO_RUNS -> Res.string.advice_fit_title
                        AdviceKind.EASIER_PLAN -> Res.string.advice_easier_title
                        else -> Res.string.advice_harder_title
                    },
                ),
                if (planned != null && ran != null) uiText(Res.string.advice_fit_text, TrainingFormat.hoursMinutes(ran), TrainingFormat.hoursMinutes(planned)) else null,
                listOfNotNull(a.from?.let { uiText(Res.string.advice_from, Dates.fullDate(it, today.year)) to uiText(Res.string.advice_new_weeks) }),
                uiText(Res.string.advice_change),
            )
        }
    }
}

/** The break or the suggestion there is, and what came of the last answer; nothing at all most days. */
internal fun LazyListScope.adviceParts(s: AdviceUiState, today: LocalDate, units: UnitSystem, vm: AdviceViewModel) {
    messagePart(s.message, s.messageIsError, vm::dismissMessage, key = "advice-message")
    val pause = s.news.currentBreak
    val advice = s.news.advice
    if (advice != null) {
        part(key = "advice") {
            AdviceCard(advice, today, units, s.busy, vm::answer)
            Spacer(Modifier.height(12.dp))
        }
    }
    if (pause != null) {
        part(key = "break") {
            BreakCard(pause, today, s.busy) { vm.endBreak(today) }
            Spacer(Modifier.height(12.dp))
        }
    }
}

/** The plan asks whether to change something: what it would be, a yes and a no. */
@Composable
internal fun AdviceCard(a: PlanAdvice, today: LocalDate, units: UnitSystem, busy: Boolean, onAnswer: (Boolean) -> Unit) {
    val words = adviceWords(a, today, units)
    FitCard(Modifier.testTag(TestTags.ADVICE)) {
        Text(words.title.resolve(), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
        words.line?.let { Text(it.resolve(), Modifier.padding(top = 2.dp), style = MaterialTheme.typography.bodyMedium, color = FitColors.Muted) }
        if (words.rows.isNotEmpty()) {
            Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                words.rows.forEach { (label, value) ->
                    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { }, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(label.resolve(), Modifier.weight(0.36f).alignByBaseline(), style = MaterialTheme.typography.bodyLarge, color = FitColors.Accent)
                        Text(value.resolve(), Modifier.weight(0.64f).alignByBaseline(), style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FitPrimaryButton(words.yes.resolve(), { onAnswer(true) }, Modifier.weight(1f).testTag(TestTags.ADVICE_YES), loading = busy)
            FitSecondaryButton(stringResource(Res.string.advice_keep), { onAnswer(false) }, Modifier.weight(1f).testTag(TestTags.ADVICE_NO), enabled = !busy)
        }
    }
}

/** The break you are on, or the one coming, and the way out of it. */
@Composable
internal fun BreakCard(b: PlanBreakDto, today: LocalDate, busy: Boolean, onEnd: () -> Unit) {
    val coming = b.from > today
    FitCard(Modifier.testTag(TestTags.BREAK)) {
        val title = if (coming) uiText(Res.string.break_coming, Dates.longRange(b.from, b.to)) else uiText(Res.string.break_until, Dates.dayMonthLong(b.to))
        Text(title.resolve(), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
        b.easyUntil?.let {
            Text(stringResource(Res.string.break_then_easy, Dates.dayMonthLong(it).resolve()), Modifier.padding(top = 2.dp), style = MaterialTheme.typography.bodyMedium, color = FitColors.Muted)
        }
        FitSecondaryButton(
            stringResource(if (coming) Res.string.break_cancel else Res.string.break_back), onEnd,
            Modifier.fillMaxWidth().padding(top = 14.dp).testTag(TestTags.BREAK_END), loading = busy,
        )
    }
}

/** The longest break, in days, as the server allows it. */
private const val BREAK_MAX = 28

/** Sick or away, from when and for how long, with the days it comes to as the title. [last] is the last day it may have. */
@Composable
internal fun BreakSheet(today: LocalDate, first: LocalDate, last: LocalDate, onStart: (BreakReason, LocalDate, LocalDate) -> Unit, onDismiss: () -> Unit) {
    var reason by remember { mutableStateOf(BreakReason.SICK) }
    var start by remember { mutableStateOf(0) }
    var length by remember { mutableStateOf(2) }
    val starts = remember(first, last) { (0..minOf(BREAK_MAX, first.daysUntil(last))).map { first.plus(DatePeriod(days = it)) } }
    val from = starts[start.coerceIn(starts.indices)]
    val longest = minOf(BREAK_MAX, from.daysUntil(last) + 1)
    val days = (length + 1).coerceAtMost(longest)
    val to = from.plus(DatePeriod(days = days - 1))
    FitSheet(
        title = stringResource(Res.string.break_title),
        subtitle = (if (from == to) Dates.dayMonthLong(from) else Dates.longRange(from, to)).resolve(),
        onDismiss = onDismiss,
        draggable = false,
        buttons = { sheet ->
            FitPrimaryButton(stringResource(Res.string.break_start), { sheet.close { onStart(reason, from, to) } }, Modifier.weight(1f).testTag(TestTags.BREAK_START))
            FitSecondaryButton(stringResource(Res.string.action_cancel), { sheet.close() }, container = FitColors.Field)
        },
    ) {
        FitSegments(listOf(BreakReason.SICK to stringResource(Res.string.break_sick), BreakReason.AWAY to stringResource(Res.string.break_away)), reason, { reason = it }, container = FitColors.Field)
        FitWheels(
            listOf(
                WheelColumn(stringResource(Res.string.break_from), starts.map { Dates.comingWords(it, today).resolve() }, starts.indexOf(from), width = 150.dp) { start = it },
                WheelColumn(stringResource(Res.string.break_days), (1..longest).map { "$it" }, days - 1, stringResource(Res.string.break_days_unit), 48.dp) { length = it },
            ),
            Modifier.padding(top = 14.dp),
        )
        SmallNote(stringResource(Res.string.break_note), Modifier.padding(top = 10.dp))
    }
}
