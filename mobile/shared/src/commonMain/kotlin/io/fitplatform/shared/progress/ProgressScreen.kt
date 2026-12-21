package io.fitplatform.shared.progress

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.contracts.api.progress.ProgressDto
import io.fitplatform.designsystem.EmptyState
import io.fitplatform.designsystem.FitBarChart
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitIcons
import io.fitplatform.designsystem.FitLineChart
import io.fitplatform.designsystem.FitPage
import io.fitplatform.designsystem.FitPrimaryButton
import io.fitplatform.designsystem.FitRow
import io.fitplatform.designsystem.FitSecondaryButton
import io.fitplatform.designsystem.FitSegments
import io.fitplatform.designsystem.FitSheet
import io.fitplatform.designsystem.HoldForMore
import io.fitplatform.designsystem.InitialsButton
import io.fitplatform.designsystem.LineSeries
import io.fitplatform.designsystem.MessageBanner
import io.fitplatform.designsystem.PanelOverlap
import io.fitplatform.designsystem.RollingText
import io.fitplatform.designsystem.RowsCard
import io.fitplatform.designsystem.SectionTitle
import io.fitplatform.designsystem.SmallNote
import io.fitplatform.designsystem.StatGrid
import io.fitplatform.designsystem.StatValue
import io.fitplatform.designsystem.Streets
import io.fitplatform.designsystem.pageTopPadding
import io.fitplatform.designsystem.part
import io.fitplatform.shared.Dates
import io.fitplatform.shared.activities.ActivityFormat
import io.fitplatform.shared.activities.RouteGeometry
import io.fitplatform.shared.activities.RoutePicture
import io.fitplatform.shared.calendar.TimeWheels
import io.fitplatform.shared.calendar.TrainingFormat
import io.fitplatform.shared.home.initials
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.action_cancel
import io.fitplatform.shared.resources.action_try_again
import io.fitplatform.shared.resources.count_weeks
import io.fitplatform.shared.resources.home_profile
import io.fitplatform.shared.resources.home_profile_of
import io.fitplatform.shared.resources.pick_use
import io.fitplatform.shared.resources.progress_calculated
import io.fitplatform.shared.resources.progress_consistency
import io.fitplatform.shared.resources.progress_empty_text
import io.fitplatform.shared.resources.progress_empty_title
import io.fitplatform.shared.resources.progress_error_text
import io.fitplatform.shared.resources.progress_error_title
import io.fitplatform.shared.resources.progress_fatigue
import io.fitplatform.shared.resources.progress_fatigue_legend
import io.fitplatform.shared.resources.progress_fatigue_small
import io.fitplatform.shared.resources.progress_fitness
import io.fitplatform.shared.resources.progress_fitness_legend
import io.fitplatform.shared.resources.progress_fitness_small
import io.fitplatform.shared.resources.progress_form_small
import io.fitplatform.shared.resources.progress_full_weeks
import io.fitplatform.shared.resources.progress_hours
import io.fitplatform.shared.resources.progress_in_a_row
import io.fitplatform.shared.resources.progress_load
import io.fitplatform.shared.resources.progress_load_description
import io.fitplatform.shared.resources.progress_load_note
import io.fitplatform.shared.resources.progress_map
import io.fitplatform.shared.resources.progress_measure_distance
import io.fitplatform.shared.resources.progress_measure_time
import io.fitplatform.shared.resources.progress_not_known
import io.fitplatform.shared.resources.progress_of
import io.fitplatform.shared.resources.progress_offline
import io.fitplatform.shared.resources.progress_prediction_clear
import io.fitplatform.shared.resources.progress_prediction_on
import io.fitplatform.shared.resources.progress_prediction_set
import io.fitplatform.shared.resources.progress_prediction_where
import io.fitplatform.shared.resources.progress_predictions
import io.fitplatform.shared.resources.progress_predictions_none
import io.fitplatform.shared.resources.progress_predictions_note
import io.fitplatform.shared.resources.progress_records
import io.fitplatform.shared.resources.progress_records_note
import io.fitplatform.shared.resources.progress_running
import io.fitplatform.shared.resources.progress_runs_in
import io.fitplatform.shared.resources.progress_this_week
import io.fitplatform.shared.resources.progress_today
import io.fitplatform.shared.resources.progress_vo2max
import io.fitplatform.shared.resources.progress_fitness_age
import io.fitplatform.shared.resources.progress_your_age
import io.fitplatform.shared.resources.progress_vo2max_description
import io.fitplatform.shared.resources.progress_vo2max_garmin_note
import io.fitplatform.shared.resources.progress_vo2max_no_decimals
import io.fitplatform.shared.resources.progress_vo2max_note
import io.fitplatform.shared.resources.progress_vo2max_value
import io.fitplatform.shared.resources.progress_vo2max_week
import io.fitplatform.shared.resources.progress_your_longest
import io.fitplatform.shared.resources.runs_count
import io.fitplatform.shared.resources.tab_progress
import io.fitplatform.shared.resources.trophies_count
import io.fitplatform.shared.resources.trophies_title
import io.fitplatform.shared.resources.year_title
import io.fitplatform.shared.resources.unit_kilometers_short
import io.fitplatform.shared.resources.unit_miles_short
import io.fitplatform.shared.ui.GarminDerivedNote
import io.fitplatform.shared.ui.PageTitle
import io.fitplatform.shared.ui.TestTags
import io.fitplatform.shared.ui.heroHeight
import io.fitplatform.shared.ui.loadingPart
import kotlin.math.roundToInt
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

