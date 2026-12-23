package io.fitplatform.shared.streets

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import io.fitplatform.contracts.api.streets.SegmentDto
import io.fitplatform.contracts.api.streets.StreetRunDto
import io.fitplatform.contracts.api.streets.StreetsStatus
import io.fitplatform.contracts.api.streets.TerritoryDto
import io.fitplatform.contracts.api.streets.TownStreetsDto
import io.fitplatform.designsystem.EmptyState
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
import io.fitplatform.designsystem.SmallNote
import io.fitplatform.designsystem.StatValue
import io.fitplatform.designsystem.TopPill
import io.fitplatform.designsystem.pageTopPadding
import io.fitplatform.designsystem.part
import io.fitplatform.domain.ServerClock
import io.fitplatform.shared.Dates
import io.fitplatform.shared.activities.ActivityFormat
import io.fitplatform.shared.activities.FullScreenRouteMap
import io.fitplatform.shared.activities.RoutePicture
import io.fitplatform.shared.calendar.ConfirmDialog
import io.fitplatform.shared.plus.PlusBook
import io.fitplatform.shared.reminders.StreetNoteRow
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.map_open_full_screen
import io.fitplatform.shared.resources.street_route_find
import io.fitplatform.shared.resources.streets_days_left
import io.fitplatform.shared.resources.streets_fading
import io.fitplatform.shared.resources.streets_finished
import io.fitplatform.shared.resources.streets_last_day
import io.fitplatform.shared.resources.streets_left
import io.fitplatform.shared.resources.streets_line
import io.fitplatform.shared.resources.streets_line_unnamed
import io.fitplatform.shared.resources.streets_looking_text
import io.fitplatform.shared.resources.streets_looking_title
import io.fitplatform.shared.resources.streets_map_left
import io.fitplatform.shared.resources.streets_map_ran
import io.fitplatform.shared.resources.streets_map_yours
import io.fitplatform.shared.resources.streets_new
import io.fitplatform.shared.resources.streets_none_text
import io.fitplatform.shared.resources.streets_none_title
import io.fitplatform.shared.resources.streets_of_town
import io.fitplatform.shared.resources.streets_others
import io.fitplatform.shared.resources.streets_others_none
import io.fitplatform.shared.resources.streets_others_text
import io.fitplatform.shared.resources.streets_play
import io.fitplatform.shared.resources.streets_play_ok
import io.fitplatform.shared.resources.streets_play_text
import io.fitplatform.shared.resources.streets_ran
import io.fitplatform.shared.resources.streets_stop
import io.fitplatform.shared.resources.streets_take
import io.fitplatform.shared.resources.streets_take_runs
import io.fitplatform.shared.resources.streets_title
import io.fitplatform.shared.resources.streets_yours
import io.fitplatform.shared.resources.streets_yours_line
import io.fitplatform.shared.resources.streets_yours_rule
import io.fitplatform.shared.resources.value_percent
import io.fitplatform.shared.ui.BackButton
import io.fitplatform.shared.ui.SkyTop
import io.fitplatform.shared.ui.TestTags
import io.fitplatform.shared.ui.heroHeight
import io.fitplatform.shared.ui.loadingPart
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

/** Which of the town's streets are lit. */
private enum class Lit { RAN, YOURS, LEFT }

