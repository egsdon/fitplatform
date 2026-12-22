package io.fitplatform.shared.journey

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.designsystem.FitBar
import io.fitplatform.designsystem.FitCard
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitIcons
import io.fitplatform.designsystem.FitPage
import io.fitplatform.designsystem.FitPrimaryButton
import io.fitplatform.designsystem.FitRow
import io.fitplatform.designsystem.FitSecondaryButton
import io.fitplatform.designsystem.FitSheet
import io.fitplatform.designsystem.FitTextButton
import io.fitplatform.designsystem.FitTextField
import io.fitplatform.designsystem.part
import io.fitplatform.designsystem.RowsCard
import io.fitplatform.designsystem.SectionTitle
import io.fitplatform.designsystem.SkyDot
import io.fitplatform.designsystem.SkyHills
import io.fitplatform.designsystem.SkyLine
import io.fitplatform.designsystem.SkyScene
import io.fitplatform.designsystem.SkyWeather
import io.fitplatform.designsystem.SmallNote
import io.fitplatform.designsystem.StatGrid
import io.fitplatform.designsystem.StatValue
import io.fitplatform.designsystem.TrailColor
import io.fitplatform.contracts.units.Units
import io.fitplatform.shared.Dates
import io.fitplatform.shared.UiText
import io.fitplatform.shared.activities.ActivityFormat
import io.fitplatform.shared.activities.MapBounds
import io.fitplatform.shared.activities.RouteGeometry
import io.fitplatform.shared.activities.RoutePicture
import io.fitplatform.shared.activities.decodePolyline
import io.fitplatform.shared.progress.RecoveryFormat
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.action_cancel
import io.fitplatform.shared.resources.journey_ahead
import io.fitplatform.shared.resources.journey_another
import io.fitplatform.shared.resources.journey_arrived
import io.fitplatform.shared.resources.journey_card
import io.fitplatform.shared.resources.journey_change
import io.fitplatform.shared.resources.journey_earlier
import io.fitplatform.shared.resources.journey_from_to
import io.fitplatform.shared.resources.journey_left
import io.fitplatform.shared.resources.journey_near
import io.fitplatform.shared.resources.journey_next
import io.fitplatform.shared.resources.journey_nothing
import io.fitplatform.shared.resources.journey_postcards
import io.fitplatform.shared.resources.journey_restart
import io.fitplatform.shared.resources.journey_run
import io.fitplatform.shared.resources.journey_search
import io.fitplatform.shared.resources.journey_stop
import io.fitplatform.shared.resources.journey_stop_text
import io.fitplatform.shared.resources.journey_stop_yes
import io.fitplatform.shared.resources.journey_title
import io.fitplatform.shared.resources.journey_where
import io.fitplatform.shared.sky.SkyModel
import io.fitplatform.shared.ui.BackButton
import io.fitplatform.shared.ui.SkyTitle
import io.fitplatform.shared.ui.SkyTop
import io.fitplatform.shared.ui.TestTags
import io.fitplatform.shared.ui.loadingPart
import io.fitplatform.shared.ui.messagePart
import io.fitplatform.shared.ui.rememberGoing
import kotlin.math.roundToInt
import kotlinx.datetime.TimeZone
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

/** "8.4 km" close by, "243 km" further off. */
internal fun wayLeft(meters: Double, units: UnitSystem): UiText {
    val far = meters / if (units == UnitSystem.IMPERIAL) Units.METERS_PER_MILE else Units.METERS_PER_KM
    return ActivityFormat.distanceUnit(if (far < 10) ActivityFormat.distanceNumber(meters, units) else RecoveryFormat.grouped(far.roundToInt()), units)
}