/** The Progress tab: where you ran, how much each week, and what it did to your fitness. */
@Composable
fun ProgressScreen(onOpenActivity: (String) -> Unit, onOpenProfile: () -> Unit, onOpenYear: () -> Unit = {}, onOpenTrophies: () -> Unit = {}) {
    val vm = koinViewModel<ProgressViewModel>()
    val s by vm.state.collectAsStateWithLifecycle()

    // Fetched again when you come back to the tab: a run uploaded meanwhile changes it.
    var shownBefore by rememberSaveable { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        if (shownBefore) vm.refresh() else shownBefore = true
        onPauseOrDispose { }
    }

    FitPage(
        top = { WhereYouRan(s.routes) },
        bar = {
            PageTitle(stringResource(Res.string.tab_progress))
            InitialsButton(
                initials(s.name),
                if (s.name.isEmpty()) stringResource(Res.string.home_profile) else stringResource(Res.string.home_profile_of, s.name.substringBefore(' ')),
                onOpenProfile,
                Modifier.testTag(TestTags.OPEN_PROFILE),
            )
        },
        refreshing = s.loading && s.progress != null,
        onRefresh = vm::refresh,
        handle = true,
        picture = true,
    ) {
        val p = s.progress
        if (s.offline) part(key = "offline") { SmallNote(stringResource(Res.string.progress_offline), Modifier.padding(bottom = 12.dp)) }
        s.error?.takeIf { p != null }?.let { part(key = "error") { MessageBanner(it, Modifier.padding(bottom = 12.dp), isError = true) } }
        when {
            p != null -> progressParts(p, s, vm, onOpenActivity, onOpenYear, onOpenTrophies)
            s.loading -> loadingPart()
            else -> part(key = "failed") {
                EmptyState(
                    icon = FitIcons.Progress,
                    title = stringResource(Res.string.progress_error_title),
                    message = s.error ?: stringResource(Res.string.progress_error_text),
                    action = { FitPrimaryButton(text = stringResource(Res.string.action_try_again), onClick = vm::refresh) },
                )
            }
        }
    }
}

/** Every run near where you usually start, on one map; streets of nowhere in particular until there is one. */
@Composable
private fun WhereYouRan(routes: List<RouteGeometry>) {
    val height = Modifier.fillMaxWidth().height(heroHeight(0.44f))
    if (routes.isEmpty()) {
        Streets(height)
    } else {
        RoutePicture(
            route = null,
            modifier = height,
            others = routes,
            padding = PaddingValues(start = 24.dp, end = 24.dp, top = pageTopPadding(), bottom = PanelOverlap + 26.dp),
            lineWidth = 3.dp,
            creditBottom = PanelOverlap + 6.dp,
            description = stringResource(Res.string.progress_map),
        )
    }
}

