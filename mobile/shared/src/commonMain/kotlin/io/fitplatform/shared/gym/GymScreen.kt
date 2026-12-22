package io.fitplatform.shared.gym

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.fitplatform.contracts.api.gym.GymSessionDto
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.designsystem.EmptyState
import io.fitplatform.designsystem.FitBarChart
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitIcons
import io.fitplatform.designsystem.FitLineChart
import io.fitplatform.designsystem.FitPage
import io.fitplatform.designsystem.FitPrimaryButton
import io.fitplatform.designsystem.FitRow
import io.fitplatform.designsystem.FitSecondaryButton
import io.fitplatform.designsystem.FitSheet
import io.fitplatform.designsystem.LineSeries
import io.fitplatform.designsystem.RollingText
import io.fitplatform.designsystem.RowsCard
import io.fitplatform.designsystem.SectionTitle
import io.fitplatform.designsystem.SkyHills
import io.fitplatform.designsystem.SmallNote
import io.fitplatform.designsystem.StatGrid
import io.fitplatform.designsystem.StatValue
import io.fitplatform.designsystem.part
import io.fitplatform.domain.ServerClock
import io.fitplatform.shared.Dates
import io.fitplatform.shared.UiText
import io.fitplatform.shared.activities.ActivityFormat
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.gym_best
import io.fitplatform.shared.resources.gym_best_on
import io.fitplatform.shared.resources.gym_change
import io.fitplatform.shared.resources.gym_chart
import io.fitplatform.shared.resources.gym_latest
import io.fitplatform.shared.resources.gym_lifted
import io.fitplatform.shared.resources.gym_lifts
import io.fitplatform.shared.resources.gym_lifts_none
import io.fitplatform.shared.resources.gym_month_line
import io.fitplatform.shared.resources.gym_months
import io.fitplatform.shared.resources.gym_none_text
import io.fitplatform.shared.resources.gym_none_title
import io.fitplatform.shared.resources.gym_not_written
import io.fitplatform.shared.resources.gym_once
import io.fitplatform.shared.resources.gym_this_year
import io.fitplatform.shared.resources.gym_title
import io.fitplatform.shared.resources.gym_write
import io.fitplatform.shared.ui.BackButton
import io.fitplatform.shared.ui.SkyLineText
import io.fitplatform.shared.ui.SkyTitle
import io.fitplatform.shared.ui.SkyTop
import io.fitplatform.shared.ui.TestTags
import io.fitplatform.shared.ui.loadingPart
import kotlin.math.roundToInt
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

/** The gym: how often, what you lift and how it grew, and the latest sessions. */
@Composable
fun GymScreen(onBack: () -> Unit, onOpenActivity: (String) -> Unit, onWrite: (String) -> Unit) {
    val vm = koinViewModel<GymViewModel>()
    val s by vm.state.collectAsStateWithLifecycle()
    var open by remember { mutableStateOf<String?>(null) }
    val zone = remember { TimeZone.currentSystemDefault() }
    val thisYear = remember { ServerClock.now().toLocalDateTime(zone).year }
    FitPage(
        sky = true,
        top = {
            SkyTop(hills = GymHills, room = 132.dp) {
                SkyTitle(stringResource(Res.string.gym_title), style = MaterialTheme.typography.headlineLarge)
                if (!s.loading) {
                    RollingText("${s.thisYear}", Modifier.padding(top = 6.dp), style = MaterialTheme.typography.displaySmall)
                    SkyLineText(stringResource(Res.string.gym_this_year))
                }
            }
        },
        bar = { BackButton(onBack) },
        scrolledTitle = stringResource(Res.string.gym_title),
    ) {
        when {
            s.loading -> loadingPart()
            s.latest.isEmpty() -> part(key = "none") {
                EmptyState(icon = FitIcons.Dumbbell, title = stringResource(Res.string.gym_none_title), message = stringResource(Res.string.gym_none_text))
            }
            else -> gymParts(s, vm, zone, thisYear, onLift = { open = it }, onOpenActivity, onWrite)
        }
    }
    s.lifts.firstOrNull { it.name == open }?.let { LiftSheet(it, s.units, thisYear) { open = null } }
}