/** Your town: the streets you ran light up on its map, and what each run added. */
@Composable
fun StreetsScreen(onBack: () -> Unit, onOpenActivity: (String) -> Unit, onFindRoute: () -> Unit = {}, onRecord: () -> Unit = {}) {
    val vm = koinViewModel<StreetsViewModel>()
    val s by vm.state.collectAsStateWithLifecycle()
    var lit by rememberSaveable { mutableStateOf(Lit.RAN) }
    var fullScreen by rememberSaveable { mutableStateOf(false) }
    var asking by rememberSaveable { mutableStateOf(false) }
    val games = koinViewModel<TownPlayViewModel>()
    val g by games.state.collectAsStateWithLifecycle()
    var open by remember { mutableStateOf<SegmentDto?>(null) }
    val plus = koinInject<PlusBook>()
    // Again once the streets are here, and when one starts to play or stops.
    LaunchedEffect(s.town?.status, s.town?.territory?.sharing) { if (s.town?.status == StreetsStatus.READY) games.refresh() }
    LaunchedEffect(g.runReady) {
        if (g.runReady) {
            games.runSeen()
            onRecord()
        }
    }
    val town = s.town
    val ready = town?.status == StreetsStatus.READY
    // What is yours lies over what you ran once, so it is brighter; the often run is brightest.
    val shown = when (lit) { Lit.RAN -> s.ran; Lit.YOURS -> s.often; Lit.LEFT -> s.left }
    val under = remember(lit, s.ran, s.held) { if (lit == Lit.YOURS) listOfNotNull(s.ran, s.held) else emptyList() }
    FitPage(
        top = {
            if (!ready || s.bounds == null) SkyTop(room = 120.dp)
            else Box {
                val size = Modifier.fillMaxWidth().height(heroHeight(0.52f))
                // Another set of lines is drawn from its start again.
                key(lit) {
                    RoutePicture(
                        shown, size.testTag(TestTags.STREETS_MAP), others = under, rivals = s.rivals.takeIf { lit == Lit.YOURS }, bounds = s.bounds, lineWidth = 2.dp, startDot = false,
                        padding = PaddingValues(start = 16.dp, end = 16.dp, top = pageTopPadding(), bottom = PanelOverlap + 26.dp),
                        creditBottom = PanelOverlap + 6.dp, onTap = { fullScreen = true },
                        description = stringResource(when (lit) { Lit.RAN -> Res.string.streets_map_ran; Lit.YOURS -> Res.string.streets_map_yours; Lit.LEFT -> Res.string.streets_map_left }),
                    )
                }
                RoundButton(
                    FitIcons.Expand, stringResource(Res.string.map_open_full_screen), { fullScreen = true },
                    Modifier.align(Alignment.BottomEnd).padding(end = 16.dp, bottom = PanelOverlap + 28.dp),
                )
            }
        },
        bar = {
            BackButton(onBack)
            TopPill(town?.town ?: stringResource(Res.string.streets_title))
        },
        handle = ready, sky = !ready, picture = ready,
    ) {
        when {
            town == null && s.error == null -> loadingPart()
            town == null -> part(key = "failed") { EmptyState(icon = FitIcons.Activity, title = stringResource(Res.string.streets_title), message = s.error.orEmpty()) }
            town.status == StreetsStatus.NO_RUNS -> part(key = "none") {
                EmptyState(icon = FitIcons.Activity, title = stringResource(Res.string.streets_none_title), message = stringResource(Res.string.streets_none_text))
            }
            town.status == StreetsStatus.LOOKING -> part(key = "looking") {
                EmptyState(icon = FitIcons.Activity, title = stringResource(Res.string.streets_looking_title), message = stringResource(Res.string.streets_looking_text))
            }
            else -> streetParts(town, s.units, lit, { lit = it }, onOpenActivity, onFindRoute)
        }
        if (ready && lit == Lit.RAN) townPlayParts(g, s.units, onJoin = { asking = true }, onOpen = { x -> plus.need { open = x } })
        if (ready && lit == Lit.YOURS) town?.territory?.let { t ->
            if (t.toTake.isNotEmpty()) part(key = "to-take", top = 30.dp) {
                SectionTitle(stringResource(Res.string.streets_take))
                RowsCard(
                    t.toTake.take(TAKEN_SHOWN).map { x -> @Composable { FitRow(x.name, remark = x.owner, value = pluralStringResource(Res.plurals.streets_take_runs, x.days, x.days)) } },
                    Modifier.testTag(TestTags.STREETS_TAKE),
                )
            }
            part(key = "others", top = 30.dp) { Others(t, s.units, s.other, vm::pick, s.sharing, s.sharingError, onPlay = { asking = true }, onStop = { vm.share(false) }) }
        }
    }
    open?.let { x -> SegmentPage(x, s.units, onRun = { games.run(x) }, onDrop = { games.drop(x) }, onBlocked = games::refresh) { open = null } }
    if (asking) {
        ConfirmDialog(
            stringResource(Res.string.streets_play), stringResource(Res.string.streets_play_text), stringResource(Res.string.streets_play_ok),
            onConfirm = { vm.share(true) }, onDismiss = { asking = false },
        )
    }
    val lines = shown
    if (fullScreen && town != null && (lines != null || under.isNotEmpty())) {
        val yours = lit == Lit.YOURS
        FullScreenRouteMap(
            route = if (yours) lines else null, startDot = false, marks = emptyList(), cursor = null, title = town.town,
            stats = town.territory?.takeIf { yours }?.let {
                listOf(StatValue(ActivityFormat.distanceShort(it.heldM.toDouble(), s.units).resolve(), pluralStringResource(Res.plurals.streets_yours_line, it.streets, it.streets)))
            } ?: listOf(StatValue(stringResource(Res.string.value_percent, StreetsMath.percent(town)), stringResource(Res.string.streets_of_town))),
            onClose = { fullScreen = false }, others = if (yours) under else listOfNotNull(lines), bounds = s.bounds, strong = !yours, rivals = s.rivals.takeIf { yours },
        )
    }
}