/** Running to a real city: where on its road you are, the towns you came through, and those still ahead. */
@Composable
fun JourneyScreen(onBack: () -> Unit, onOpenActivity: (String) -> Unit) {
    val vm = koinViewModel<JourneyViewModel>()
    val s by vm.state.collectAsStateWithLifecycle()
    var stopping by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { vm.refresh() }
    val none = s.loaded && s.current == null
    LaunchedEffect(none) { if (none) vm.search("") }
    val now = s.current
    val zone = remember { TimeZone.currentSystemDefault() }
    FitPage(
        sky = true,
        top = { if (now != null && !s.choosing) JourneyTop(now, s.units) else SkyTop { SkyTitle(stringResource(if (s.choosing) Res.string.journey_where else Res.string.journey_title)) } },
        bar = { BackButton(if (s.picking) ({ vm.pick(false) }) else onBack) },
    ) {
        messagePart(s.message, true, vm::dismissMessage)
        when {
            !s.loaded -> if (s.message == null) loadingPart()
            s.choosing -> choosingParts(s, vm) { stopping = true }
            now != null -> {
                part(key = "numbers", top = 14.dp) { Numbers(now, s.units) }
                part(key = "map", top = 16.dp) { RoadMap(now) }
                if (now.arrived) part(key = "next", top = 20.dp) {
                    FitPrimaryButton(stringResource(Res.string.journey_another), { vm.pick(true) }, Modifier.fillMaxWidth().testTag(TestTags.JOURNEY_CHANGE))
                }
                now.postcards.asReversed().forEachIndexed { i, card ->
                    part(key = "card-${card.stop.meters}", top = if (i == 0) 28.dp else 12.dp) {
                        if (i == 0) SectionTitle(stringResource(Res.string.journey_postcards))
                        PostcardCard(card, s.units, zone) { onOpenActivity(card.run.id) }
                    }
                }
                if (now.ahead.isNotEmpty()) part(key = "ahead", top = 28.dp) {
                    SectionTitle(stringResource(Res.string.journey_ahead))
                    RowsCard(now.ahead.map { stop -> { FitRow(stop.name, value = wayLeft(stop.meters - now.run, s.units).resolve()) } })
                }
                if (s.earlier.isNotEmpty()) part(key = "earlier", top = 28.dp) {
                    SectionTitle(stringResource(Res.string.journey_earlier))
                    RowsCard(s.earlier.map { j -> { FitRow(stringResource(Res.string.journey_from_to, j.journey.from, j.journey.to), value = wayLeft(j.journey.meters.toDouble(), s.units).resolve()) } })
                }
                if (!now.arrived) part(key = "change", top = 20.dp) {
                    FitTextButton(stringResource(Res.string.journey_change), { vm.pick(true) }, Modifier.fillMaxWidth().testTag(TestTags.JOURNEY_CHANGE))
                }
            }
        }
    }
    if (stopping && now != null) {
        FitSheet(
            title = stringResource(Res.string.journey_stop, now.journey.to),
            onDismiss = { stopping = false },
            buttons = { sheet ->
                FitSecondaryButton(stringResource(Res.string.action_cancel), { sheet.close() }, Modifier.weight(1f))
                FitPrimaryButton(stringResource(Res.string.journey_stop_yes), { vm.giveUp(); sheet.close() }, Modifier.weight(1f))
            },
        ) { Text(stringResource(Res.string.journey_stop_text), style = MaterialTheme.typography.bodyLarge, color = FitColors.Muted) }
    }
}

private fun LazyListScope.choosingParts(s: JourneyUiState, vm: JourneyViewModel, onStop: () -> Unit) {
    if (s.busy) {
        loadingPart()
        return
    }
    val under = s.current?.takeIf { !it.arrived }
    part(key = "search", top = 14.dp) {
        FitTextField(s.query, vm::search, stringResource(Res.string.journey_search), Modifier.testTag(TestTags.JOURNEY_SEARCH))
        if (under != null) SmallNote(stringResource(Res.string.journey_restart, under.journey.to), Modifier.padding(top = 10.dp))
    }
    val cities = s.cities?.filter { under == null || it.name != under.journey.to }
    if (cities != null) part(key = "cities", top = 20.dp) {
        if (s.query.isBlank() && cities.isNotEmpty()) SectionTitle(stringResource(Res.string.journey_near))
        when {
            cities.isNotEmpty() -> RowsCard(cities.map { c -> { FitRow(c.name, Modifier.testTag(TestTags.JOURNEY_CITY), remark = c.country, onClick = { vm.start(c) }) } })
            s.query.isNotBlank() -> SmallNote(stringResource(Res.string.journey_nothing))
        }
    }
    if (under != null) part(key = "stop", top = 20.dp) {
        FitTextButton(stringResource(Res.string.journey_stop, under.journey.to), onStop, Modifier.fillMaxWidth())
    }
}

private const val FROM = 0.06f
private const val TO = 0.92f

/** What comes next, and the hills to the city, orange as far as you have come. */
@Composable
private fun JourneyTop(now: JourneyNow, units: UnitSystem) {
    val at = FROM + (TO - FROM) * now.share
    val next = now.ahead.firstOrNull()
    SkyTop(
        Modifier.testTag(TestTags.JOURNEY_TOP), room = 120.dp,
        lines = remember(at) { listOf(SkyLine(TrailColor, to = TO, dotted = true), SkyLine(FitColors.Accent, to = at)) },
        dots = remember(at) { listOf(SkyDot(TO, 7.dp, FitColors.White), SkyDot(at, 8.dp, FitColors.Accent, pulse = !now.arrived)) },
        gone = rememberGoing(at),
    ) {
        SkyTitle(
            if (next == null) stringResource(Res.string.journey_arrived, now.journey.to) else stringResource(Res.string.journey_next, wayLeft(next.meters - now.run, units).resolve(), next.name),
            stringResource(Res.string.journey_from_to, now.journey.from, now.journey.to),
        )
    }
}

