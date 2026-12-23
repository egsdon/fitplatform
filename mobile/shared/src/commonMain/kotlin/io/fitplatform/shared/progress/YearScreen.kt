package io.fitplatform.shared.progress

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.contracts.units.Units
import io.fitplatform.designsystem.EmptyState
import io.fitplatform.designsystem.FitBarChart
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitIcons
import io.fitplatform.designsystem.FitPage
import io.fitplatform.designsystem.FitPrimaryButton
import io.fitplatform.designsystem.FitRow
import io.fitplatform.designsystem.FitSecondaryButton
import io.fitplatform.designsystem.FitSegments
import io.fitplatform.designsystem.PanelOverlap
import io.fitplatform.designsystem.RollingText
import io.fitplatform.designsystem.RoundButton
import io.fitplatform.designsystem.RowsCard
import io.fitplatform.designsystem.SectionTitle
import io.fitplatform.designsystem.StatGrid
import io.fitplatform.designsystem.StatValue
import io.fitplatform.designsystem.TopPill
import io.fitplatform.designsystem.pageTopPadding
import io.fitplatform.designsystem.part
import io.fitplatform.domain.ServerClock
import io.fitplatform.shared.Dates
import io.fitplatform.shared.UiText
import io.fitplatform.shared.activities.ActivityFormat
import io.fitplatform.shared.activities.FullScreenRouteMap
import io.fitplatform.shared.activities.MapBounds
import io.fitplatform.shared.activities.RoutePicture
import io.fitplatform.shared.calendar.TrainingFormat
import io.fitplatform.shared.film.FilmDialog
import io.fitplatform.shared.film.rememberYearScene
import io.fitplatform.shared.joinedBy
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.detail_climbed
import io.fitplatform.shared.resources.map_open_full_screen
import io.fitplatform.shared.resources.no_runs
import io.fitplatform.shared.resources.progress_runs_in
import io.fitplatform.shared.resources.progress_week_description
import io.fitplatform.shared.resources.runs_count
import io.fitplatform.shared.resources.unit_kilometers_short
import io.fitplatform.shared.resources.unit_miles_short
import io.fitplatform.shared.resources.value_m
import io.fitplatform.shared.resources.year_all
import io.fitplatform.shared.resources.year_by_month
import io.fitplatform.shared.resources.year_by_year
import io.fitplatform.shared.resources.year_days
import io.fitplatform.shared.resources.year_every
import io.fitplatform.shared.resources.year_longest
import io.fitplatform.shared.resources.year_map
import io.fitplatform.shared.resources.year_map_all
import io.fitplatform.shared.resources.year_none_text
import io.fitplatform.shared.resources.year_none_title
import io.fitplatform.shared.resources.year_poster
import io.fitplatform.shared.resources.year_runs_since
import io.fitplatform.shared.resources.year_so_far
import io.fitplatform.shared.resources.year_time
import io.fitplatform.shared.resources.year_title
import io.fitplatform.shared.resources.year_watch
import io.fitplatform.shared.ui.BackButton
import io.fitplatform.shared.ui.SkyTop
import io.fitplatform.shared.ui.TestTags
import io.fitplatform.shared.ui.heroHeight
import io.fitplatform.shared.ui.loadingPart
import io.fitplatform.shared.uiText
import kotlin.math.roundToInt
import kotlinx.datetime.TimeZone
import kotlinx.datetime.todayIn
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

/** Your year: every run of it on one map, how far and how long it all was, and month by month. */
@Composable
fun YearScreen(onBack: () -> Unit, onOpenActivity: (String) -> Unit, watch: Int? = null) {
    val vm = koinViewModel<YearViewModel>()
    val s by vm.state.collectAsStateWithLifecycle()
    var fullScreen by rememberSaveable { mutableStateOf(false) }
    // From Home: that year, with its video playing.
    var watching by rememberSaveable { mutableStateOf(watch != null) }
    var opening by rememberSaveable { mutableStateOf(watch != null) }
    var poster by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(watch) { if (watching) vm.choose(watch) }
    val r = s.running

    FitPage(
        top = { YearMap(s) { fullScreen = true } },
        bar = {
            BackButton(onBack)
            TopPill(stringResource(Res.string.year_title))
        },
        handle = s.nearby.isNotEmpty(),
        sky = s.nearby.isEmpty(),
        picture = s.nearby.isNotEmpty(),
    ) {
        when {
            r != null -> yearParts(r, s, vm, onOpenActivity, onPoster = { poster = true }) { watching = true }
            s.loading -> loadingPart()
            else -> part(key = "none") {
                EmptyState(icon = FitIcons.Progress, title = stringResource(Res.string.year_none_title), message = stringResource(Res.string.year_none_text))
            }
        }
    }
    s.film?.takeIf { watching && (!opening || it.year == watch) }?.let { film -> FilmDialog(rememberYearScene(film, s.units), "running-${film.year}") { watching = false; opening = false } }
    s.poster?.takeIf { poster && r != null }?.let { PosterDialog(it, r!!, s.units) { poster = false } }
    if (fullScreen && r != null && s.routes.isNotEmpty()) {
        FullScreenRouteMap(
            route = null, marks = emptyList(), cursor = null,
            title = YearFormat.name(r.year).resolve(),
            stats = listOf(StatValue(YearFormat.distance(r.meters, s.units).resolve(), pluralStringResource(Res.plurals.runs_count, r.runs, r.runs))),
            onClose = { fullScreen = false },
            others = s.routes,
            bounds = MapBounds.around(s.nearby),
        )
    }
}