private fun LazyListScope.streetParts(t: TownStreetsDto, units: UnitSystem, lit: Lit, onLit: (Lit) -> Unit, onOpenActivity: (String) -> Unit, onFindRoute: () -> Unit) {
    val yours = t.territory?.takeIf { lit == Lit.YOURS }
    part(key = "share") {
        Column(Modifier.testTag(TestTags.STREETS_SHARE).semantics(mergeDescendants = true) { heading() }) {
            val big = if (yours != null) ActivityFormat.distanceShort(yours.heldM.toDouble(), units).resolve() else stringResource(Res.string.value_percent, StreetsMath.percent(t))
            RollingText(big, style = MaterialTheme.typography.displayLarge)
            val ran = ActivityFormat.distanceNumber(t.ranM.toDouble(), units).resolve()
            val all = ActivityFormat.distanceShort(t.totalM.toDouble(), units).resolve()
            Text(
                if (yours != null) pluralStringResource(Res.plurals.streets_yours_line, yours.streets, yours.streets)
                else if (t.streets > 0) stringResource(Res.string.streets_line, t.streetsRan, t.streets, ran, all) else stringResource(Res.string.streets_line_unnamed, ran, all),
                style = MaterialTheme.typography.bodyLarge, color = FitColors.Muted,
            )
        }
        FitSegments(
            listOfNotNull(Lit.RAN to stringResource(Res.string.streets_ran), (Lit.YOURS to stringResource(Res.string.streets_yours)).takeIf { t.territory != null }, Lit.LEFT to stringResource(Res.string.streets_left)), lit, onLit,
            Modifier.padding(top = 16.dp), container = FitColors.Top,
        )
        if (yours != null) SmallNote(if (yours.sharing) stringResource(Res.string.streets_others_text) else stringResource(Res.string.streets_yours_rule, TerritoryDto.DAYS), Modifier.padding(top = 14.dp))
        else if (t.ranM < t.totalM) FitPrimaryButton(stringResource(Res.string.street_route_find), onFindRoute, Modifier.fillMaxWidth().padding(top = 16.dp).testTag(TestTags.OPEN_STREET_ROUTE))
    }
    if (yours != null) {
        if (yours.fading.isNotEmpty()) part(key = "fading", top = 30.dp) {
            SectionTitle(stringResource(Res.string.streets_fading))
            RowsCard(
                yours.fading.take(SHOWN).map { f ->
                    @Composable { FitRow(f.name, value = if (f.daysLeft == 0) stringResource(Res.string.streets_last_day) else pluralStringResource(Res.plurals.streets_days_left, f.daysLeft, f.daysLeft)) }
                },
                Modifier.testTag(TestTags.STREETS_FADING),
            )
        }
        return
    }
    if (t.runs.isNotEmpty()) part(key = "runs", top = 30.dp) {
        SectionTitle(stringResource(Res.string.streets_new))
        val zone = TimeZone.currentSystemDefault()
        val thisYear = ServerClock.now().toLocalDateTime(zone).year
        RowsCard(
            t.runs.take(SHOWN).map { run ->
                @Composable {
                    FitRow(
                        Dates.date(run.startAt.toLocalDateTime(zone).date, thisYear).resolve(), remark = streetsFinished(run),
                        value = newMeters(run, units), onClick = { onOpenActivity(run.activityId) },
                    )
                }
            },
        )
    }
}

/** The others in town who play too, and what they hold; or the way in. */
@Composable
private fun Others(t: TerritoryDto, units: UnitSystem, picked: Int?, onPick: (Int) -> Unit, busy: Boolean, error: String?, onPlay: () -> Unit, onStop: () -> Unit) {
    SectionTitle(stringResource(Res.string.streets_others))
    if (t.sharing) {
        if (t.others.isEmpty()) SmallNote(stringResource(Res.string.streets_others_none))
        else RowsCard(
            t.others.mapIndexed { i, o ->
                @Composable {
                    FitRow(
                        o.name, value = ActivityFormat.distanceShort(o.heldM.toDouble(), units).resolve(), titleColor = if (i == picked) FitColors.Accent else FitColors.White,
                        onClick = { onPick(i) }, trailing = { if (i == picked) Icon(FitIcons.Check, null, tint = FitColors.Accent) },
                    )
                }
            },
            Modifier.testTag(TestTags.STREETS_OTHERS),
        )
        StreetNoteRow(Modifier.padding(top = 10.dp))
    } else {
        SmallNote(stringResource(Res.string.streets_others_text))
    }
    FitSecondaryButton(
        stringResource(if (t.sharing) Res.string.streets_stop else Res.string.streets_play), if (t.sharing) onStop else onPlay,
        Modifier.fillMaxWidth().padding(top = 14.dp).testTag(TestTags.STREETS_PLAY), loading = busy,
    )
    if (error != null) SmallNote(error, Modifier.padding(top = 10.dp))
}

/** On a run that was the first along some street. */
@Composable
internal fun NewStreets(run: StreetRunDto, units: UnitSystem, onOpen: () -> Unit) = RowsCard(
    listOf { FitRow(stringResource(Res.string.streets_new), Modifier.testTag(TestTags.OPEN_STREETS), remark = streetsFinished(run), value = newMeters(run, units), onClick = onOpen) },
)

@Composable
private fun streetsFinished(run: StreetRunDto): String? = if (run.newStreets > 0) pluralStringResource(Res.plurals.streets_finished, run.newStreets, run.newStreets) else null

/** "+1.2 km". */
@Composable
private fun newMeters(run: StreetRunDto, units: UnitSystem): String = "+" + ActivityFormat.distanceShort(run.newM.toDouble(), units).resolve()

private const val SHOWN = 20
private const val TAKEN_SHOWN = 10