private fun LazyListScope.progressParts(
    p: ProgressDto,
    s: ProgressState,
    vm: ProgressViewModel,
    onOpenActivity: (String) -> Unit,
    onOpenYear: () -> Unit,
    onOpenTrophies: () -> Unit,
) {
    val none = p.weeks.none { it.runs > 0 }
    part(key = "total") {
        if (!none) Total(p, s.measure, s.units)
        FitSegments(
            ProgressDto.RANGES.map { it to ProgressFormat.rangeLabel(it).resolve() }, s.weeks, vm::setRange,
            Modifier.padding(top = if (none) 0.dp else 16.dp), container = FitColors.Top, tag = { TestTags.progressRange(it) },
        )
    }
    val meters = s.thisYear
    val trophies = s.trophies
    if (meters != null || trophies != null) {
        part(key = "year", top = 16.dp) {
            RowsCard(
                listOfNotNull(
                    meters?.let {
                        {
                            FitRow(
                                stringResource(Res.string.year_title), Modifier.testTag(TestTags.OPEN_YEAR),
                                value = meters.takeIf { it > 0 }?.let { YearFormat.distance(it, s.units).resolve() },
                                onClick = onOpenYear,
                            )
                        }
                    },
                    trophies?.let { (earned, all) ->
                        {
                            FitRow(
                                stringResource(Res.string.trophies_title), Modifier.testTag(TestTags.OPEN_TROPHIES),
                                value = stringResource(Res.string.trophies_count, earned, all),
                                onClick = onOpenTrophies,
                            )
                        }
                    },
                ),
            )
        }
    }
    if (none && p.records.isEmpty()) {
        part(key = "empty", top = 12.dp) {
            EmptyState(
                icon = FitIcons.Progress,
                title = stringResource(Res.string.progress_empty_title),
                message = stringResource(Res.string.progress_empty_text),
            )
        }
        return
    }
    part(key = "weeks", top = 28.dp) { Column(Modifier.testTag(TestTags.PROGRESS_RUNNING)) { Weeks(p, s, vm) } }
    part(key = "consistency", top = 30.dp) { Consistency(p) }
    part(key = "load", top = 30.dp) { Column(Modifier.testTag(TestTags.PROGRESS_LOAD)) { Load(p, s, vm) } }
    part(key = "fitness", top = 30.dp) { Column(Modifier.testTag(TestTags.PROGRESS_FITNESS)) { Fitness(p) } }
    p.recovery?.let { r ->
        if (RecoveryFormat.night(r).isNotEmpty() || RecoveryMeasure.RECOVERY.any { m -> r.weeks.count { m.value(it) != null } > 1 }) {
            part(key = "recovery", top = 30.dp) { Column(Modifier.testTag(TestTags.PROGRESS_RECOVERY)) { Recovery(p, r) } }
        }
        if (hasBody(r)) part(key = "body", top = 30.dp) { Column(Modifier.testTag(TestTags.PROGRESS_BODY)) { Body(p, r) } }
    }
    part(key = "predictions", top = 30.dp) { Column(Modifier.testTag(TestTags.PROGRESS_PREDICTIONS)) { Predictions(p, s.units, vm::setGarminPrediction) } }
    if (p.records.isNotEmpty()) part(key = "records", top = 30.dp) { Column(Modifier.testTag(TestTags.PROGRESS_RECORDS)) { Records(p, onOpenActivity) } }
    if (p.garminSourced) part(key = "garmin", top = 16.dp) { GarminDerivedNote() }
}

@Composable
private fun Total(p: ProgressDto, measure: VolumeMeasure, units: UnitSystem) {
    val total = when (measure) {
        VolumeMeasure.DISTANCE -> ActivityFormat.distanceRound(p.weeks.sumOf { it.meters }, units)
        VolumeMeasure.TIME -> TrainingFormat.hoursMinutes(p.weeks.sumOf { it.seconds }.roundToInt())
    }?.resolve().orEmpty()
    val runs = p.weeks.sumOf { it.runs }
    Column(Modifier.semantics(mergeDescendants = true) { }) {
        RollingText(total, style = if (total.length <= 8) MaterialTheme.typography.displayLarge else MaterialTheme.typography.displaySmall)
        Text(
            stringResource(Res.string.progress_runs_in, pluralStringResource(Res.plurals.runs_count, runs, runs), ProgressFormat.rangeLabel(p.weeks.size).resolve()),
            style = MaterialTheme.typography.bodyLarge, color = FitColors.Muted,
        )
    }
}