@Composable
private fun Numbers(now: JourneyNow, units: UnitSystem) = StatGrid(
    listOfNotNull(
        StatValue(wayLeft(minOf(now.run, now.journey.meters.toDouble()), units).resolve(), stringResource(Res.string.journey_run)),
        if (now.arrived) null else StatValue(wayLeft(now.left, units).resolve(), stringResource(Res.string.journey_left)),
    ),
)

/** The whole road, faint, and the part behind you. */
@Composable
private fun RoadMap(now: JourneyNow) {
    val points = remember(now.journey.route) { decodePolyline(now.journey.route) }
    val whole = remember(points) { RouteGeometry.of(points) } ?: return
    val behind = remember(points, now.share) { JourneyMath.gone(points, now.share) }
    val bounds = remember(whole) { MapBounds.around(listOf(whole)) }
    RoutePicture(
        remember(behind) { RouteGeometry.of(behind) }, Modifier.fillMaxWidth().height(320.dp).clip(MaterialTheme.shapes.large).testTag(TestTags.JOURNEY_MAP),
        others = remember(whole) { listOf(whole) }, bounds = bounds, padding = PaddingValues(32.dp), lineWidth = 4.dp,
        cursor = { behind.last() }, creditBottom = 10.dp,
        description = stringResource(Res.string.journey_from_to, now.journey.from, now.journey.to),
    )
}

private val CardHills = listOf(0.3f, 0.42f, 0.55f).map { SkyHills.plain(it) }

/** A town you ran to: its name on the sky of the very run that got there, with the way so far as its stamp. */
@Composable
private fun PostcardCard(card: Postcard, units: UnitSystem, zone: TimeZone, onClick: () -> Unit) {
    val sky = koinInject<SkyModel>()
    val time = remember(card.run.id) { sky.timeOf(card.run) }
    val day = remember(card.run.id, zone) { ActivityFormat.localStart(card.run.startAt, card.run.utcOffsetS, zone).date }
    FitCard(Modifier.testTag(TestTags.JOURNEY_POSTCARD), onClick = onClick, padding = PaddingValues(0.dp)) {
        Box(Modifier.fillMaxWidth().height(150.dp)) {
            SkyScene(CardHills[card.stop.meters % CardHills.size], Modifier.fillMaxSize(), time, SkyWeather.CLEAR, living = false)
            Column(Modifier.align(Alignment.TopStart).padding(start = 18.dp, top = 16.dp, end = 96.dp)) {
                Text(card.stop.name, style = MaterialTheme.typography.headlineMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(card.stop.country, style = MaterialTheme.typography.bodyMedium, color = FitColors.OnSky)
            }
            val edge = FitColors.OnSky
            Box(
                Modifier.align(Alignment.TopEnd).padding(14.dp).drawBehind {
                    val dash = 4.dp.toPx()
                    drawRoundRect(edge, cornerRadius = CornerRadius(5.dp.toPx()), style = Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(dash, dash))))
                }.padding(horizontal = 10.dp, vertical = 10.dp).clearAndSetSemantics { },
            ) { Text(wayLeft(card.stop.meters.toDouble(), units).resolve(), style = MaterialTheme.typography.labelLarge, color = FitColors.OnSky) }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(card.run.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(Dates.fullDate(day, null).resolve(), style = MaterialTheme.typography.bodyMedium, color = FitColors.Muted, maxLines = 1)
            }
            Icon(FitIcons.ChevronRight, null, Modifier.size(20.dp), tint = FitColors.Muted)
        }
    }
}

/** The journey on Home: how far, and which town is next. */
@Composable
internal fun JourneyCard(now: JourneyNow, units: UnitSystem, onClick: () -> Unit) {
    val next = now.ahead.firstOrNull()
    FitCard(Modifier.testTag(TestTags.HOME_JOURNEY), onClick = onClick) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                stringResource(if (next == null) Res.string.journey_arrived else Res.string.journey_card, now.journey.to), Modifier.weight(1f).alignByBaseline(),
                style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            if (next != null) Text(
                stringResource(Res.string.journey_next, wayLeft(next.meters - now.run, units).resolve(), next.name), Modifier.alignByBaseline(),
                style = MaterialTheme.typography.bodyMedium, color = FitColors.Muted, maxLines = 1,
            )
        }
        FitBar(now.share, Modifier.padding(top = 14.dp), color = FitColors.Accent)
    }
}