/** The year's runs around where most of them start; the sky while there is none. */
@Composable
private fun YearMap(s: YearState, onOpen: () -> Unit) {
    val size = Modifier.fillMaxWidth().height(heroHeight(0.44f))
    if (s.nearby.isEmpty()) {
        SkyTop(room = 120.dp)
        return
    }
    val year = s.year
    Box {
        RoutePicture(
            route = null,
            modifier = size.testTag(TestTags.YEAR_MAP),
            others = s.nearby,
            padding = PaddingValues(start = 24.dp, end = 24.dp, top = pageTopPadding(), bottom = PanelOverlap + 26.dp),
            lineWidth = 3.dp,
            creditBottom = PanelOverlap + 6.dp,
            onTap = onOpen,
            description = if (year == null) stringResource(Res.string.year_map_all) else stringResource(Res.string.year_map, year.toString()),
        )
        RoundButton(
            FitIcons.Expand, stringResource(Res.string.map_open_full_screen), onOpen,
            Modifier.align(Alignment.BottomEnd).padding(end = 16.dp, bottom = PanelOverlap + 28.dp),
        )
    }
}

private fun LazyListScope.yearParts(r: YearRunning, s: YearState, vm: YearViewModel, onOpenActivity: (String) -> Unit, onPoster: () -> Unit, onWatch: () -> Unit) {
    part(key = "total") {
        Total(r, s.units)
        if (s.years.size > 1) {
            FitSegments(
                s.years.take(3).map<Int, Pair<Int?, String>> { it to it.toString() } + (null to stringResource(Res.string.year_all)),
                s.year, vm::choose,
                Modifier.padding(top = 16.dp), container = FitColors.Top, tag = { TestTags.yearChoice(it) },
            )
        }
    }
    s.film?.let { film ->
        part(key = "film", top = 18.dp) {
            FitPrimaryButton(stringResource(Res.string.year_watch, film.year.toString()), onWatch, Modifier.fillMaxWidth().testTag(TestTags.YEAR_FILM))
        }
    }
    if (s.poster != null) {
        part(key = "poster", top = if (s.film != null) 10.dp else 18.dp) {
            FitSecondaryButton(stringResource(Res.string.year_poster), onPoster, Modifier.fillMaxWidth().testTag(TestTags.YEAR_POSTER))
        }
    }
    part(key = "numbers", top = 24.dp) {
        StatGrid(
            listOfNotNull(
                StatValue(YearFormat.hours(r.seconds).resolve(), stringResource(Res.string.year_time)),
                r.climbedM?.let { StatValue(YearFormat.climbed(it, s.units).resolve(), stringResource(Res.string.detail_climbed)) },
                StatValue(RecoveryFormat.grouped(r.days), stringResource(Res.string.year_days)),
            ),
            style = MaterialTheme.typography.titleLarge,
        )
    }
    part(key = "periods", top = 30.dp) { Periods(r, s, vm) }
    r.longest?.let { run ->
        part(key = "longest", top = 22.dp) {
            val day = Dates.dayMonthIn(ActivityFormat.localStart(run.startAt, run.utcOffsetS, TimeZone.currentSystemDefault()).date, ServerClock.todayIn(TimeZone.currentSystemDefault()).year)
            RowsCard(
                listOf {
                    FitRow(
                        stringResource(Res.string.year_longest),
                        remark = day.resolve(),
                        value = ActivityFormat.distance(run.distanceM, s.units)?.resolve(),
                        onClick = { onOpenActivity(run.id) },
                    )
                },
            )
        }
    }
}

