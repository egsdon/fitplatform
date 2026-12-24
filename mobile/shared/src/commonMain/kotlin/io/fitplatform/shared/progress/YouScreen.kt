package io.fitplatform.shared.progress

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.fitplatform.contracts.api.activity.EffortType
import io.fitplatform.contracts.api.activity.PersonalRecordDto
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitIcons
import io.fitplatform.designsystem.FitPage
import io.fitplatform.designsystem.FitPrimaryButton
import io.fitplatform.designsystem.FitRow
import io.fitplatform.designsystem.FitSecondaryButton
import io.fitplatform.designsystem.RoundButton
import io.fitplatform.designsystem.RowsCard
import io.fitplatform.designsystem.SectionTitle
import io.fitplatform.designsystem.SkyHills
import io.fitplatform.designsystem.SkyNow
import io.fitplatform.designsystem.SkyTime
import io.fitplatform.designsystem.TownColors
import io.fitplatform.designsystem.headlineFor
import io.fitplatform.designsystem.part
import io.fitplatform.designsystem.rememberAppearing
import io.fitplatform.designsystem.signType
import io.fitplatform.shared.Dates
import io.fitplatform.shared.Hours
import io.fitplatform.shared.UiText
import io.fitplatform.shared.activities.ActivityFormat
import io.fitplatform.shared.plus.PlusBook
import io.fitplatform.shared.plus.PlusPill
import io.fitplatform.shared.profile.AvatarButton
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.journey_title
import io.fitplatform.shared.resources.progress_records
import io.fitplatform.shared.resources.settings_title
import io.fitplatform.shared.resources.shoes_heading
import io.fitplatform.shared.resources.tab_me
import io.fitplatform.shared.resources.tab_you
import io.fitplatform.shared.resources.town_just_run
import io.fitplatform.shared.resources.trophies_title
import io.fitplatform.shared.resources.unit_kilometers_short
import io.fitplatform.shared.resources.unit_miles_short
import io.fitplatform.shared.resources.week_title
import io.fitplatform.shared.resources.year_title
import io.fitplatform.shared.resources.you_body
import io.fitplatform.shared.resources.you_in_year
import io.fitplatform.shared.resources.you_no_stars
import io.fitplatform.shared.resources.you_no_stars_text
import io.fitplatform.shared.resources.you_runs
import io.fitplatform.shared.resources.you_stars
import io.fitplatform.shared.resources.you_this_year
import io.fitplatform.shared.ui.PageTitle
import io.fitplatform.shared.ui.SkyLineText
import io.fitplatform.shared.ui.SkyTop
import io.fitplatform.shared.ui.TestTags
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.datetime.Month
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

/** Where You leads to. */
class YouWays(
    val run: (String) -> Unit, val runs: () -> Unit, val body: () -> Unit, val trophies: () -> Unit, val shoes: () -> Unit, val week: () -> Unit,
    val year: () -> Unit, val journey: () -> Unit, val profile: () -> Unit, val settings: () -> Unit, val record: () -> Unit,
)

/** The You tab: the year as a sky with a star for every run, your fastest as stones, and the ways to the rest about you. */
@Composable
fun YouScreen(go: YouWays) {
    val vm = koinViewModel<YouViewModel>()
    val s by vm.state.collectAsStateWithLifecycle()
    val plusBook = koinInject<PlusBook>()
    val plus by plusBook.state.collectAsStateWithLifecycle()
    // Asked again when you come back to the tab: a run uploaded meanwhile can be a record.
    var shownBefore by rememberSaveable { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        if (shownBefore) vm.refresh() else shownBefore = true
        onPauseOrDispose { }
    }
    // Three buttons in a row hold their words only up to here: beyond, they are rows like the rest.
    val big = LocalDensity.current.fontScale > 1.3f
    FitPage(
        sky = true,
        top = { YearTop(s, vm::choose, vm::go, go.run) },
        bar = {
            PageTitle(stringResource(Res.string.tab_you))
            if (plus != null) PlusPill(plusBook::open)
            RoundButton(FitIcons.Settings, stringResource(Res.string.settings_title), go.settings, Modifier.testTag(TestTags.OPEN_SETTINGS))
            s.profile?.let { AvatarButton(it.displayName, stringResource(Res.string.tab_me), go.profile, Modifier.testTag(TestTags.HOME_PROFILE)) }
        },
        refreshing = s.refreshing && s.records.isNotEmpty(),
        onRefresh = vm::refresh,
    ) {
        if (!s.loading && s.year == null) part(key = "first", top = 8.dp) { FitPrimaryButton(stringResource(Res.string.town_just_run), go.record, Modifier.fillMaxWidth()) }
        if (s.records.isNotEmpty()) part(key = "records", top = 8.dp) {
            SectionTitle(stringResource(Res.string.progress_records), remark = stringResource(Res.string.unit_kilometers_short))
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).testTag(TestTags.PROGRESS_RECORDS), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                s.records.forEach { r -> Stone(r) { go.run(r.activityId) } }
            }
        }
        if (!big) part(key = "ways", top = 24.dp) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FitSecondaryButton(stringResource(Res.string.you_body), go.body, Modifier.weight(1f).testTag(TestTags.OPEN_BODY))
                FitSecondaryButton(stringResource(Res.string.trophies_title), go.trophies, Modifier.weight(1f).testTag(TestTags.OPEN_TROPHIES))
                FitSecondaryButton(stringResource(Res.string.shoes_heading), go.shoes, Modifier.weight(1f).testTag(TestTags.OPEN_SHOES))
            }
        }
        part(key = "more", top = if (big) 24.dp else 14.dp) {
            RowsCard(
                listOfNotNull<@Composable () -> Unit>(
                    if (big) ({ FitRow(stringResource(Res.string.you_body), Modifier.testTag(TestTags.OPEN_BODY), onClick = go.body) }) else null,
                    if (big) ({ FitRow(stringResource(Res.string.trophies_title), Modifier.testTag(TestTags.OPEN_TROPHIES), onClick = go.trophies) }) else null,
                    if (big) ({ FitRow(stringResource(Res.string.shoes_heading), Modifier.testTag(TestTags.OPEN_SHOES), onClick = go.shoes) }) else null,
                    { FitRow(stringResource(Res.string.you_runs), Modifier.testTag(TestTags.OPEN_RUNS), onClick = go.runs) },
                    if (s.ranLastWeek) ({ FitRow(stringResource(Res.string.week_title), Modifier.testTag(TestTags.OPEN_WEEK), onClick = go.week) }) else null,
                    { FitRow(stringResource(Res.string.year_title), Modifier.testTag(TestTags.OPEN_YEAR), onClick = go.year) },
                    { FitRow(stringResource(Res.string.journey_title), Modifier.testTag(TestTags.OPEN_JOURNEY), onClick = go.journey) },
                ),
            )
        }
    }
}

