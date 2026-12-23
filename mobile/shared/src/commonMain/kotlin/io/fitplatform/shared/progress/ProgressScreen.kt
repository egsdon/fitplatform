package io.fitplatform.shared.progress

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.profile.Sex
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.contracts.api.progress.EasyPaceDto
import io.fitplatform.contracts.api.progress.ProgressDto
import io.fitplatform.designsystem.EmptyState
import io.fitplatform.designsystem.FitBarChart
import io.fitplatform.designsystem.FitCard
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitIcons
import io.fitplatform.designsystem.FitLineChart
import io.fitplatform.designsystem.FitPage
import io.fitplatform.designsystem.FitPrimaryButton
import io.fitplatform.designsystem.FitRow
import io.fitplatform.designsystem.FitSegments
import io.fitplatform.designsystem.FitTone
import io.fitplatform.designsystem.HoldForMore
import io.fitplatform.designsystem.LineSeries
import io.fitplatform.designsystem.MessageBanner
import io.fitplatform.designsystem.RollingText
import io.fitplatform.designsystem.RowsCard
import io.fitplatform.designsystem.SectionTitle
import io.fitplatform.designsystem.SkyDot
import io.fitplatform.designsystem.SkyHills
import io.fitplatform.designsystem.SkyLine
import io.fitplatform.designsystem.SmallNote
import io.fitplatform.designsystem.StatGrid
import io.fitplatform.designsystem.StatValue
import io.fitplatform.designsystem.part
import io.fitplatform.designsystem.smoothThrough
import io.fitplatform.domain.Profile
import io.fitplatform.domain.ServerClock
import io.fitplatform.shared.Dates
import io.fitplatform.shared.activities.ActivityFormat
import io.fitplatform.shared.calendar.TrainingFormat
import io.fitplatform.shared.calendar.WorkoutDrafts
import io.fitplatform.shared.calendar.WorkoutWords
import io.fitplatform.shared.rank.ChallengesPart
import io.fitplatform.shared.rank.RankCard
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.action_try_again
import io.fitplatform.shared.resources.board_title
import io.fitplatform.shared.resources.count_weeks
import io.fitplatform.shared.resources.friends_title
import io.fitplatform.shared.resources.journey_title
import io.fitplatform.shared.resources.progress_consistency
import io.fitplatform.shared.resources.progress_easy_pace
import io.fitplatform.shared.resources.progress_easy_pace_description
import io.fitplatform.shared.resources.progress_easy_pace_none
import io.fitplatform.shared.resources.progress_easy_pace_note
import io.fitplatform.shared.resources.progress_empty_text
import io.fitplatform.shared.resources.progress_empty_title
import io.fitplatform.shared.resources.progress_error_text
import io.fitplatform.shared.resources.progress_error_title
import io.fitplatform.shared.resources.progress_explore
import io.fitplatform.shared.resources.progress_faster_than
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
import io.fitplatform.shared.resources.progress_measure_distance
import io.fitplatform.shared.resources.progress_measure_time
import io.fitplatform.shared.resources.progress_not_known
import io.fitplatform.shared.resources.progress_of
import io.fitplatform.shared.resources.progress_offline
import io.fitplatform.shared.resources.progress_records
import io.fitplatform.shared.resources.progress_records_note
import io.fitplatform.shared.resources.progress_running
import io.fitplatform.shared.resources.progress_runs_in
import io.fitplatform.shared.resources.progress_seconds
import io.fitplatform.shared.resources.progress_slower_than
import io.fitplatform.shared.resources.progress_so_far
import io.fitplatform.shared.resources.progress_this_week
import io.fitplatform.shared.resources.progress_today
import io.fitplatform.shared.resources.progress_vo2max
import io.fitplatform.shared.resources.progress_fitness_age
import io.fitplatform.shared.resources.progress_week_of
import io.fitplatform.shared.resources.progress_your_age
import io.fitplatform.shared.resources.progress_vo2max_description
import io.fitplatform.shared.resources.progress_vo2max_no_decimals
import io.fitplatform.shared.resources.progress_vo2max_note
import io.fitplatform.shared.resources.progress_vo2max_value
import io.fitplatform.shared.resources.progress_your_longest
import io.fitplatform.shared.resources.runs_count
import io.fitplatform.shared.resources.streets_title
import io.fitplatform.shared.resources.tab_progress
import io.fitplatform.shared.resources.then_title
import io.fitplatform.shared.resources.trophies_count
import io.fitplatform.shared.resources.trophies_title
import io.fitplatform.shared.resources.vo2max_add_you
import io.fitplatform.shared.resources.week_title
import io.fitplatform.shared.resources.year_title
import io.fitplatform.shared.resources.unit_kilometers_short
import io.fitplatform.shared.resources.unit_miles_short
import io.fitplatform.shared.ui.PageTitle
import io.fitplatform.shared.ui.SkyTop
import io.fitplatform.shared.ui.TestTags
import io.fitplatform.shared.ui.heroHeight
import io.fitplatform.shared.ui.loadingPart
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlinx.datetime.todayIn
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