private fun LazyListScope.gymParts(
    s: GymState, vm: GymViewModel, zone: TimeZone, thisYear: Int, onLift: (String) -> Unit, onOpenActivity: (String) -> Unit, onWrite: (String) -> Unit,
) {
    part(key = "months") {
        SectionTitle(stringResource(Res.string.gym_months))
        FitBarChart(
            values = s.months.map { it.times.toDouble() },
            selected = s.selected ?: s.months.lastIndex,
            onSelect = vm::select,
            barDescription = { i -> stringResource(Res.string.gym_month_line, Dates.month(s.months[i].month.month).resolve(), s.months[i].times) },
            valueLabel = { "${it.roundToInt()}" },
            xLabels = s.months.indices.filter { (s.months.lastIndex - it) % 3 == 0 }.associateWith { Dates.shortMonth(s.months[it].month.month).resolve() },
            height = 150.dp,
        )
    }
    part(key = "lifts", top = 30.dp) {
        SectionTitle(stringResource(Res.string.gym_lifts), Modifier.testTag(TestTags.GYM_LIFTS))
        if (s.lifts.isEmpty()) SmallNote(stringResource(Res.string.gym_lifts_none))
        else RowsCard(
            s.lifts.map { lift ->
                @Composable {
                    FitRow(
                        lift.name,
                        remark = stringResource(Res.string.gym_best, GymFormat.set(lift.best.best, s.units).resolve()),
                        value = liftValue(lift, lift.last, s.units).resolve(),
                        onClick = { onLift(lift.name) },
                    )
                }
            },
        )
    }
    part(key = "latest", top = 30.dp) {
        SectionTitle(stringResource(Res.string.gym_latest))
        RowsCard(
            s.latest.map { (a, log) ->
                @Composable {
                    FitRow(
                        Dates.date(ActivityFormat.localStart(a.startAt, a.utcOffsetS, zone).date, thisYear).resolve(),
                        remark = log?.exercises?.map { it.name }?.distinct()?.joinToString(", ") ?: stringResource(Res.string.gym_not_written),
                        value = ActivityFormat.size(a, s.units)?.resolve(),
                        onClick = { if (log == null) onWrite(a.id) else onOpenActivity(a.id) },
                    )
                }
            },
        )
    }
}

private fun liftValue(lift: Lift, p: LiftPoint, units: UnitSystem): UiText = when (lift.by) {
    LiftBy.WEIGHT -> p.best.weightKg?.let { GymFormat.weight(it, units) }
    else -> null
} ?: GymFormat.set(p.best, units)

/** One lift: its best set of every session as a line, and the best of all. */
@Composable
private fun LiftSheet(lift: Lift, units: UnitSystem, thisYear: Int, onDismiss: () -> Unit) {
    var picked by remember { mutableStateOf<Int?>(null) }
    val at = picked ?: lift.points.lastIndex
    val point = lift.points[at]
    FitSheet(title = lift.name, onDismiss = onDismiss, draggable = false) {
        StatGrid(
            listOfNotNull(
                if (point == lift.best) null else StatValue(GymFormat.set(point.best, units).resolve(), Dates.date(point.day, thisYear).resolve()),
                StatValue(GymFormat.set(lift.best.best, units).resolve(), stringResource(Res.string.gym_best_on, Dates.date(lift.best.day, thisYear).resolve())),
            ),
            style = MaterialTheme.typography.titleLarge,
        )
        if (lift.points.size > 1) {
            FitLineChart(
                series = listOf(LineSeries(lift.name, lift.points.map { p -> lift.value(p)?.let { if (lift.by == LiftBy.WEIGHT) GymFormat.shown(it, units) else it } }, FitColors.Accent)),
                selected = at,
                onSelect = { picked = it },
                xLabels = listOf(0, lift.points.lastIndex).associateWith { Dates.date(lift.points[it].day, thisYear).resolve() },
                description = stringResource(Res.string.gym_chart, lift.name, liftValue(lift, lift.points.first(), units).resolve(), liftValue(lift, lift.last, units).resolve()),
                modifier = Modifier.padding(top = 18.dp),
                minSpan = MIN_SPAN,
            )
        } else SmallNote(stringResource(Res.string.gym_once), Modifier.padding(top = 14.dp))
    }
}

/** On a strength session: what you lifted, or the button to write it down. */
@Composable
internal fun GymLogPart(log: GymSessionDto?, units: UnitSystem, onWrite: () -> Unit) {
    if (log == null) {
        FitPrimaryButton(stringResource(Res.string.gym_write), onWrite, Modifier.fillMaxWidth().testTag(TestTags.GYM_WRITE))
        return
    }
    SectionTitle(stringResource(Res.string.gym_lifted))
    RowsCard(log.exercises.map { e -> @Composable { FitRow(e.name, remark = GymFormat.sets(e.sets, units).resolve()) } })
    FitSecondaryButton(stringResource(Res.string.gym_change), onWrite, Modifier.padding(top = 12.dp).fillMaxWidth().testTag(TestTags.GYM_WRITE))
}

/** Kilograms, repetitions or seconds the chart covers at least, so that one more plate doesn't look like a cliff. */
private const val MIN_SPAN = 10.0
private val GymHills = SkyHills.plain()