/** Always dusk: dark enough for the runs to shine, and no stars but them. */
private val DUSK = SkyNow(SkyTime(17f, 7f, 16.6f), living = false)
private val FIELD = 216.dp
private val SKYLINE = 46.dp
private val REACH = 28.dp
private val SWIPE = 48.dp

/** The year: its distance in words, a star for each run, and the months as a skyline under them. A swipe goes to another year. */
@Composable
private fun YearTop(s: YouState, onYear: (Int) -> Unit, onGo: (Int) -> Unit, onRun: (String) -> Unit) {
    val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    val letters = 26.dp * scale
    val go by rememberUpdatedState(onGo)
    SkyTop(
        Modifier.testTag(TestTags.YOU_SKY).pointerInput(Unit) {
            var far = 0f
            detectHorizontalDragGestures(onDragStart = { far = 0f }, onDragEnd = { if (abs(far) > SWIPE.toPx()) go(if (far > 0) 1 else -1) }) { _, by -> far += by }
        },
        hills = remember(letters) { SkyHills.behind({ _, _ -> letters.value }, lift = letters.value) },
        room = letters + SKYLINE + FIELD, sky = DUSK,
        ground = {
            Column(Modifier.align(Alignment.BottomCenter).widthIn(max = 720.dp).fillMaxWidth().padding(horizontal = 22.dp)) {
                Stars(s, onRun)
                Skyline(s)
                Months(s, Modifier.height(letters))
            }
        },
    ) {
        if (s.loading) return@SkyTop
        if (s.years.size > 1) Years(s, onYear)
        val year = s.year
        val distance = YearFormat.distance(s.meters, s.units).resolve()
        val title = when {
            year == null -> stringResource(Res.string.you_no_stars)
            s.thisYear -> stringResource(Res.string.you_this_year, distance)
            else -> stringResource(Res.string.you_in_year, distance, "$year")
        }
        Text(title, Modifier.semantics { heading() }, style = headlineFor(title))
        SkyLineText(if (year == null) stringResource(Res.string.you_no_stars_text) else pluralStringResource(Res.plurals.you_stars, s.runs, s.runs))
    }
}

@Composable
private fun Years(s: YouState, onYear: (Int) -> Unit) = Row(Modifier.horizontalScroll(rememberScrollState()).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
    s.years.forEach { y ->
        Text(
            "$y",
            Modifier.selectable(y == s.year, interactionSource = null, indication = null, role = Role.Tab) { onYear(y) }.heightIn(min = 48.dp).wrapContentHeight().testTag(TestTags.yearChoice(y)),
            style = MaterialTheme.typography.titleMedium, color = if (y == s.year) FitColors.White else FitColors.OnSky.copy(alpha = 0.6f),
        )
    }
}

