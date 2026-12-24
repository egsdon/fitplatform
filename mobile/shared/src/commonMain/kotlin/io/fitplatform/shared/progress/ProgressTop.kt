package io.fitplatform.shared.progress

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.fitplatform.contracts.api.profile.Sex
import io.fitplatform.contracts.api.progress.ProgressDto
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.HoldForMore
import io.fitplatform.designsystem.RollingText
import io.fitplatform.designsystem.SkyDot
import io.fitplatform.designsystem.SkyHills
import io.fitplatform.designsystem.SkyLine
import io.fitplatform.designsystem.smoothThrough
import io.fitplatform.shared.activities.ActivityFormat
import io.fitplatform.shared.rank.color
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.board_month
import io.fitplatform.shared.resources.progress_measure_distance
import io.fitplatform.shared.resources.progress_month
import io.fitplatform.shared.resources.progress_month_less
import io.fitplatform.shared.resources.progress_month_more
import io.fitplatform.shared.resources.progress_month_same
import io.fitplatform.shared.resources.progress_points
import io.fitplatform.shared.resources.progress_vo2max
import io.fitplatform.shared.resources.progress_vo2max_description
import io.fitplatform.shared.resources.progress_hills
import io.fitplatform.shared.resources.progress_vo2max_no_decimals
import io.fitplatform.shared.resources.progress_vo2max_value
import io.fitplatform.shared.resources.progress_week_of
import io.fitplatform.shared.resources.vo2max_add_you
import io.fitplatform.shared.ui.SkyLineText
import io.fitplatform.shared.ui.SkyTop
import io.fitplatform.shared.ui.TestTags
import io.fitplatform.shared.ui.heroHeight
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.stringResource

/** What the top of Progress can show. */
enum class TopView { POINTS, DISTANCE, VO2MAX }

/** Those there is something to show of. VO2max only where a watch measured it. */
internal fun topViews(s: ProgressState): List<TopView> {
    val p = s.progress ?: return emptyList()
    return listOfNotNull(
        TopView.POINTS.takeIf { s.rank != null && s.rank.weeks.any { it.points > 0 } },
        TopView.DISTANCE.takeIf { s.month != null && p.weeks.any { it.meters > 0 } },
        TopView.VO2MAX.takeIf { p.garminVo2max != null },
    )
}

/**
 * Points, distance or VO2max: large, and what it was over the weeks as the mountain behind the page. A swipe shows the
 * next one; a finger held on the mountain shows that week.
 */
@Composable
internal fun ProgressTop(s: ProgressState) {
    val height = heroHeight(0.42f)
    val views = topViews(s)
    val p = s.progress
    var chosen by rememberSaveable { mutableStateOf<TopView?>(null) }
    val shown = chosen?.takeIf { it in views } ?: views.firstOrNull()
    if (p == null || shown == null) {
        SkyTop(hills = SkyHills.plain(), room = 148.dp, height = height)
        return
    }
    val all by rememberUpdatedState(views)
    val now by rememberUpdatedState(shown)
    Box(
        Modifier.testTag(TestTags.PROGRESS_TOP).pointerInput(Unit) {
            var far = 0f
            detectHorizontalDragGestures(
                onDragStart = { far = 0f },
                onDragEnd = { if (abs(far) > SWIPE.toPx()) all.getOrNull(all.indexOf(now) + if (far < 0) 1 else -1)?.let { chosen = it } },
            ) { _, by -> far += by }
        },
    ) {
        Crossfade(shown) { view ->
            val tabs: @Composable () -> Unit = { if (views.size > 1) Tabs(views, view) { chosen = it } }
            when (view) {
                TopView.POINTS -> Points(s, height, tabs)
                TopView.DISTANCE -> Distance(s, p, height, tabs)
                TopView.VO2MAX -> Fitness(s, p, height, tabs)
            }
        }
    }
}

