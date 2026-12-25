package io.fitplatform.shared.progress

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.fitplatform.contracts.api.activity.PersonalRecordDto
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitIcons
import io.fitplatform.designsystem.FitMotion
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
import io.fitplatform.designsystem.signPlate
import io.fitplatform.designsystem.signType
import io.fitplatform.shared.Dates
import io.fitplatform.shared.activities.ActivityFormat
import io.fitplatform.shared.plus.PlusBook
import io.fitplatform.shared.plus.PlusPill
import io.fitplatform.shared.profile.AvatarButton
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.progress_records
import io.fitplatform.shared.resources.settings_title
import io.fitplatform.shared.resources.shoes_heading
import io.fitplatform.shared.resources.tab_me
import io.fitplatform.shared.resources.tab_you
import io.fitplatform.shared.resources.town_just_run
import io.fitplatform.shared.resources.trophies_title
import io.fitplatform.shared.resources.week_title
import io.fitplatform.shared.resources.year_title
import io.fitplatform.shared.resources.you_body
import io.fitplatform.shared.resources.you_constellation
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
    val year: () -> Unit, val profile: () -> Unit, val settings: () -> Unit, val record: () -> Unit,
)

/** The You tab: the year as a sky with a star for every run, your fastest on a sign, and the ways to the rest about you. */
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
        top = { YearTop(s, plus?.active == true, vm::choose, vm::go, vm::chooseMonth, go.run) },
        bar = {
            PageTitle(stringResource(Res.string.tab_you))
            if (plus?.active == false) PlusPill(plusBook::open)
            RoundButton(FitIcons.Settings, stringResource(Res.string.settings_title), go.settings, Modifier.testTag(TestTags.OPEN_SETTINGS))
            s.profile?.let { AvatarButton(it.displayName, stringResource(Res.string.tab_me), go.profile, Modifier.testTag(TestTags.HOME_PROFILE), plus = plus?.active == true) }
        },
        refreshing = s.refreshing && s.records.isNotEmpty(),
        onRefresh = vm::refresh,
    ) {
        if (!s.loading && s.year == null) part(key = "first", top = 8.dp) { FitPrimaryButton(stringResource(Res.string.town_just_run), go.record, Modifier.fillMaxWidth()) }
        if (s.records.isNotEmpty()) part(key = "records", top = 8.dp) {
            SectionTitle(stringResource(Res.string.progress_records))
            RecordsSign(s.records, go.run)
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
                ),
            )
        }
    }
}

/** Always dusk: dark enough for the runs to shine, and no stars but them. */
private val DUSK = SkyNow(SkyTime(17f, 7f, 16.6f), living = false)
private val FIELD = 152.dp
private val UNDER = 10.dp
private val SKYLINE = 46.dp
private val REACH = 28.dp
private val SWIPE = 48.dp