/** Across is the date, down is the time of day, and the furthest runs shine the most. They come out as the year went by. */
@Composable
private fun Stars(s: YouState, onRun: (String) -> Unit) {
    val open by rememberUpdatedState(onRun)
    val on = rememberAppearing()
    // A screen reader has the words above, and every run in "Your runs".
    BoxWithConstraints(Modifier.fillMaxWidth().height(FIELD).clearAndSetSemantics { }) {
        val wide = maxWidth
        if (s.year != null) for (hour in listOf(6, 12, 18)) Text(
            Hours.full(hour), Modifier.absoluteOffset(y = FIELD * (hour / 24f)), style = MaterialTheme.typography.labelSmall, color = FitColors.OnSky.copy(alpha = 0.55f),
        )
        Spacer(
            Modifier.matchParentSize().pointerInput(s.sky) {
                detectTapGestures { p -> s.sky.at(p.x, p.y, size.width.toFloat(), size.height.toFloat(), REACH.toPx())?.let { open(it.id) } }
            }.drawBehind {
                if (s.year != null) for (hour in listOf(6, 12, 18)) (size.height * hour / 24).let { y -> drawLine(FitColors.OnSky, Offset(0f, y), Offset(size.width, y), 1.dp.toPx(), alpha = 0.14f) }
                val gone = on() * 1.15f
                s.sky.stars.forEach { star ->
                    val much = ((gone - star.x) / 0.15f).coerceIn(0f, 1f)
                    if (much == 0f) return@forEach
                    val at = Offset(star.x * size.width, star.y * size.height)
                    val r = (1.5f + 3.5f * star.size).dp.toPx()
                    val color = if (star.month == s.month) TownColors.Yours else TownColors.Lamp
                    drawCircle(color, r * 2.4f, at, alpha = 0.18f * much)
                    drawCircle(color, r, at, alpha = much)
                }
            },
        )
        s.sky.longest?.let { star ->
            Text(
                ActivityFormat.distanceShort(star.meters, s.units).resolve(),
                // Over its star, or under one at the top, and never past the edge.
                Modifier.layout { words, _ ->
                    val w = words.measure(Constraints())
                    layout(0, 0) {
                        val gap = 14.dp.roundToPx()
                        val y = (FIELD.toPx() * star.y).roundToInt()
                        w.place((wide.toPx() * star.x - w.width / 2).roundToInt().coerceIn(0, (wide.roundToPx() - w.width).coerceAtLeast(0)), if (y - gap - w.height >= 0) y - gap - w.height else y + gap)
                    }
                },
                style = MaterialTheme.typography.labelMedium, color = FitColors.White, maxLines = 1, softWrap = false,
            )
        }
    }
}

/** A house for each month, as high as it was far. */
@Composable
private fun Skyline(s: YouState) = Spacer(
    Modifier.fillMaxWidth().height(SKYLINE).drawBehind {
        val slot = size.width / 12
        s.sky.months.forEachIndexed { i, share ->
            if (share <= 0f) return@forEachIndexed
            val high = maxOf(size.height * share, 4.dp.toPx())
            drawRect(if (i == s.month) TownColors.Yours else TownColors.Wall, Offset(slot * i + slot * 0.12f, size.height - high), Size(slot * 0.76f, high))
        }
    },
)

@Composable
private fun Months(s: YouState, modifier: Modifier) = Row(modifier.fillMaxWidth().padding(top = 5.dp).clearAndSetSemantics { }) {
    for (m in Month.entries) Text(
        Dates.shortMonth(m).resolve().take(1).uppercase(), Modifier.weight(1f),
        style = MaterialTheme.typography.labelMedium, color = if (m.ordinal == s.month) FitColors.Accent else FitColors.Muted, textAlign = TextAlign.Center, maxLines = 1, softWrap = false,
    )
}

/** Your fastest over a distance, as a stone by the road with its time under it. */
@Composable
private fun Stone(r: PersonalRecordDto, onClick: () -> Unit) {
    val time = ActivityFormat.duration(r.elapsedS).orEmpty()
    val name = listOf(ActivityFormat.effortLabel(r.type), UiText.Plain(time)).map { it.resolve() }.joinToString()
    Column(
        Modifier.clearAndSetSemantics { contentDescription = name; role = Role.Button; onClick { onClick(); true } }.clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.defaultMinSize(62.dp, 66.dp).background(FitColors.White, RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp, bottomStart = 4.dp, bottomEnd = 4.dp)).padding(horizontal = 9.dp),
            contentAlignment = Alignment.Center,
        ) { Text(number(r.type), style = signType().number.copy(fontSize = 25.sp, lineHeight = 28.sp), color = TownColors.Ink, maxLines = 1, softWrap = false) }
        Text(time, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.titleSmall, maxLines = 1, softWrap = false)
    }
}

/** What stands on the stone: kilometres, as races are named, and the one mile. */
@Composable
private fun number(type: EffortType): String = when (type) {
    EffortType.KM_1 -> "1"
    EffortType.MILE_1 -> "1 ${stringResource(Res.string.unit_miles_short)}"
    EffortType.KM_5 -> "5"
    EffortType.KM_10 -> "10"
    EffortType.HALF_MARATHON -> UiText.Number("21.1").resolve()
    EffortType.MARATHON -> UiText.Number("42.2").resolve()
}