@Composable
private fun Weeks(p: ProgressDto, s: ProgressState, vm: ProgressViewModel) {
    val selected = (s.selectedWeek ?: p.weeks.lastIndex).coerceIn(0, p.weeks.lastIndex)
    val unit = when {
        s.measure == VolumeMeasure.TIME -> Res.string.progress_hours
        s.units == UnitSystem.IMPERIAL -> Res.string.unit_miles_short
        else -> Res.string.unit_kilometers_short
    }
    SectionTitle(stringResource(Res.string.progress_running), remark = stringResource(unit))
    FitBarChart(
        values = p.weeks.map { ProgressFormat.volume(it, s.measure, s.units) },
        selected = selected,
        onSelect = vm::selectWeek,
        barDescription = { i -> ProgressFormat.weekDescription(p.weeks[i], s.units, i == p.weeks.lastIndex).resolve() },
        valueLabel = { ProgressFormat.tick(it).resolve() },
        xLabels = weekLabels(p),
    )
    Text(
        ProgressFormat.weekDescription(p.weeks[selected], s.units, selected == p.weeks.lastIndex).resolve(),
        Modifier.padding(top = 10.dp, bottom = 14.dp),
        style = MaterialTheme.typography.bodyMedium, color = FitColors.Muted,
    )
    FitSegments(
        listOf(
            VolumeMeasure.DISTANCE to stringResource(Res.string.progress_measure_distance),
            VolumeMeasure.TIME to stringResource(Res.string.progress_measure_time),
        ),
        s.measure, vm::setMeasure, container = FitColors.Top,
    )
    p.notes["weeks"]?.let { SmallNote(it, Modifier.padding(top = 10.dp)) }
}

/** First and middle week's Monday, and this week, so a long range stays readable. */
@Composable
internal fun weekLabels(p: ProgressDto): Map<Int, String> =
    listOf(0, p.weeks.lastIndex / 2).distinct().associateWith { ProgressFormat.shortDate(p.weeks[it].startsOn).resolve() } +
        (p.weeks.lastIndex to stringResource(Res.string.progress_this_week))

/** A square for each week, white where you ran. */
@Composable
private fun Consistency(p: ProgressDto) {
    val c = p.consistency
    SectionTitle(stringResource(Res.string.progress_consistency))
    Column(Modifier.clearAndSetSemantics { }, verticalArrangement = Arrangement.spacedBy(5.dp)) {
        val columns = if (p.weeks.size > 12) 13 else p.weeks.size
        p.weeks.withIndex().chunked(columns).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                row.forEach { (i, w) ->
                    val color = when {
                        w.runs == 0 -> FitColors.Field
                        i == p.weeks.lastIndex -> FitColors.Accent
                        else -> FitColors.White
                    }
                    Spacer(Modifier.weight(1f).height(if (columns > 12) 18.dp else 22.dp).background(color, RoundedCornerShape(7.dp)))
                }
            }
        }
    }
    StatGrid(
        listOf(
            StatValue(pluralStringResource(Res.plurals.count_weeks, c.currentStreakWeeks, c.currentStreakWeeks), stringResource(Res.string.progress_in_a_row)),
            StatValue(pluralStringResource(Res.plurals.count_weeks, c.longestStreakWeeks, c.longestStreakWeeks), stringResource(Res.string.progress_your_longest)),
            StatValue(stringResource(Res.string.progress_of, c.weeksWithRunning, c.fullWeeks), stringResource(Res.string.progress_full_weeks)),
        ),
        Modifier.padding(top = 16.dp),
        style = MaterialTheme.typography.titleLarge,
    )
}

@Composable
private fun Load(p: ProgressDto, s: ProgressState, vm: ProgressViewModel) {
    if (p.load.isEmpty()) {
        SectionTitle(stringResource(Res.string.progress_load))
        Unknown(p.notes["load"])
        return
    }
    val selected = (s.selectedDay ?: p.load.lastIndex).coerceIn(0, p.load.lastIndex)
    val point = p.load[selected]
    val today = stringResource(Res.string.progress_today)
    SectionTitle(stringResource(Res.string.progress_load), remark = if (selected == p.load.lastIndex) today else ProgressFormat.shortDate(point.date).resolve())
    StatGrid(
        listOf(
            StatValue(ProgressFormat.decimalText(point.fitness).resolve(), stringResource(Res.string.progress_fitness_small)),
            StatValue(ProgressFormat.decimalText(point.fatigue).resolve(), stringResource(Res.string.progress_fatigue_small)),
            StatValue(ProgressFormat.signedText(point.form).resolve(), stringResource(Res.string.progress_form_small)),
        ),
    )
    Row(Modifier.padding(top = 14.dp, bottom = 6.dp).clearAndSetSemantics { }, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Legend(stringResource(Res.string.progress_fitness_legend), FitColors.White)
        Legend(stringResource(Res.string.progress_fatigue_legend), FATIGUE)
    }
    FitLineChart(
        series = listOf(
            LineSeries(stringResource(Res.string.progress_fatigue), p.load.map { it.fatigue }, FATIGUE),
            LineSeries(stringResource(Res.string.progress_fitness), p.load.map { it.fitness }, FitColors.White),
        ),
        selected = selected,
        onSelect = vm::selectDay,
        xLabels = mapOf(0 to ProgressFormat.shortDate(p.load.first().date).resolve(), p.load.lastIndex to today),
        description = stringResource(Res.string.progress_load_description, ProgressFormat.loadLine(p.load.last()).resolve()),
    )
    SmallNote(stringResource(Res.string.progress_load_note), Modifier.padding(top = 10.dp))
    p.notes["load"]?.let { SmallNote(it, Modifier.padding(top = 6.dp)) }
}

