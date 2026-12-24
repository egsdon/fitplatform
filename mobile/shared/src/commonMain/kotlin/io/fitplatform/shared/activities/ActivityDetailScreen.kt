package io.fitplatform.shared.activities

import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.text.style.TextOverflow
import io.fitplatform.designsystem.FitSecondaryButton
import io.fitplatform.designsystem.LocalSky
import io.fitplatform.designsystem.RollingText
import io.fitplatform.designsystem.SkyHills
import io.fitplatform.designsystem.SkyLine
import io.fitplatform.designsystem.SkyNow
import io.fitplatform.designsystem.StatCards
import io.fitplatform.domain.Features
import io.fitplatform.domain.ServerClock
import io.fitplatform.shared.eyes.EyesDialog
import io.fitplatform.shared.film.Film
import io.fitplatform.shared.gym.GymLogPart
import io.fitplatform.shared.plus.PlusBook
import io.fitplatform.shared.resources.eyes_see
import io.fitplatform.shared.resources.film_replay
import io.fitplatform.shared.resources.ghost_own
import io.fitplatform.shared.resources.run_edit
import io.fitplatform.shared.resources.segment_pick
import io.fitplatform.shared.resources.share_run
import io.fitplatform.shared.shoes.ActivityShoe
import io.fitplatform.contracts.units.Units
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.fitplatform.contracts.api.activity.BestEffortDto
import io.fitplatform.contracts.api.activity.LapDto
import io.fitplatform.contracts.api.activity.SplitDto
import io.fitplatform.contracts.api.activity.MetricSource
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.designsystem.BarItem
import io.fitplatform.designsystem.EmptyState
import io.fitplatform.designsystem.FitCard
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitIcons
import io.fitplatform.designsystem.FitPage
import io.fitplatform.designsystem.FitPrimaryButton
import io.fitplatform.designsystem.FitRow
import io.fitplatform.designsystem.FitTextButton
import io.fitplatform.designsystem.LabeledBars
import io.fitplatform.designsystem.RoundButton
import io.fitplatform.designsystem.RowLine
import io.fitplatform.designsystem.RowsCard
import io.fitplatform.designsystem.SectionTitle
import io.fitplatform.designsystem.SmallNote
import io.fitplatform.designsystem.StatGrid
import io.fitplatform.designsystem.StatValue
import io.fitplatform.designsystem.headlineFor
import io.fitplatform.designsystem.pageTopPadding
import io.fitplatform.designsystem.part
import io.fitplatform.domain.ActivityDetail
import io.fitplatform.domain.ActivitySummary
import io.fitplatform.shared.Dates
import io.fitplatform.shared.UiText
import io.fitplatform.shared.joinedBy
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.action_clear
import io.fitplatform.shared.resources.action_try_again
import io.fitplatform.shared.resources.activity_back_to_list
import io.fitplatform.shared.resources.activity_deleted_title
import io.fitplatform.shared.resources.activity_not_loaded
import io.fitplatform.shared.resources.activity_unavailable_title
import io.fitplatform.shared.resources.day_with_time
import io.fitplatform.shared.resources.detail_all_numbers
import io.fitplatform.shared.resources.detail_at
import io.fitplatform.shared.resources.detail_average_bpm
import io.fitplatform.shared.resources.detail_average_power
import io.fitplatform.shared.resources.detail_best_parts
import io.fitplatform.shared.resources.detail_cadence
import io.fitplatform.shared.resources.detail_calculated_here
import io.fitplatform.shared.resources.detail_calories
import io.fitplatform.shared.resources.detail_benefit
import io.fitplatform.shared.resources.detail_aerobic
import io.fitplatform.shared.resources.detail_anaerobic
import io.fitplatform.shared.resources.detail_training_effect
import io.fitplatform.shared.resources.detail_climbed
import io.fitplatform.shared.resources.detail_distance
import io.fitplatform.shared.resources.detail_every_km
import io.fitplatform.shared.resources.detail_every_mile
import io.fitplatform.shared.resources.detail_fastest_pace
import io.fitplatform.shared.resources.detail_from_heart_rate
import io.fitplatform.shared.resources.detail_highest_bpm
import io.fitplatform.shared.resources.detail_highest_power
import io.fitplatform.shared.resources.detail_lap
import io.fitplatform.shared.resources.detail_laps
import io.fitplatform.shared.resources.detail_slide
import io.fitplatform.shared.resources.detail_slide_map
import io.fitplatform.shared.resources.detail_split_km
import io.fitplatform.shared.resources.detail_split_mile
import io.fitplatform.shared.resources.detail_split_row
import io.fitplatform.shared.resources.detail_through_activity
import io.fitplatform.shared.resources.detail_through_run
import io.fitplatform.shared.resources.detail_time
import io.fitplatform.shared.resources.detail_top_speed
import io.fitplatform.shared.resources.detail_went_down
import io.fitplatform.shared.resources.detail_with_stops
import io.fitplatform.shared.resources.map_open_full_screen
import io.fitplatform.shared.resources.sources_calculated
import io.fitplatform.shared.resources.stat_from_watch
import io.fitplatform.shared.resources.stat_training_load
import io.fitplatform.shared.sky.SkyModel
import io.fitplatform.shared.sky.climbHills
import io.fitplatform.shared.streets.NewStreets
import io.fitplatform.shared.ui.BackButton
import io.fitplatform.shared.ui.SkyLineText
import io.fitplatform.shared.ui.SkyTop
import io.fitplatform.shared.ui.TestTags
import io.fitplatform.shared.progress.ProgressFormat
import io.fitplatform.shared.ui.heroHeight
import io.fitplatform.shared.ui.loadingPart
import io.fitplatform.shared.ui.messagePart
import io.fitplatform.shared.uiText
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import kotlin.math.roundToLong