@Composable
private fun Tabs(views: List<TopView>, shown: TopView, onPick: (TopView) -> Unit) = Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
    views.forEach { v ->
        Text(
            stringResource(when (v) { TopView.POINTS -> Res.string.progress_points; TopView.DISTANCE -> Res.string.progress_measure_distance; TopView.VO2MAX -> Res.string.progress_vo2max }),
            Modifier.selectable(v == shown, interactionSource = null, indication = null, role = Role.Tab) { onPick(v) }.heightIn(min = 48.dp).wrapContentHeight().testTag(TestTags.PROGRESS_TOP + "-" + v.name),
            style = MaterialTheme.typography.titleMedium, color = if (v == shown) FitColors.White else FitColors.OnSky.copy(alpha = 0.6f),
        )
    }
}

@Composable
private fun Points(s: ProgressState, height: Dp, tabs: @Composable () -> Unit) {
    val r = s.rank ?: return
    val color = r.rank?.tier?.color() ?: FitColors.Accent
    val description = if (r.weeks.isEmpty()) "" else stringResource(Res.string.progress_hills, stringResource(Res.string.progress_points), RecoveryFormat.grouped(r.weeks.first().points), RecoveryFormat.grouped(r.weeks.last().points))
    Mountain(r.weeks.map { it.points.toDouble() }, color, POINTS_SPAN, height, description) { at ->
        val then = at?.let(r.weeks::getOrNull)
        tabs()
        RollingText(RecoveryFormat.grouped(then?.points ?: r.points), style = MaterialTheme.typography.displayLarge)
        SkyLineText(if (then != null) ProgressFormat.shortDate(then.on).resolve() else stringResource(Res.string.board_month))
    }
}

@Composable
private fun Distance(s: ProgressState, p: ProgressDto, height: Dp, tabs: @Composable () -> Unit) {
    val month = s.month ?: return
    val description = if (p.weeks.isEmpty()) "" else stringResource(Res.string.progress_hills, stringResource(Res.string.progress_measure_distance), ActivityFormat.distanceShort(p.weeks.first().meters, s.units).resolve(), ActivityFormat.distanceShort(p.weeks.last().meters, s.units).resolve())
    Mountain(p.weeks.map { it.meters / 1000 }, FitColors.Accent, DISTANCE_SPAN, height, description) { at ->
        val then = at?.let(p.weeks::getOrNull)
        tabs()
        RollingText(ActivityFormat.distanceUnit(ActivityFormat.distanceNumber(then?.meters ?: month.meters, s.units), s.units).resolve(), style = MaterialTheme.typography.displayLarge)
        val more = month.meters - month.before
        SkyLineText(
            when {
                then != null -> weekOf(then.startsOn)
                month.before <= 0 -> stringResource(Res.string.progress_month)
                abs(more) < 100 -> stringResource(Res.string.progress_month_same)
                else -> stringResource(if (more > 0) Res.string.progress_month_more else Res.string.progress_month_less, ActivityFormat.distanceUnit(ActivityFormat.distanceNumber(abs(more), s.units), s.units).resolve())
            },
        )
    }
}

@Composable
private fun weekOf(monday: LocalDate) = stringResource(Res.string.progress_week_of, ProgressFormat.shortDate(monday).resolve())

/** The watch's own VO2max, with its level. */
@Composable
private fun Fitness(s: ProgressState, p: ProgressDto, height: Dp, tabs: @Composable () -> Unit) {
    val me = s.profile
    val now = p.garminVo2max ?: return
    val points = now.weeks
    val whole = now.value
    val level = remember(p, me) { Vo2maxLevel.of(p, me) }
    val color = level?.color ?: FitColors.Accent
    val description = if (points.size > 1) {
        stringResource(Res.string.progress_vo2max_description, ProgressFormat.asSentText(points.first().vo2max).resolve(), ProgressFormat.asSentText(points.last().vo2max).resolve())
    } else ""
    val precise = now.precise?.let { ProgressFormat.preciseText(it).resolve() }
    Mountain(points.map { it.vo2max }, color, VO2MAX_SPAN, height, description) { at ->
        val then = at?.let(points::getOrNull)
        tabs()
        HoldForMore(
            more = precise ?: stringResource(Res.string.progress_vo2max_no_decimals),
            description = stringResource(Res.string.progress_vo2max_value, precise ?: "$whole"),
            modifier = Modifier.testTag(TestTags.PROGRESS_VO2MAX),
        ) { RollingText(then?.let { ProgressFormat.asSentText(it.vo2max).resolve() } ?: "$whole", style = MaterialTheme.typography.displayLarge) }
        if (then != null) Text(weekOf(then.weekOf), style = MaterialTheme.typography.titleLarge)
        else if (level != null) Text(stringResource(level.title), style = MaterialTheme.typography.titleLarge)
        else if (me != null && (me.birthDate == null || me.sex == Sex.UNSPECIFIED)) SkyLineText(stringResource(Res.string.vo2max_add_you))
        val shown = then?.let { Vo2maxLevel.of(p, me, earlier = it.vo2max) } ?: level
        if (shown != null) LevelBar(shown, Modifier.padding(top = 8.dp).width(168.dp))
    }
}