private val FATIGUE = Color(0xFF7B808A)

@Composable
private fun Legend(name: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.size(width = 18.dp, height = 4.dp).background(color, CircleShape))
        Text(name, style = MaterialTheme.typography.bodySmall, color = FitColors.Muted)
    }
}

/** Something the server can't work out yet, and why. */
@Composable
private fun Unknown(note: String?) {
    Text(stringResource(Res.string.progress_not_known), style = MaterialTheme.typography.titleMedium)
    note?.let { SmallNote(it, Modifier.padding(top = 4.dp)) }
}

/** Garmin's fitness age, as it sent it, and the age it compared it to. Nothing when Garmin has none. */
@Composable
private fun FitnessAge(p: ProgressDto) {
    val f = p.garminFitnessAge ?: return
    StatGrid(
        listOf(StatValue(ProgressFormat.decimal(f.value), stringResource(Res.string.progress_fitness_age), f.age?.let { stringResource(Res.string.progress_your_age, "$it") })),
        Modifier.padding(top = 18.dp).testTag(TestTags.PROGRESS_FITNESS_AGE),
        style = MaterialTheme.typography.titleLarge,
    )
}

/** Garmin's own VO2max where it has sent one, this app's estimate otherwise. The number is whole; holding it says the rest. */
@Composable
private fun Fitness(p: ProgressDto) {
    val garmin = p.garminVo2max
    val points = garmin?.weeks ?: p.vo2max
    val own = garmin == null && points.isNotEmpty()
    SectionTitle(stringResource(Res.string.progress_vo2max), remark = if (own) stringResource(Res.string.progress_calculated) else null)
    val whole = garmin?.value ?: points.lastOrNull()?.vo2max?.roundToInt()
    if (whole == null) {
        Unknown(p.notes["vo2max"])
        FitnessAge(p)
        return
    }
    val precise = if (garmin != null) garmin.precise else points.last().vo2max
    val more = precise?.let { ProgressFormat.preciseText(it).resolve() }
    HoldForMore(
        more = more ?: stringResource(Res.string.progress_vo2max_no_decimals),
        description = stringResource(Res.string.progress_vo2max_value, more ?: "$whole"),
        modifier = Modifier.testTag(TestTags.PROGRESS_VO2MAX),
    ) { RollingText("$whole", style = MaterialTheme.typography.displaySmall) }
    FitnessAge(p)
    if (points.size > 1) {
        var picked by remember(points) { mutableStateOf<Int?>(null) }
        val byWeek = p.weeks.map { w -> points.firstOrNull { it.weekOf == w.startsOn } }
        FitLineChart(
            series = listOf(LineSeries(stringResource(Res.string.progress_vo2max), byWeek.map { it?.vo2max }, FitColors.White)),
            selected = picked,
            onSelect = { i -> picked = i.takeIf { byWeek[it] != null } },
            xLabels = weekLabels(p),
            description = stringResource(
                Res.string.progress_vo2max_description,
                ProgressFormat.asSentText(points.first().vo2max).resolve(), ProgressFormat.asSentText(points.last().vo2max).resolve(),
            ),
            height = 110.dp,
            modifier = Modifier.padding(top = 26.dp),
            selectedLabel = picked?.let { byWeek[it] }?.let {
                stringResource(Res.string.progress_vo2max_week, ProgressFormat.asSentText(it.vo2max).resolve(), ProgressFormat.shortDate(it.weekOf).resolve())
            },
        )
    }
    SmallNote(
        if (garmin != null) stringResource(Res.string.progress_vo2max_garmin_note, ProgressFormat.shortDate(garmin.on).resolve())
        else stringResource(Res.string.progress_vo2max_note),
        Modifier.padding(top = 10.dp),
    )
}

