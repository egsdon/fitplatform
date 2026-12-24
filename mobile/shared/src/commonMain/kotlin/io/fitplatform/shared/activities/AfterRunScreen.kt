package io.fitplatform.shared.activities

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.fitplatform.contracts.api.streets.TakenStreetDto
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitIcons
import io.fitplatform.designsystem.FitPage
import io.fitplatform.designsystem.FitPrimaryButton
import io.fitplatform.designsystem.FitRow
import io.fitplatform.designsystem.FitSecondaryButton
import io.fitplatform.designsystem.LocalPageTitle
import io.fitplatform.designsystem.RowsCard
import io.fitplatform.designsystem.SignState
import io.fitplatform.designsystem.StatGrid
import io.fitplatform.designsystem.StatValue
import io.fitplatform.designsystem.StreetSign
import io.fitplatform.designsystem.TownColors
import io.fitplatform.designsystem.headlineFor
import io.fitplatform.designsystem.lessMovement
import io.fitplatform.designsystem.part
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.after_add
import io.fitplatform.shared.resources.after_points
import io.fitplatform.shared.resources.after_share
import io.fitplatform.shared.resources.after_whole
import io.fitplatform.shared.resources.area_yours
import io.fitplatform.shared.resources.detail_distance
import io.fitplatform.shared.resources.detail_time
import io.fitplatform.shared.resources.record_done
import io.fitplatform.shared.streets.colorOf
import io.fitplatform.shared.town.DarkTownTop
import io.fitplatform.shared.town.RunOverTown
import io.fitplatform.shared.ui.BackButton
import io.fitplatform.shared.ui.SkyLineText
import io.fitplatform.shared.ui.TestTags
import io.fitplatform.shared.ui.loadingPart
import kotlinx.coroutines.delay
import kotlinx.datetime.TimeZone
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/** Once a run is done: where it went over the town, the sign of the street it took, and its numbers. */
@Composable
internal fun AfterRunScreen(id: String, onDone: () -> Unit, onOpenRun: () -> Unit, onEdit: () -> Unit) {
    val vm = koinViewModel<AfterRunViewModel>(key = "after-$id") { parametersOf(id) }
    val s by vm.state.collectAsStateWithLifecycle()
    val run = s.run
    val route = rememberRoute(run?.polyline)
    var sharing by rememberSaveable { mutableStateOf(false) }
    FitPage(
        picture = true,
        top = {
            val words: @Composable ColumnScope.() -> Unit = {
                if (run != null) {
                    val title = s.title().resolve()
                    val page = LocalPageTitle.current
                    LaunchedEffect(title) { page?.value = title }
                    Text(title, Modifier.testTag(TestTags.SCREEN_TITLE).semantics { heading() }, style = headlineFor(title))
                    // The sun and the moon stand to the right of it.
                    s.line()?.let { Box(Modifier.fillMaxWidth(0.72f)) { SkyLineText(it.resolve()) } }
                    s.sign?.let { street -> NewSign(street, s.shape?.others?.firstOrNull { it.name == street.from }?.slot) }
                }
            }
            if (route != null) RunOverTown(s.shape, route, settled = s.asked, words) else DarkTownTop(looking = false, words)
        },
        bar = { BackButton(onDone) },
    ) {
        if (run == null) {
            loadingPart()
            return@FitPage
        }
        part(key = "numbers") {
            val size = ActivityFormat.size(run, s.units)?.let { StatValue(it.resolve(), stringResource(if ((run.distanceM ?: 0.0) > 0) Res.string.detail_distance else Res.string.detail_time)) }
            val points = s.points.takeIf { it > 0 }?.let { StatValue("+$it", stringResource(Res.string.after_points), color = FitColors.Accent) }
            StatGrid(
                (listOfNotNull(size) + mainStats(run, s.units).take(2) + listOfNotNull(points)), Modifier.testTag(TestTags.AFTER_RUN),
                // Four next to each other only while they fit.
                columns = if (LocalDensity.current.fontScale > 1.2f) 2 else 4, style = MaterialTheme.typography.titleLarge,
            )
        }
        part(key = "share", top = 18.dp) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                FitPrimaryButton(stringResource(Res.string.after_share), { sharing = true }, Modifier.weight(1.6f).testTag(TestTags.SHARE_RUN))
                FitSecondaryButton(stringResource(Res.string.record_done), onDone, Modifier.weight(1f).testTag(TestTags.AFTER_DONE))
            }
        }
        if (s.more.isNotEmpty() || s.won.streets != null || s.won.areas.isNotEmpty()) part(key = "won", top = 18.dp) { WonRows(s.won, s.more, run, s.units) }
        part(key = "more", top = 18.dp) {
            RowsCard(
                listOf(
                    { FitRow(stringResource(Res.string.after_add), Modifier.testTag(TestTags.AFTER_ADD), icon = FitIcons.Edit, onClick = onEdit) },
                    { FitRow(stringResource(Res.string.after_whole), Modifier.testTag(TestTags.AFTER_WHOLE), icon = FitIcons.Activity, onClick = onOpenRun) },
                ),
            )
        }
    }
    if (sharing && run != null) ShareRunDialog(run, route, s.units, remember { TimeZone.currentSystemDefault() }) { sharing = false }
}

/** The street's new sign on its pole, swinging in; whoever had it sees theirs drop. */
@Composable
private fun NewSign(street: TakenStreetDto, slot: Int?) {
    Box(Modifier.fillMaxWidth().padding(top = 26.dp, bottom = 12.dp), contentAlignment = Alignment.TopCenter) {
        val from = street.from
        if (from != null) {
            val fallen = remember(street.name) { Animatable(0f) }
            LaunchedEffect(street.name) {
                if (lessMovement()) return@LaunchedEffect fallen.snapTo(1f)
                delay(LOOK_MS)
                fallen.animateTo(1f, tween(FALL_MS, easing = FastOutLinearInEasing))
            }
            StreetSign(
                street.name, SignState.Theirs(slot?.let(::colorOf) ?: TownColors.Others[0]), why = from,
                modifier = Modifier.offset(x = 14.dp, y = 58.dp).clearAndSetSemantics { }.graphicsLayer {
                    val p = fallen.value
                    rotationZ = -12f - 40 * p
                    translationY = 240.dp.toPx() * p
                    alpha = 1 - p * p
                },
            )
        }
        Column(
            Modifier.drawBehind {
                // The pole goes down to the town, behind the sign.
                drawLine(FitColors.White, Offset(size.width / 2, size.height / 2), Offset(size.width / 2, size.height + 74.dp.toPx()), 5.dp.toPx(), StrokeCap.Round)
            },
        ) {
            StreetSign(street.name, SignState.Yours, Modifier.scale(1.3f).testTag(TestTags.AFTER_SIGN), why = stringResource(Res.string.area_yours), new = true)
        }
    }
}

/** The old sign is seen first. */
private const val LOOK_MS = 650L
private const val FALL_MS = 700