/** The year: its distance in words, a star for each run, and the months as a skyline under them. A swipe goes to another year. With [plus] the stars make a figure. */
@Composable
private fun YearTop(s: YouState, plus: Boolean, onYear: (Int) -> Unit, onGo: (Int) -> Unit, onMonth: (Int) -> Unit, onRun: (String) -> Unit) {
    val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    val label = 32.dp * scale
    // Room over the highest star for its distance.
    val over = 28.dp * scale
    val go by rememberUpdatedState(onGo)
    SkyTop(
        Modifier.testTag(TestTags.YOU_SKY).pointerInput(Unit) {
            var far = 0f
            detectHorizontalDragGestures(onDragStart = { far = 0f }, onDragEnd = { if (abs(far) > SWIPE.toPx()) go(if (far > 0) 1 else -1) }) { _, by -> far += by }
        },
        hills = remember(label) { SkyHills.behind({ _, _ -> label.value }, lift = label.value) },
        room = label + SKYLINE + UNDER + FIELD + over, sky = DUSK,
        ground = {
            Column(Modifier.align(Alignment.BottomCenter).widthIn(max = 720.dp).fillMaxWidth().padding(horizontal = 22.dp)) {
                Stars(s, if (plus) s.sky.constellation else emptyList(), over, onRun)
                Skyline(s, label, onMonth)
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
        SkyLineText(if (year == null) stringResource(Res.string.you_no_stars_text) else pluralStringResource(if (plus && s.sky.constellation.isNotEmpty()) Res.plurals.you_constellation else Res.plurals.you_stars, s.runs, s.runs))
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

/** Across is the date, and the further a run, the higher and brighter it is. They come out as the year went by, and a line of gold joins those of the [figure] on its way. */
@Composable
private fun Stars(s: YouState, figure: List<RunStar>, over: Dp, onRun: (String) -> Unit) {
    val open by rememberUpdatedState(onRun)
    val on = rememberAppearing()
    // A screen reader has the words above, and every run in "Your runs".
    BoxWithConstraints(Modifier.fillMaxWidth().height(over + FIELD + UNDER).clearAndSetSemantics { }) {
        val wide = maxWidth
        Spacer(
            Modifier.matchParentSize().pointerInput(s.sky, over) {
                detectTapGestures { p -> s.sky.at(p.x, p.y - over.toPx(), size.width.toFloat(), FIELD.toPx(), REACH.toPx())?.let { open(it.id) } }
            }.drawBehind {
                val gone = on() * 1.15f
                fun place(star: RunStar) = Offset(star.x * size.width, (over + FIELD * star.y).toPx())
                fun radius(star: RunStar) = (1.2f + 2.8f * star.size).dp.toPx()
                figure.zipWithNext { a, b ->
                    val much = ((gone - a.x) / (b.x - a.x).coerceAtLeast(0.01f)).coerceIn(0f, 1f)
                    val from = place(a)
                    val way = place(b) - from
                    // From the edge of one star to the edge of the next.
                    val begin = radius(a) + 4.dp.toPx()
                    val long = way.getDistance() - begin - radius(b) - 4.dp.toPx()
                    if (much > 0f && long > 0f) drawLine(FitColors.Done, from + way / way.getDistance() * begin, from + way / way.getDistance() * (begin + long * much), 1.4.dp.toPx(), StrokeCap.Round, alpha = 0.75f)
                }
                s.sky.stars.forEach { star ->
                    val much = ((gone - star.x) / 0.15f).coerceIn(0f, 1f)
                    if (much == 0f) return@forEach
                    val at = place(star)
                    val r = radius(star)
                    val color = if (star.month == s.month) TownColors.Yours else TownColors.Lamp
                    drawCircle(color, r * 2.4f, at, alpha = 0.18f * much)
                    drawCircle(color, r, at, alpha = much)
                }
                figure.forEach { star ->
                    val much = ((gone - star.x) / 0.15f).coerceIn(0f, 1f)
                    val at = place(star)
                    val ray = (radius(star) + 5.dp.toPx()) * much
                    drawLine(FitColors.White, at - Offset(ray, 0f), at + Offset(ray, 0f), 1.dp.toPx(), StrokeCap.Round, alpha = 0.9f * much)
                    drawLine(FitColors.White, at - Offset(0f, ray), at + Offset(0f, ray), 1.dp.toPx(), StrokeCap.Round, alpha = 0.9f * much)
                }
            },
        )
        s.sky.longest?.let { star ->
            Text(
                ActivityFormat.distanceShort(star.meters, s.units).resolve(),
                // Over its star and never past the edge.
                Modifier.layout { words, _ ->
                    val w = words.measure(Constraints())
                    layout(0, 0) {
                        w.place((wide.toPx() * star.x - w.width / 2).roundToInt().coerceIn(0, (wide.roundToPx() - w.width).coerceAtLeast(0)), (over - 9.dp).roundToPx() - w.height)
                    }
                },
                style = MaterialTheme.typography.labelMedium, color = FitColors.White, maxLines = 1, softWrap = false,
            )
        }
    }
}

/** A house for each month, as high as it was far, and the chosen one's name and distance under it. */
@Composable
private fun Skyline(s: YouState, label: Dp, onMonth: (Int) -> Unit) {
    val month = s.month
    val words = month?.let { listOf(Dates.month(Month.entries[it]), YearFormat.distance(s.sky.months[it], s.units)).map { w -> w.resolve() }.joinToString() }.orEmpty()
    val at by animateFloatAsState(((month ?: 0) + 0.5f) / 12, tween(240, easing = FitMotion.Ease))
    val pick by rememberUpdatedState(onMonth)
    Box(
        Modifier.fillMaxWidth().height(SKYLINE + label).pointerInput(s.sky) { detectTapGestures { p -> s.sky.monthAt(p.x, size.width.toFloat())?.let(pick) } }
            // One slider for a screen reader: twelve narrow houses are hard to find one by one.
            .clearAndSetSemantics {
                if (month == null) return@clearAndSetSemantics
                contentDescription = words
                progressBarRangeInfo = ProgressBarRangeInfo(month.toFloat(), 0f..11f, 10)
                setProgress { to -> s.sky.monthTowards(month, to.roundToInt())?.let(pick) != null }
            }
            .drawBehind {
                val slot = size.width / 12
                val ground = SKYLINE.toPx()
                for (i in 0..11) {
                    val share = s.sky.high(i)
                    if (share <= 0f) continue
                    val high = maxOf(ground * share, 4.dp.toPx())
                    drawRect(if (i == month) TownColors.Yours else TownColors.Wall, Offset(slot * i + slot * 0.12f, ground - high), Size(slot * 0.76f, high))
                }
            },
    ) {
        if (month != null) Text(
            words,
            Modifier.layout { text, room ->
                val w = text.measure(Constraints(maxWidth = room.maxWidth))
                layout(room.maxWidth, room.maxHeight) { w.place((room.maxWidth * at - w.width / 2).roundToInt().coerceIn(0, room.maxWidth - w.width), SKYLINE.roundToPx() + 6.dp.roundToPx()) }
            },
            style = MaterialTheme.typography.labelLarge, color = FitColors.Accent, maxLines = 1, softWrap = false,
        )
    }
}

/** Your fastest times, as a sign by the road names its towns: a distance and what it took. */
@Composable
private fun RecordsSign(records: List<PersonalRecordDto>, onRun: (String) -> Unit) {
    val type = signType()
    Column(Modifier.fillMaxWidth().testTag(TestTags.PROGRESS_RECORDS).signPlate(TownColors.Wall, FitColors.White).padding(horizontal = 6.dp, vertical = 10.dp)) {
        records.forEach { r ->
            Row(
                Modifier.fillMaxWidth().clickable(role = Role.Button) { onRun(r.activityId) }.heightIn(min = 48.dp).padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(ActivityFormat.effortLabel(r.type).resolve(), Modifier.weight(1f), style = type.name.copy(fontSize = 21.sp, lineHeight = 24.sp), color = FitColors.White)
                Text(ActivityFormat.duration(r.elapsedS).orEmpty(), style = type.number.copy(fontSize = 27.sp, lineHeight = 30.sp), color = FitColors.White, maxLines = 1, softWrap = false)
            }
        }
    }
}