/** [values], one a week, as the hills behind [words], which are told the week a finger is held on. */
@Composable
private fun Mountain(values: List<Double>, color: Color, span: Double, height: Dp, description: String, words: @Composable ColumnScope.(Int?) -> Unit) {
    val hills = remember(values, color) { mountain(values, color, span) }
    var picked by remember(values) { mutableStateOf<Int?>(null) }
    val at = MOUNTAIN_END * (picked?.let { it / values.lastIndex.toFloat() } ?: 1f)
    SkyTop(
        hills = hills ?: SkyHills.plain(), room = 178.dp, height = height,
        lines = if (hills != null) listOf(SkyLine(color, to = at, onMid = true)) else emptyList(),
        dots = if (hills != null) listOf(SkyDot(at, 8.dp, color, onMid = true)) else emptyList(),
        ground = {
            if (hills != null) Box(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(170.dp).testTag(TestTags.PROGRESS_FITNESS)
                    .semantics { contentDescription = description }
                    .pointerInput(values) {
                        fun week(x: Float) = weekAt(x / size.width, values.size)
                        detectDragGesturesAfterLongPress(onDragStart = { picked = week(it.x) }, onDragEnd = { picked = null }, onDragCancel = { picked = null }) { change, _ -> picked = week(change.position.x) }
                    }
                    .pointerInput(values) {
                        detectTapGestures(onPress = {
                            // A finger that only passes, to scroll the page or to swipe, shows nothing.
                            delay(PRESS_MS)
                            picked = weekAt(it.x / size.width, values.size)
                            if (tryAwaitRelease()) picked = null
                        })
                    },
            )
        },
    ) { words(picked) }
}

/** The mountain stops a little short of the edge, so its last point shows whole. */
private const val MOUNTAIN_END = 0.96f

/** How long a finger rests on the mountain before it shows a week. */
private const val PRESS_MS = 120L
private val SWIPE = 48.dp

/** The least a mountain's height stands for: a change smaller than this is a slope, not a cliff. */
internal const val VO2MAX_SPAN = 4.0
private const val POINTS_SPAN = 60.0
private const val DISTANCE_SPAN = 10.0

/** The week under a finger, [x] of the way across the page. */
internal fun weekAt(x: Float, weeks: Int): Int = (x / MOUNTAIN_END * (weeks - 1)).roundToInt().coerceIn(0, weeks - 1)

/** The weeks' values as the middle row of hills. */
internal fun mountain(values: List<Double>, color: Color, least: Double): SkyHills? {
    if (values.size < 2) return null
    val low = values.min()
    val span = maxOf(values.max() - low, least)
    val heights = values.map { (62 + (it - low) / span * 84).toFloat() }
    return SkyHills.plain().copy(
        far = { x, _ -> 120 + 22 * sin(x / 62 + 0.4f) + 8 * sin(x / 21) },
        mid = { x, w -> smoothThrough(heights, x / w / MOUNTAIN_END) },
        pines = false, midColor = color, horizon = 84.dp, sunHeight = 66.dp, sunRadius = 23.dp, margin = 70.dp,
    )
}