@Composable
fun ActivityDetailScreen(id: String, onBack: () -> Unit, onOpenActivity: (String) -> Unit = {}, onWriteGym: () -> Unit = {}, onOpenStreets: () -> Unit = {}, onRecord: () -> Unit = {}, edit: Boolean = false, /** Just recorded: what it brought comes first. */ done: Boolean = false) {
    // Keyed by the activity: beside the list (ActivitiesPanes) one screen shows one activity after another.
    val vm = koinViewModel<ActivityDetailViewModel>(key = "activity-$id") { parametersOf(id) }
    val s by vm.state.collectAsStateWithLifecycle()
    var fullScreen by rememberSaveable(id) { mutableStateOf(false) }
    var sharing by rememberSaveable(id) { mutableStateOf(false) }
    var editing by rememberSaveable(id) { mutableStateOf(edit) }
    var summing by rememberSaveable(id) { mutableStateOf(done) }
    var replaying by rememberSaveable(id) { mutableStateOf(false) }
    var eyes by rememberSaveable(id) { mutableStateOf(false) }
    val firstPerson = koinInject<Features>().firstPerson
    val charts = s.charts
    // One cursor for every chart and the map, so they all read the same moment. It is asked for only where it is
    // shown: sliding along a chart then moves the markers and their numbers, and leaves the rest of the page alone.
    val picked = rememberSaveable(id) { mutableStateOf<Int?>(null) }
    val cursor: () -> Int? = remember(picked, charts) { { picked.value?.takeIf { charts != null && it < charts.size } } }
    val onCursor: (Int?) -> Unit = remember(picked) { { picked.value = it } }

    val zone = remember(s.timezone) {
        s.timezone?.let { runCatching { TimeZone.of(it) }.getOrNull() } ?: TimeZone.currentSystemDefault()
    }
    val summary = s.summary?.takeUnless { s.deleted }
    val thisYear = remember(zone) { ServerClock.now().toLocalDateTime(zone).year }
    val recorded = charts?.route?.takeIf { it.isNotEmpty() }
    val route = s.route?.takeIf { recorded != null || summary != null }
    val marks = remember(charts, s.units) { charts?.distanceMarks(if (s.units == UnitSystem.IMPERIAL) Units.METERS_PER_MILE else Units.METERS_PER_KM).orEmpty() }
    val onRoute: () -> Pair<Double, Double>? = remember(cursor, recorded) { { cursor()?.let { recorded?.getOrNull(it) } } }
    val model = koinInject<SkyModel>()
    val time = remember(summary?.id, summary?.startAt) { summary?.let(model::timeOf) }
    // Its own climbs, once they are here; hills like any page's for a run indoors.
    val climbs = remember(charts) { charts?.series?.firstOrNull { it.metric == ChartMetric.ELEVATION }?.let { climbHills(it.ys) } }

    var picking by rememberSaveable { mutableStateOf(false) }
    var segment by rememberSaveable(id) { mutableStateOf(false) }
    val plus = koinInject<PlusBook>()
    LaunchedEffect(s.ghostReady) {
        if (s.ghostReady) {
            vm.ghostSeen()
            onRecord()
        }
    }
    val film = remember(charts, summary?.distanceM, summary?.movingS) { if (charts != null && summary != null) Film.of(charts, summary) else null }

    val list = rememberLazyListState()
    val apart by remember(list, onRoute) { derivedStateOf { list.layoutInfo.visibleItemsInfo.none { it.key == "map" } && list.firstVisibleItemIndex > 0 && onRoute() != null } }
    Box {
        FitPage(
            state = list,
            refreshing = s.refreshing && !s.loading,
            onRefresh = vm::refresh,
            sky = true,
            bar = {
                BackButton(onBack)
                if (summary != null) {
                    // The date gives way to the share button: on a narrow phone it ends in "…".
                    Text(started(summary, zone).resolve(), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = FitColors.OnSky, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    RoundButton(FitIcons.Edit, stringResource(Res.string.run_edit), {
                        vm.editing()
                        editing = true
                    }, Modifier.testTag(TestTags.RUN_EDIT))
                    RoundButton(FitIcons.Share, stringResource(Res.string.share_run), { sharing = true }, Modifier.testTag(TestTags.SHARE_RUN))
                }
            },
            top = {
                SkyTop(
                    hills = climbs ?: PlainHills, room = if (climbs != null) 176.dp else 148.dp, height = heroHeight(0.42f),
                    // It keeps the sky of its own hour; what the weather was, nobody wrote down.
                    sky = LocalSky.current.let { now -> SkyNow(time ?: now.time, living = now.living) },
                    lines = if (climbs != null) ClimbLine else emptyList(),
                ) { if (summary != null) Size(summary, s.units) }
            },
        ) {
            messagePart(s.message.takeUnless { s.deleted }, s.messageIsError, vm::dismissMessage)
            when {
                s.deleted -> part(key = "deleted") {
                    EmptyState(
                        icon = FitIcons.Activity,
                        title = stringResource(Res.string.activity_deleted_title),
                        message = ActivityDetailViewModel.DELETED.resolve(),
                        action = { FitPrimaryButton(stringResource(Res.string.activity_back_to_list), onBack) },
                    )
                }
                summary == null && (s.loading || s.refreshing) -> loadingPart()
                summary == null -> part(key = "unavailable") {
                    EmptyState(
                        icon = FitIcons.Activity,
                        title = stringResource(Res.string.activity_unavailable_title),
                        message = (s.message ?: uiText(Res.string.activity_not_loaded)).resolve(),
                        action = { FitPrimaryButton(stringResource(Res.string.action_try_again), vm::refresh) },
                    )
                }
                else -> {
                    val detail = s.detail
                    part(key = "size") { MainCards(summary, s.units) }
                    if (summary.note != null || summary.photos.isNotEmpty()) part(key = "story", top = 12.dp) { Story(summary) }
                    if (summary.sport == Sport.STRENGTH) part(key = "gym", top = 18.dp) { GymLogPart(s.gym, s.units, onWriteGym) }
                    if (route != null) part(key = "map", top = 12.dp) { RunMap(
                            route, marks, onRoute, onReplay = if (film != null) ({ replaying = true }) else null,
                            onEyes = if (firstPerson && film != null && summary.sport == Sport.RUNNING && (summary.distanceM ?: 0.0) >= EYES_FROM_M) ({ eyes = true }) else null,
                        ) { fullScreen = true } }
                    if (detail != null && summary.sport == Sport.RUNNING && (s.shoes.isNotEmpty() || detail.shoe != null)) {
                        part(key = "shoe", top = 18.dp) { ActivityShoe(detail.shoe, s.shoes, vm::setShoe) }
                    }
                    s.newStreets?.let { new -> part(key = "streets", top = 12.dp) { NewStreets(new, s.units, onOpenStreets) } }
                    s.race?.let { race -> part(key = "route", top = 30.dp) { RouteRaceSection(race, zone, thisYear, onOpenActivity, onRace = if (film == null) null else ({ picking = true })) } }
                    if (s.replays.isNotEmpty()) part(key = "friends", top = 24.dp) { ReplaySection(s.replays, s.units, vm::replay) }
                    if (summary.sport == Sport.RUNNING && recorded != null) part(key = "again", top = 14.dp) {
                        FitPrimaryButton(stringResource(Res.string.ghost_own), { plus.need(vm::raceBest) }, Modifier.fillMaxWidth().testTag(TestTags.GHOST_OWN), loading = s.ghostBusy)
                        if (charts.distance != null) FitSecondaryButton(stringResource(Res.string.segment_pick), { plus.need { segment = true } }, Modifier.fillMaxWidth().padding(top = 8.dp).testTag(TestTags.SEGMENT_PICK))
                    }
                    if (detail != null) splits(detail, s.units)
                    if (charts != null) through(charts, null, summary, detail, s.units, onMap = recorded != null && route != null, cursor, onCursor)
                    if (detail != null) {
                        numbers(summary, detail, s.units)
                        effect(detail)
                        load(summary, detail)
                        bestParts(detail.bestEfforts)
                        if (detail.laps.size > 1) part(key = "laps", top = 12.dp) { Laps(detail.laps, summary.sport, s.units) }
                    }
                    if ((summary.distanceM ?: 0.0) > 0 && detail != null && detail.laps.isNotEmpty()) part(key = "sources", top = 18.dp) { SmallNote(stringResource(Res.string.sources_calculated)) }
                }
            }
        }
        // The map has scrolled away while a chart is read: a small one stays, showing the moment on the route.
        AnimatedVisibility(
            visible = apart && route != null,
            modifier = Modifier.align(Alignment.TopEnd).padding(top = pageTopPadding(), end = 16.dp),
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            if (route != null) {
                RoutePicture(
                    route,
                    Modifier.size(112.dp).clip(MaterialTheme.shapes.large).border(1.dp, FitColors.Field, MaterialTheme.shapes.large).clearAndSetSemantics { },
                    padding = PaddingValues(16.dp), lineWidth = 3.dp, cursor = onRoute, streets = false,
                )
            }
        }
    }
    if (segment && charts != null) SegmentSheet(charts, s.units, s.segment, vm::makeSegment, onMade = { segment = false; vm.segmentSeen(); onOpenStreets() }) { segment = false; vm.segmentSeen() }
    if (summing && summary != null) RunDoneSheet(id, onAdd = { vm.editing(); editing = true }) { summing = false }
    if (editing && summary != null) EditRunSheet(summary, s.story, vm) { editing = false }
    s.race?.takeIf { picking }?.let { race -> RaceAgainstSheet(race, zone, thisYear, onPick = { picking = false; vm.raceAgainst(it) }) { picking = false } }
    s.duel?.let { duel -> if (summary != null) DuelDialog(duel, summary, s.units, zone, thisYear, vm::endRace, firstPerson) }
    if (eyes && film != null) EyesDialog(film, s.units, onClose = { eyes = false })
    if ((sharing || replaying) && summary != null) {
        ShareRunDialog(summary, route, s.units, zone, film, filmFirst = replaying) {
            sharing = false
            replaying = false
        }
    }
    if (fullScreen && route != null && summary != null) {
        val today = ServerClock.now().toLocalDateTime(zone).date
        val day = Dates.dayWords(ActivityFormat.localStart(summary.startAt, summary.utcOffsetS, zone).date, today)
        val size = ActivityFormat.size(summary, s.units)
        FullScreenRouteMap(
            route, marks, onRoute(),
            title = (if (size == null) day else uiText(Res.string.day_with_time, day, size)).resolve(),
            stats = buildList {
                addAll(mainStats(summary, s.units).take(2))
                ActivityFormat.elevation(summary.totalAscentM, s.units)?.let { add(StatValue(it.resolve(), stringResource(Res.string.detail_climbed), color = ChartMetric.ELEVATION.tone.text)) }
            },
            onClose = { fullScreen = false },
        )
    }
}

/** "Fri 18 Dec, 20:51". */
private fun started(a: ActivitySummary, zone: TimeZone): UiText {
    val at = ActivityFormat.localStart(a.startAt, a.utcOffsetS, zone)
    return uiText(Res.string.day_with_time, Dates.date(at.date, ServerClock.now().toLocalDateTime(zone).year), ActivityFormat.clockTime(at))
}

/** Your photos, to swipe through, over your note. */
@Composable
private fun Story(a: ActivitySummary) {
    FitCard(Modifier.testTag(TestTags.RUN_STORY), padding = PaddingValues(0.dp)) {
        if (a.photos.isNotEmpty()) Box(Modifier.fillMaxWidth().aspectRatio(4f / 3f)) {
            val pager = rememberPagerState { a.photos.size }
            HorizontalPager(pager, Modifier.fillMaxSize(), key = { a.photos.getOrElse(it) { "" } }) { page -> a.photos.getOrNull(page)?.let { RunPhoto(a.id, it, Modifier.fillMaxSize()) } }
            if (a.photos.size > 1) Dots(pager, a.photos.size)
        }
        a.note?.let { Text(it, Modifier.padding(horizontal = 18.dp, vertical = 16.dp), style = MaterialTheme.typography.bodyLarge) }
    }
}

private val PlainHills = SkyHills.plain()

/** A shorter run is over before one has looked around. */
private const val EYES_FROM_M = 200.0
private val ClimbLine = listOf(SkyLine(FitColors.Accent))

/** The route on its streets, as a card; a tap opens it over the whole screen. */
@Composable
private fun RunMap(route: RouteGeometry, marks: List<RouteMark>, cursor: () -> Pair<Double, Double>?, onReplay: (() -> Unit)?, onEyes: (() -> Unit)?, onOpen: () -> Unit) {
    Box(Modifier.clip(MaterialTheme.shapes.large)) {
        RoutePicture(
            route,
            Modifier.fillMaxWidth().height(260.dp).testTag(TestTags.ROUTE_MAP),
            padding = PaddingValues(start = 30.dp, top = 30.dp, end = 30.dp, bottom = 40.dp),
            marks = marks,
            cursor = cursor,
            creditBottom = 8.dp,
            onTap = onOpen,
        )
        Column(Modifier.align(Alignment.TopEnd).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (onReplay != null) RoundButton(FitIcons.Play, stringResource(Res.string.film_replay), onReplay, Modifier.testTag(TestTags.RUN_REPLAY))
            if (onEyes != null) RoundButton(FitIcons.Eye, stringResource(Res.string.eyes_see), onEyes, Modifier.testTag(TestTags.RUN_EYES))
        }
        RoundButton(
            FitIcons.Expand, stringResource(Res.string.map_open_full_screen), onOpen,
            Modifier.align(Alignment.BottomEnd).padding(12.dp).testTag(TestTags.MAP_EXPAND),
        )
    }
}

/** As large as fits a phone: "21.1 km" in the largest, "1 h 12 min" a step smaller. */
@Composable
private fun sizeStyle(size: String) = when {
    size.length <= 7 -> MaterialTheme.typography.displayLarge
    size.length <= 10 -> MaterialTheme.typography.displayMedium
    else -> headlineFor(size)
}

/** How far it was, large, and what it was. */
@Composable
private fun Size(a: ActivitySummary, units: UnitSystem) {
    val size = ActivityFormat.size(a, units)?.resolve() ?: ActivityFormat.sportLabel(a.sport).resolve()
    RollingText(size, Modifier.semantics { heading() }.testTag(TestTags.SCREEN_TITLE), style = sizeStyle(size))
    SkyLineText(a.name.ifBlank { null } ?: ActivityFormat.sportLabel(a.sport).resolve())
}

/** The numbers one looks for first, two by two. */
@Composable
private fun MainCards(a: ActivitySummary, units: UnitSystem) {
    val climbed = ActivityFormat.elevation(a.totalAscentM, units)?.let { StatValue(it.resolve(), stringResource(Res.string.detail_climbed)) }
    StatCards(mainStats(a, units) + listOfNotNull(climbed))
}

@Composable
internal fun mainStats(a: ActivitySummary, units: UnitSystem): List<StatValue> = buildList {
    // A strength session's size is its time already.
    if ((a.distanceM ?: 0.0) > 0) {
        ActivityFormat.duration(a.movingS ?: a.elapsedS)?.let { add(StatValue(it, stringResource(Res.string.detail_time))) }
        ActivityFormat.paceOrSpeedNumber(a.sport, a.avgSpeedMps, units)?.let { add(StatValue(it.resolve(), ActivityFormat.paceOrSpeedUnit(a.sport, units).resolve(), color = ChartMetric.PACE.tone.text)) }
    }
    a.avgHr?.let { add(StatValue("$it", stringResource(Res.string.detail_average_bpm), color = ChartMetric.HEART_RATE.tone.text)) }
}

/** One bar per kilometre or mile: taller is faster, the fastest in orange. */
private fun LazyListScope.splits(detail: ActivityDetail, units: UnitSystem) {
    val imperial = units == UnitSystem.IMPERIAL
    val splits = if (imperial) detail.splitsMile else detail.splitsKm
    if (splits.isEmpty()) return
    val length = if (imperial) Units.METERS_PER_MILE else Units.METERS_PER_KM
    val sport = detail.summary.sport
    val speeds = splits.mapNotNull { it.avgSpeedMps }
    // The last stretch is usually a short one: the fastest is picked among the whole ones.
    val fastest = splits.filter { it.distanceM >= length - 1 }.ifEmpty { splits }.mapNotNull { it.avgSpeedMps }.maxOrNull()
    val least = speeds.minOrNull() ?: 0.0
    val from = least - ((speeds.maxOrNull() ?: 0.0) - least) * 0.3
    part(key = "splits", top = 30.dp) {
        SectionTitle(stringResource(if (imperial) Res.string.detail_every_mile else Res.string.detail_every_km))
        LabeledBars(
            splits.map { split ->
                val name = ActivityFormat.splitLabel(split.index, split.distanceM, length).resolve()
                val best = split.avgSpeedMps != null && split.avgSpeedMps == fastest
                BarItem(
                    value = split.avgSpeedMps ?: from,
                    over = ActivityFormat.paceOrSpeedNumber(sport, split.avgSpeedMps, units)?.resolve() ?: "–",
                    under = name,
                    description = stringResource(
                        Res.string.detail_split_row,
                        stringResource(if (imperial) Res.string.detail_split_mile else Res.string.detail_split_km, name),
                        splitWords(split, sport, units).resolve(),
                    ),
                    color = if (best) FitColors.Accent else FitColors.Ran,
                    overColor = if (best) FitColors.Accent else FitColors.White,
                )
            },
            Modifier.testTag(TestTags.SPLITS),
            height = 150.dp,
            from = from,
        )
    }
}

private fun splitWords(split: SplitDto, sport: Sport, units: UnitSystem): UiText = listOfNotNull(
    ActivityFormat.paceOrSpeedWords(sport, split.avgSpeedMps, units),
    ActivityFormat.elevationDiff(split.elevationDiffM, units),
    split.avgHr?.let { ActivityFormat.bpm(it) },
).joinedBy(", ")

private fun LazyListScope.through(
    charts: ChartData,
    onTop: ChartSeries?,
    summary: ActivitySummary,
    detail: ActivityDetail?,
    units: UnitSystem,
    onMap: Boolean,
    cursor: () -> Int?,
    onCursor: (Int?) -> Unit,
) {
    val shown = charts.series.filter { it !== onTop }
    if (shown.isEmpty()) return
    part(key = "through", top = 30.dp) {
        val at = cursor()
        Row {
            SectionTitle(
                stringResource(if (summary.sport == Sport.RUNNING) Res.string.detail_through_run else Res.string.detail_through_activity),
                Modifier.weight(1f),
                remark = at?.let { stringResource(Res.string.detail_at, moment(charts, it, units).resolve()) },
            )
        }
        Row(Modifier.padding(bottom = 10.dp).heightIn(min = if (at == null) 0.dp else 48.dp), verticalAlignment = Alignment.CenterVertically) {
            SmallNote(stringResource(if (onMap) Res.string.detail_slide_map else Res.string.detail_slide), Modifier.weight(1f))
            if (at != null) FitTextButton(stringResource(Res.string.action_clear), { onCursor(null) })
        }
    }
    shown.forEach { series ->
        part(key = "chart-${series.metric}") { MetricChart(charts, series, summary, detail, units, cursor, onCursor) }
    }
}

/** "5.5 km, 28:30": how far along, and when. */
private fun moment(charts: ChartData, i: Int, units: UnitSystem): UiText {
    val time = charts.time[i]?.let { ActivityFormat.duration(it) }?.let { UiText.Plain(it) }
    val distance = charts.distance?.get(i)?.let { ActivityFormat.distanceShort(it, units) }
    return listOfNotNull(distance, time).joinedBy(", ")
}

private fun LazyListScope.numbers(a: ActivitySummary, d: ActivityDetail, units: UnitSystem) = part(key = "numbers", top = 12.dp) {
    val pace = ActivityFormat.usesPace(a.sport)
    val rpm = d.cadenceUnit
    val stats = buildList {
        ActivityFormat.distance(a.distanceM, units)?.let { add(StatValue(it.resolve(), stringResource(Res.string.detail_distance))) }
        ActivityFormat.duration(a.elapsedS)?.let { add(StatValue(it, stringResource(Res.string.detail_with_stops))) }
        ActivityFormat.paceOrSpeedNumber(a.sport, d.maxSpeedMps, units)?.let {
            add(StatValue(it.resolve(), stringResource(if (pace) Res.string.detail_fastest_pace else Res.string.detail_top_speed), color = ChartMetric.PACE.tone.text))
        }
        d.maxHr?.let { add(StatValue("$it", stringResource(Res.string.detail_highest_bpm), color = ChartMetric.HEART_RATE.tone.text)) }
        ActivityFormat.elevation(a.totalAscentM, units)?.let { add(StatValue(it.resolve(), stringResource(Res.string.detail_climbed), color = ChartMetric.ELEVATION.tone.text)) }
        ActivityFormat.elevation(d.totalDescentM, units)?.let { add(StatValue(it.resolve(), stringResource(Res.string.detail_went_down), color = ChartMetric.ELEVATION.tone.text)) }
        Charts.format(ChartMetric.CADENCE, d.avgCadence, units, rpm)?.let { add(StatValue(it.resolve(), stringResource(Res.string.detail_cadence), color = ChartMetric.CADENCE.tone.text)) }
        d.avgPower?.let { add(StatValue(ActivityFormat.watts(it).resolve(), stringResource(Res.string.detail_average_power))) }
        d.maxPower?.let { add(StatValue(ActivityFormat.watts(it).resolve(), stringResource(Res.string.detail_highest_power))) }
        d.calories?.let { add(StatValue("$it", stringResource(Res.string.detail_calories))) }
    }
    if (stats.isNotEmpty()) {
        SectionTitle(stringResource(Res.string.detail_all_numbers))
        StatGrid(stats, style = MaterialTheme.typography.titleLarge)
    }
}

/** Garmin's training effect: its main benefit, and the aerobic and anaerobic numbers, 0.0 to 5.0. */
private fun LazyListScope.effect(d: ActivityDetail) {
    val e = d.trainingEffect ?: return
    part(key = "effect", top = 30.dp) {
        val stats = buildList {
            ActivityFormat.benefit(e.label)?.let { add(StatValue(it.resolve(), stringResource(Res.string.detail_benefit))) }
            e.aerobic?.let { add(StatValue(ProgressFormat.decimal(it), stringResource(Res.string.detail_aerobic))) }
            e.anaerobic?.let { add(StatValue(ProgressFormat.decimal(it), stringResource(Res.string.detail_anaerobic))) }
        }
        SectionTitle(stringResource(Res.string.detail_training_effect))
        StatGrid(stats, Modifier.testTag(TestTags.ACTIVITY_EFFECT), style = MaterialTheme.typography.titleLarge)
    }
}

/** The watch's training load and the one calculated here, each under its own name. */
private fun LazyListScope.load(a: ActivitySummary, d: ActivityDetail) {
    val loads = listOfNotNull(d.deviceTrainingLoad, a.trainingLoad).distinctBy { it.source }
    if (loads.isEmpty()) return
    part(key = "load", top = 30.dp) {
        SectionTitle(stringResource(Res.string.stat_training_load))
        RowsCard(
            loads.map { load ->
                {
                    val here = load.source == MetricSource.CALCULATED
                    FitRow(
                        stringResource(if (here) Res.string.detail_calculated_here else Res.string.stat_from_watch),
                        remark = if (here) stringResource(Res.string.detail_from_heart_rate) else null,
                        value = load.value.roundToLong().toString(),
                    )
                }
            },
        )
    }
}

private fun LazyListScope.bestParts(efforts: List<BestEffortDto>) {
    if (efforts.isEmpty()) return
    part(key = "efforts", top = 30.dp) {
        SectionTitle(stringResource(Res.string.detail_best_parts))
        RowsCard(
            efforts.map { effort ->
                {
                    FitRow(
                        ActivityFormat.effortLabel(effort.type).resolve(),
                        remark = ActivityFormat.recordLabel(effort.prRank)?.resolve(),
                        value = ActivityFormat.duration(effort.elapsedS) ?: "–",
                    )
                }
            },
        )
    }
}

@Composable
private fun Laps(laps: List<LapDto>, sport: Sport, units: UnitSystem) {
    var open by rememberSaveable { mutableStateOf(false) }
    FitCard(padding = PaddingValues(horizontal = 18.dp, vertical = 4.dp)) {
        FitRow(
            pluralStringResource(Res.plurals.detail_laps, laps.size, laps.size),
            onClick = { open = !open },
            trailing = { Icon(if (open) FitIcons.ChevronUp else FitIcons.ChevronDown, null, Modifier.size(20.dp), tint = FitColors.Muted) },
        )
        if (open) {
            laps.forEach { lap ->
                RowLine()
                FitRow(
                    stringResource(Res.string.detail_lap, lap.index + 1),
                    remark = listOfNotNull(
                        ActivityFormat.distance(lap.distanceM, units),
                        ActivityFormat.paceOrSpeedWords(sport, lap.avgSpeedMps, units),
                        lap.avgHr?.let { ActivityFormat.bpm(it) },
                    ).joinedBy(", ").resolve(),
                    value = ActivityFormat.duration(lap.timerS ?: lap.elapsedS) ?: "–",
                )
            }
        }
    }
}