/**
 * The race times Garmin predicts. Only the watch and Garmin's own app know them, so they are set here by hand. The app's
 * own estimate is not shown in their place: after a 5 km in 22:05 it says 22:05, which predicts nothing.
 */
@Composable
private fun Predictions(p: ProgressDto, units: UnitSystem, onSet: (Double, Int?) -> Unit) {
    var choosing by remember { mutableStateOf<Double?>(null) }
    SectionTitle(stringResource(Res.string.progress_predictions))
    RowsCard(
        ProgressDto.PREDICTED.map { meters ->
            {
                val time = p.garminPredictions.firstOrNull { it.distanceMeters == meters }
                FitRow(
                    ProgressFormat.raceName(meters, units).resolve(),
                    Modifier.testTag(TestTags.prediction(meters)),
                    remark = time?.let { t ->
                        stringResource(Res.string.progress_prediction_on, ActivityFormat.pace(meters / t.seconds, units)?.resolve().orEmpty(), ProgressFormat.shortDate(t.on).resolve())
                    },
                    value = time?.let { TrainingFormat.clock(it.seconds) } ?: stringResource(Res.string.progress_prediction_set),
                    onClick = { choosing = meters },
                )
            }
        },
    )
    SmallNote(
        stringResource(if (p.garminPredictions.isEmpty()) Res.string.progress_predictions_none else Res.string.progress_predictions_note),
        Modifier.padding(top = 10.dp),
    )
    choosing?.let { meters ->
        // The wheels begin near your level; whole minutes, so it doesn't look like a time from Garmin.
        val near = p.predictions.firstOrNull { it.distanceMeters == meters }?.seconds ?: (meters * 0.36).roundToInt()
        PredictionSheet(meters, p.garminPredictions.firstOrNull { it.distanceMeters == meters }?.seconds, near / 60 * 60, units, { onSet(meters, it) }, { choosing = null })
    }
}

/** One of Garmin's times on the wheels, to the second, as the watch shows it. */
@Composable
private fun PredictionSheet(meters: Double, current: Int?, start: Int, units: UnitSystem, onUse: (Int?) -> Unit, onDismiss: () -> Unit) {
    var seconds by remember { mutableIntStateOf(current ?: start) }
    val clock = TrainingFormat.clock(seconds)
    FitSheet(
        title = "${ProgressFormat.raceName(meters, units).resolve()} · $clock",
        subtitle = stringResource(Res.string.progress_prediction_where),
        onDismiss = onDismiss,
        draggable = false,
        buttons = { sheet ->
            // The server takes 2 to 30 minutes a kilometre.
            val possible = seconds / (meters / 1000) in 120.0..1800.0
            FitPrimaryButton(stringResource(Res.string.pick_use, clock), { sheet.close { onUse(seconds) } }, Modifier.weight(1f).testTag(TestTags.PICK_USE), enabled = possible)
            if (current == null) FitSecondaryButton(stringResource(Res.string.action_cancel), { sheet.close() }, container = FitColors.Field)
            else FitSecondaryButton(stringResource(Res.string.progress_prediction_clear), { sheet.close { onUse(null) } }, container = FitColors.Field)
        },
    ) {
        TimeWheels(seconds, { seconds = it }, everySecond = true)
    }
}

@Composable
private fun Records(p: ProgressDto, onOpenActivity: (String) -> Unit) {
    val zone = TimeZone.currentSystemDefault()
    SectionTitle(stringResource(Res.string.progress_records))
    RowsCard(
        p.records.map { r ->
            {
                FitRow(
                    ActivityFormat.effortLabel(r.type).resolve(),
                    remark = Dates.dayMonthYear(r.achievedAt.toLocalDateTime(zone).date).resolve(),
                    value = ActivityFormat.duration(r.elapsedS),
                    onClick = { onOpenActivity(r.activityId) },
                )
            }
        },
    )
    SmallNote(stringResource(Res.string.progress_records_note), Modifier.padding(top = 10.dp))
}