/** How far, large, and how many runs in the year or since the first. */
@Composable
private fun Total(r: YearRunning, units: UnitSystem) {
    val total = YearFormat.distance(r.meters, units).resolve()
    val runs = pluralStringResource(Res.plurals.runs_count, r.runs, r.runs)
    Column(Modifier.testTag(TestTags.YEAR_TOTAL).semantics(mergeDescendants = true) { heading() }) {
        RollingText(total, style = if (total.length <= 8) MaterialTheme.typography.displayLarge else MaterialTheme.typography.displaySmall)
        Text(
            if (r.year == null) stringResource(Res.string.year_runs_since, runs, r.since.toString()) else stringResource(Res.string.progress_runs_in, runs, r.year.toString()),
            style = MaterialTheme.typography.bodyLarge, color = FitColors.Muted,
        )
    }
}

/** The months of the year, or the years, as bars of distance. */
@Composable
private fun Periods(r: YearRunning, s: YearState, vm: YearViewModel) {
    val periods = r.periods
    val selected = (s.selected ?: r.ongoing ?: periods.indices.maxBy { periods[it].meters }).coerceIn(0, periods.lastIndex)
    val unit = if (s.units == UnitSystem.IMPERIAL) Units.METERS_PER_MILE else Units.METERS_PER_KM
    SectionTitle(
        stringResource(if (r.year == null) Res.string.year_by_year else Res.string.year_by_month),
        remark = stringResource(if (s.units == UnitSystem.IMPERIAL) Res.string.unit_miles_short else Res.string.unit_kilometers_short),
    )
    FitBarChart(
        values = periods.map { it.meters / unit },
        selected = selected,
        onSelect = vm::select,
        barDescription = { i -> YearFormat.periodLine(periods[i], i == r.ongoing, s.units).resolve() },
        valueLabel = { RecoveryFormat.grouped(it.roundToInt()) },
        xLabels = YearFormat.labels(periods).mapValues { it.value.resolve() },
        ongoing = r.ongoing,
    )
    Text(
        YearFormat.periodLine(periods[selected], selected == r.ongoing, s.units).resolve(),
        Modifier.padding(top = 10.dp),
        style = MaterialTheme.typography.bodyMedium, color = FitColors.Muted,
    )
}

object YearFormat {
    /** "2026", or "Every year". */
    fun name(year: Int?): UiText = if (year == null) uiText(Res.string.year_every) else UiText.Plain(year.toString())

    /** A year's distance: "1 234 km", to the kilometre once it is a long way; "84.2 km" before. */
    fun distance(meters: Double, units: UnitSystem): UiText {
        val per = if (units == UnitSystem.IMPERIAL) Units.METERS_PER_MILE else Units.METERS_PER_KM
        val n = meters / per
        return if (n >= 100) ActivityFormat.distanceUnit(RecoveryFormat.grouped(n.roundToInt()), units)
        else ActivityFormat.distanceUnit(ActivityFormat.distanceNumber(meters, units), units)
    }

    /** "112 h" once it is many hours; "3 h 20 min" before. */
    fun hours(seconds: Double): UiText {
        val s = seconds.roundToInt()
        return if (s >= 10 * 3600) TrainingFormat.hoursMinutes(((s + 1800) / 3600) * 3600) else TrainingFormat.hoursMinutes(s)
    }

    fun climbed(meters: Double, units: UnitSystem): UiText =
        if (units == UnitSystem.IMPERIAL) ActivityFormat.elevation(meters, units) ?: UiText.Plain("")
        else uiText(Res.string.value_m, RecoveryFormat.grouped(meters.roundToInt()))

    /** "October: 16 runs · 14 h · 182 km"; "December, so far: …" for the month going on. */
    fun periodLine(p: YearPeriod, ongoing: Boolean, units: UnitSystem): UiText {
        val name = p.month?.let { Dates.month(it) } ?: UiText.Plain(p.year.toString())
        val line = if (p.runs == 0) uiText(Res.string.no_runs) else listOfNotNull(
            UiText.Counted(Res.plurals.runs_count, p.runs),
            p.seconds.takeIf { it > 0 }?.let { hours(it) },
            p.meters.takeIf { it > 0 }?.let { distance(it, units) },
        ).joinedBy()
        return uiText(if (ongoing) Res.string.year_so_far else Res.string.progress_week_description, name, line)
    }

    /** Under the bars: every month or year while they fit, else every third month or every other year. */
    fun labels(periods: List<YearPeriod>): Map<Int, UiText> {
        val step = when {
            periods.size <= 6 -> 1
            periods.first().month != null -> 3
            else -> 2
        }
        return periods.indices.filter { it % step == 0 }.associateWith { i ->
            val p = periods[i]
            p.month?.let { Dates.shortMonth(it) } ?: UiText.Plain(if (periods.size > 6) "’" + (p.year % 100).toString().padStart(2, '0') else p.year.toString())
        }
    }
}