/** The Progress tab: where you ran, how much each week, and what it did to your fitness. */
@Composable
fun ProgressScreen(
    onOpenActivity: (String) -> Unit, onOpenYear: () -> Unit = {}, onOpenJourney: () -> Unit = {}, onOpenTrophies: () -> Unit = {}, onOpenRank: () -> Unit = {}, onOpenFriends: () -> Unit = {}, onOpenThenNow: () -> Unit = {},
    onOpenStreets: () -> Unit = {}, onOpenBoard: () -> Unit = {}, onOpenWeek: () -> Unit = {},
) {
    val vm = koinViewModel<ProgressViewModel>()
    val s by vm.state.collectAsStateWithLifecycle()

    // Fetched again when you come back to the tab: a run uploaded meanwhile changes it.
    var shownBefore by rememberSaveable { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        if (shownBefore) vm.refresh() else shownBefore = true
        onPauseOrDispose { }
    }

    FitPage(
        sky = true,
        top = { FitnessTop(s.progress, s.profile) },
        bar = {
            PageTitle(stringResource(Res.string.tab_progress))
        },
        refreshing = s.loading && s.progress != null,
        onRefresh = vm::refresh,
    ) {
        val p = s.progress
        if (s.offline) part(key = "offline") { SmallNote(stringResource(Res.string.progress_offline), Modifier.padding(bottom = 12.dp)) }
        s.error?.takeIf { p != null }?.let { part(key = "error") { MessageBanner(it, Modifier.padding(bottom = 12.dp), isError = true) } }
        when {
            p != null -> progressParts(p, s, vm, onOpenActivity, onOpenYear, onOpenJourney, onOpenTrophies, onOpenStreets, onOpenRank, onOpenFriends, onOpenThenNow, onOpenBoard, onOpenWeek)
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

/**
 * Everything about VO2max: large, with its level, and what it was over the weeks as the mountain behind the page. A
 * finger along the mountain shows that week. Garmin's own where it has sent one, this app's estimate otherwise.
 */
@Composable
private fun FitnessTop(p: ProgressDto?, me: Profile?) {
    val height = heroHeight(0.42f)
    val points = p?.let { it.garminVo2max?.weeks ?: it.vo2max }.orEmpty()
    val whole = p?.let { it.garminVo2max?.value ?: points.lastOrNull()?.vo2max?.roundToInt() }
    if (p == null || whole == null) {
        SkyTop(hills = PlainHills, room = 148.dp, height = height)
        return
    }
    val level = remember(p, me) { Vo2maxLevel.of(p, me) }
    val color = level?.color ?: FitColors.Accent
    val mountain = remember(points, color) { vo2maxMountain(points.map { it.vo2max }, color) }
    var picked by remember(points) { mutableStateOf<Int?>(null) }
    val then = picked?.let(points::getOrNull)
    val at = MOUNTAIN_END * (picked?.takeIf { then != null }?.let { it / points.lastIndex.toFloat() } ?: 1f)
    val description = if (mountain != null) {
        stringResource(Res.string.progress_vo2max_description, ProgressFormat.asSentText(points.first().vo2max).resolve(), ProgressFormat.asSentText(points.last().vo2max).resolve())
    } else ""
    val precise = (if (p.garminVo2max != null) p.garminVo2max?.precise else points.last().vo2max)?.let { ProgressFormat.preciseText(it).resolve() }
    SkyTop(
        hills = mountain ?: PlainHills, room = 178.dp, height = height,
        lines = if (mountain != null) listOf(SkyLine(color, to = at, onMid = true)) else emptyList(),
        dots = if (mountain != null) listOf(SkyDot(at, 8.dp, color, onMid = true)) else emptyList(),
        ground = {
            if (mountain != null) {
                Box(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(170.dp).testTag(TestTags.PROGRESS_FITNESS)
                        .semantics { contentDescription = description }
                        .pointerInput(points) {
                            fun week(x: Float) = weekAt(x / size.width, points.size)
                            detectHorizontalDragGestures(
                                onDragStart = { picked = week(it.x) }, onDragEnd = { picked = null }, onDragCancel = { picked = null },
                            ) { change, _ -> picked = week(change.position.x) }
                        }
                        .pointerInput(points) {
                            detectTapGestures(onPress = {
                                // A finger that only passes, to scroll the page, shows nothing.
                                delay(PRESS_MS)
                                picked = weekAt(it.x / size.width, points.size)
                                if (tryAwaitRelease()) picked = null
                            })
                        },
                )
            }
        },
    ) {
        Text(stringResource(Res.string.progress_vo2max), style = MaterialTheme.typography.bodyLarge, color = FitColors.OnSky)
        HoldForMore(
            more = precise ?: stringResource(Res.string.progress_vo2max_no_decimals),
            description = stringResource(Res.string.progress_vo2max_value, precise ?: "$whole"),
            modifier = Modifier.testTag(TestTags.PROGRESS_VO2MAX),
        ) { RollingText(then?.let { ProgressFormat.asSentText(it.vo2max).resolve() } ?: "$whole", style = MaterialTheme.typography.displayLarge) }
        if (then != null) {
            Text(stringResource(Res.string.progress_week_of, ProgressFormat.shortDate(then.weekOf).resolve()), style = MaterialTheme.typography.titleLarge)
        } else if (level != null) {
            Text(stringResource(level.title), style = MaterialTheme.typography.titleLarge)
        }
        val shown = then?.let { Vo2maxLevel.of(p, me, earlier = it.vo2max) } ?: level
        if (shown != null) LevelBar(shown, Modifier.padding(top = 8.dp).width(168.dp))
    }
}

private val PlainHills = SkyHills.plain()

/** The mountain stops a little short of the edge, so its last point shows whole. */
private const val MOUNTAIN_END = 0.96f

/** How long a finger rests on the mountain before it shows a week. */
private const val PRESS_MS = 120L

/** The week under a finger, [x] of the way across the page. */
internal fun weekAt(x: Float, weeks: Int): Int = (x / MOUNTAIN_END * (weeks - 1)).roundToInt().coerceIn(0, weeks - 1)

/** The weeks' values as the middle row of hills; a change of a point or two is a slope, not a cliff. */
internal fun vo2maxMountain(values: List<Double>, color: Color): SkyHills? {
    if (values.size < 2) return null
    val low = values.min()
    val span = maxOf(values.max() - low, 4.0)
    val heights = values.map { (62 + (it - low) / span * 84).toFloat() }
    return SkyHills.plain().copy(
        far = { x, _ -> 120 + 22 * sin(x / 62 + 0.4f) + 8 * sin(x / 21) },
        mid = { x, w -> smoothThrough(heights, x / w / MOUNTAIN_END) },
        pines = false, midColor = color, horizon = 84.dp, sunHeight = 66.dp, sunRadius = 23.dp, margin = 70.dp,
    )
}

private fun LazyListScope.progressParts(
    p: ProgressDto,
    s: ProgressState,
    vm: ProgressViewModel,
    onOpenActivity: (String) -> Unit,
    onOpenYear: () -> Unit,
    onOpenJourney: () -> Unit,
    onOpenTrophies: () -> Unit,
    onOpenStreets: () -> Unit,
    onOpenRank: () -> Unit, onOpenFriends: () -> Unit,
    onOpenThenNow: () -> Unit,
    onOpenBoard: () -> Unit,
    onOpenWeek: () -> Unit,
) {
    val none = p.weeks.none { it.runs > 0 }
    part(key = "total") {
        if (!none) Total(p, s.measure, s.units)
        FitSegments(
            ProgressDto.RANGES.map { it to ProgressFormat.rangeLabel(it).resolve() }, s.weeks, vm::setRange,
            Modifier.padding(top = if (none) 0.dp else 16.dp), container = FitColors.Top, tag = { TestTags.progressRange(it) },
        )
    }
    part(key = "about-vo2max") { AboutVo2max(p, s.profile) }
    val meters = s.thisYear
    val trophies = s.trophies
    val age = p.garminFitnessAge
    age?.let {
        part(key = "fitness-age", top = 16.dp) {
            RowsCard(
                listOf {
                    FitRow(
                        stringResource(Res.string.progress_fitness_age), Modifier.testTag(TestTags.PROGRESS_FITNESS_AGE),
                        remark = it.age?.let { years -> stringResource(Res.string.progress_your_age, "$years") }, value = ProgressFormat.decimal(it.value),
                    )
                },
            )
        }
    }
    s.rank?.let { r ->
        part(key = "rank", top = 16.dp) { RankCard(r, onOpenRank) }
        part(key = "friends", top = 10.dp) {
            RowsCard(
                listOf(
                    { FitRow(stringResource(Res.string.board_title), Modifier.testTag(TestTags.OPEN_BOARD), onClick = onOpenBoard) },
                    { FitRow(stringResource(Res.string.friends_title), Modifier.testTag(TestTags.OPEN_FRIENDS), onClick = onOpenFriends) },
                ),
            )
        }
        part(key = "challenges", top = 30.dp) { ChallengesPart(r.challenges) }
    }
    part(key = "explore", top = 30.dp) {
        SectionTitle(stringResource(Res.string.progress_explore))
        RowsCard(
            listOf(
                { FitRow(stringResource(Res.string.streets_title), Modifier.testTag(TestTags.OPEN_STREETS), onClick = onOpenStreets) },
                { FitRow(stringResource(Res.string.journey_title), Modifier.testTag(TestTags.OPEN_JOURNEY), onClick = onOpenJourney) },
            ),
        )
    }
    if (meters != null || trophies != null) {
        part(key = "year", top = 30.dp) {
            SectionTitle(stringResource(Res.string.progress_so_far))
            RowsCard(
                listOfNotNull(
                    trophies?.let { (earned, all) ->
                        {
                            FitRow(
                                stringResource(Res.string.trophies_title), Modifier.testTag(TestTags.OPEN_TROPHIES),
                                value = stringResource(Res.string.trophies_count, earned, all),
                                onClick = onOpenTrophies,
                            )
                        }
                    },
                    meters?.let {
                        {
                            FitRow(
                                stringResource(Res.string.year_title), Modifier.testTag(TestTags.OPEN_YEAR),
                                value = meters.takeIf { it > 0 }?.let { YearFormat.distance(it, s.units).resolve() },
                                onClick = onOpenYear,
                            )
                        }
                    },
                    if (p.weeks.dropLast(1).lastOrNull()?.let { it.runs > 0 } == true) ({ FitRow(stringResource(Res.string.week_title), Modifier.testTag(TestTags.OPEN_WEEK), onClick = onOpenWeek) }) else null,
                    meters?.let { { FitRow(stringResource(Res.string.then_title), Modifier.testTag(TestTags.OPEN_THEN), onClick = onOpenThenNow) } },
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
    part(key = "weeks", top = 12.dp) { FitCard(Modifier.testTag(TestTags.PROGRESS_RUNNING)) { Weeks(p, s, vm) } }
    part(key = "consistency", top = 30.dp) { Consistency(p) }
    p.easyPace?.let { e -> part(key = "easy-pace", top = 30.dp) { Column(Modifier.testTag(TestTags.PROGRESS_EASY_PACE)) { EasyPace(e, p.asOf, s.units) } } }
    part(key = "load", top = 30.dp) { Column(Modifier.testTag(TestTags.PROGRESS_LOAD)) { Load(p, s, vm) } }
    p.recovery?.let { r ->
        if (RecoveryFormat.night(r).isNotEmpty() || RecoveryMeasure.RECOVERY.any { m -> r.weeks.count { m.value(it) != null } > 1 }) {
            part(key = "recovery", top = 30.dp) { Column(Modifier.testTag(TestTags.PROGRESS_RECOVERY)) { Recovery(p, r, s.units) } }
        }
        if (hasBody(r)) part(key = "body", top = 30.dp) { Column(Modifier.testTag(TestTags.PROGRESS_BODY)) { Body(p, r, s.units) } }
    }
    if (p.records.isNotEmpty()) part(key = "records", top = 30.dp) { Column(Modifier.testTag(TestTags.PROGRESS_RECORDS)) { Records(p, onOpenActivity) } }
}

@Composable
private fun Total(p: ProgressDto, measure: VolumeMeasure, units: UnitSystem) {
    val total = when (measure) {
        VolumeMeasure.DISTANCE -> ActivityFormat.distanceRound(p.weeks.sumOf { it.meters }, units)
        VolumeMeasure.TIME -> TrainingFormat.hoursMinutes(p.weeks.sumOf { it.seconds }.roundToInt())
    }?.resolve().orEmpty()
    val runs = p.weeks.sumOf { it.runs }
    Column(Modifier.semantics(mergeDescendants = true) { }) {
        RollingText(total, style = MaterialTheme.typography.displaySmall)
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

/** A square for each week, green where you ran. */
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
                        else -> FitColors.Done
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

/** The pace of easy running month by month, at one heart rate: faster is higher. A finger along it shows a month. */
@Composable
private fun EasyPace(e: EasyPaceDto, today: LocalDate, units: UnitSystem) {
    val months = remember(e, today) { EasyPaceMonths.of(e, today) }
    var picked by rememberSaveable(e.months.size) { mutableStateOf<Int?>(null) }
    val at = (picked ?: months.indexOfLast { it.second != null }).coerceIn(months.indices)
    val (month, point) = months[at]
    val first = e.months.first()
    SectionTitle(stringResource(Res.string.progress_easy_pace), remark = Dates.month(month.month).resolve())
    StatGrid(
        listOfNotNull(
            StatValue(point?.let { WorkoutDrafts.paceText(it.secondsPerKm, units) } ?: "–", WorkoutWords.paceUnit(Sport.RUNNING, units).resolve()),
            point?.takeIf { it != first }?.let {
                val by = EasyPaceMonths.faster(first.secondsPerKm, it.secondsPerKm, units)
                val since = Dates.month(first.month.month).resolve()
                StatValue(stringResource(Res.string.progress_seconds, abs(by)), stringResource(if (by >= 0) Res.string.progress_faster_than else Res.string.progress_slower_than, since))
            },
        ),
    )
    FitLineChart(
        series = listOf(LineSeries(stringResource(Res.string.progress_easy_pace), months.map { (_, m) -> m?.let { -it.secondsPerKm.toDouble() } }, FitColors.Accent)),
        selected = at,
        onSelect = { picked = it },
        xLabels = listOf(0, months.lastIndex).associateWith { Dates.shortMonth(months[it].first.month).resolve() },
        description = stringResource(
            Res.string.progress_easy_pace_description, WorkoutDrafts.paceText(first.secondsPerKm, units), Dates.month(first.month.month).resolve(),
            WorkoutDrafts.paceText(e.months.last().secondsPerKm, units), Dates.month(e.months.last().month.month).resolve(),
        ),
        modifier = Modifier.padding(top = 14.dp),
        minSpan = EasyPaceMonths.MIN_SPAN,
    )
    SmallNote(if (point == null) stringResource(Res.string.progress_easy_pace_none) else stringResource(Res.string.progress_easy_pace_note, e.fromBpm, e.untilBpm), Modifier.padding(top = 10.dp))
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
            StatValue(ProgressFormat.decimalText(point.fitness).resolve(), stringResource(Res.string.progress_fitness_small), color = FitTone.RUN.text),
            StatValue(ProgressFormat.decimalText(point.fatigue).resolve(), stringResource(Res.string.progress_fatigue_small), color = FitTone.NIGHT.text),
            StatValue(ProgressFormat.signedText(point.form).resolve(), stringResource(Res.string.progress_form_small)),
        ),
    )
    Row(Modifier.padding(top = 14.dp, bottom = 6.dp).clearAndSetSemantics { }, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Legend(stringResource(Res.string.progress_fitness_legend), FitTone.RUN.line)
        Legend(stringResource(Res.string.progress_fatigue_legend), FitTone.NIGHT.line)
    }
    FitLineChart(
        series = listOf(
            LineSeries(stringResource(Res.string.progress_fatigue), p.load.map { it.fatigue }, FitTone.NIGHT.line),
            LineSeries(stringResource(Res.string.progress_fitness), p.load.map { it.fitness }, FitTone.RUN.line),
        ),
        selected = selected,
        onSelect = vm::selectDay,
        xLabels = mapOf(0 to ProgressFormat.shortDate(p.load.first().date).resolve(), p.load.lastIndex to today),
        description = stringResource(Res.string.progress_load_description, ProgressFormat.loadLine(p.load.last()).resolve()),
    )
    SmallNote(stringResource(Res.string.progress_load_note), Modifier.padding(top = 10.dp))
    p.notes["load"]?.let { SmallNote(it, Modifier.padding(top = 6.dp)) }
}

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

/** What there is to say about the VO2max at the top: why there is none or no level, or that it is an estimate. Mostly nothing. */
@Composable
private fun AboutVo2max(p: ProgressDto, me: Profile?) {
    val note = when {
        p.garminVo2max == null && p.vo2max.isEmpty() -> p.notes["vo2max"]
        me != null && (me.birthDate == null || me.sex == Sex.UNSPECIFIED) && Vo2maxLevel.of(p, me) == null -> stringResource(Res.string.vo2max_add_you)
        p.garminVo2max == null -> stringResource(Res.string.progress_vo2max_note)
        else -> null
    }
    if (note != null) SmallNote(note, Modifier.padding(top = 12.dp))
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
                    remark = Dates.dayMonthIn(r.achievedAt.toLocalDateTime(zone).date, ServerClock.todayIn(zone).year).resolve(),
                    value = ActivityFormat.duration(r.elapsedS),
                    onClick = { onOpenActivity(r.activityId) },
                )
            }
        },
    )
    SmallNote(stringResource(Res.string.progress_records_note), Modifier.padding(top = 10.dp))
}
