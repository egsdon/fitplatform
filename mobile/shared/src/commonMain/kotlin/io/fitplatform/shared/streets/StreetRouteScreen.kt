package io.fitplatform.shared.streets

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.fitplatform.designsystem.FitChip
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitIcons
import io.fitplatform.designsystem.FitPage
import io.fitplatform.designsystem.FitPrimaryButton
import io.fitplatform.designsystem.FitSecondaryButton
import io.fitplatform.designsystem.PanelOverlap
import io.fitplatform.designsystem.RollingText
import io.fitplatform.designsystem.RoundButton
import io.fitplatform.designsystem.SmallNote
import io.fitplatform.designsystem.StatValue
import io.fitplatform.designsystem.TopPill
import io.fitplatform.designsystem.pageTopPadding
import io.fitplatform.designsystem.part
import io.fitplatform.shared.activities.ActivityFormat
import io.fitplatform.shared.activities.FullScreenRouteMap
import io.fitplatform.shared.activities.RoutePicture
import io.fitplatform.shared.activities.decodePolyline
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.map_open_full_screen
import io.fitplatform.shared.resources.street_route_all_new
import io.fitplatform.shared.resources.street_route_another
import io.fitplatform.shared.resources.street_route_check
import io.fitplatform.shared.resources.street_route_failed
import io.fitplatform.shared.resources.street_route_file
import io.fitplatform.shared.resources.street_route_long
import io.fitplatform.shared.resources.street_route_map
import io.fitplatform.shared.resources.street_route_new
import io.fitplatform.shared.resources.street_route_no_way
import io.fitplatform.shared.resources.street_route_none
import io.fitplatform.shared.resources.street_route_run
import io.fitplatform.shared.resources.street_route_send
import io.fitplatform.shared.resources.street_route_title
import io.fitplatform.shared.resources.street_route_win
import io.fitplatform.shared.resources.territory_way
import io.fitplatform.shared.ui.BackButton
import io.fitplatform.shared.ui.SkyTop
import io.fitplatform.shared.ui.TestTags
import io.fitplatform.shared.ui.heroHeight
import io.fitplatform.shared.ui.loadingPart
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/** A loop through new streets: how long, where it goes, and off along it, with the phone or a watch. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StreetRouteScreen(onBack: () -> Unit, onRun: () -> Unit, /** The part of the territory it goes to; null for new streets anywhere. */ area: String? = null) {
    val vm = koinViewModel<StreetRouteViewModel> { parametersOf(area) }
    val s by vm.state.collectAsStateWithLifecycle()
    var fullScreen by rememberSaveable { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var sharing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val sharer = rememberGpxSharer()
    val now = s.now
    val title = stringResource(if (area == null) Res.string.street_route_title else Res.string.territory_way)
    val route = s.route
    val distance = now?.let { ActivityFormat.distanceShort(it.meters.toDouble(), s.units).resolve() }
    val fileName = stringResource(Res.string.street_route_file, distance.orEmpty())
    FitPage(
        top = {
            if (route == null) SkyTop(room = 120.dp)
            else Box {
                key(route) {
                    RoutePicture(
                        route, Modifier.fillMaxWidth().height(heroHeight(0.52f)).testTag(TestTags.STREET_ROUTE_MAP), lineWidth = 4.dp,
                        padding = PaddingValues(start = 28.dp, end = 28.dp, top = pageTopPadding(), bottom = PanelOverlap + 30.dp),
                        creditBottom = PanelOverlap + 6.dp, onTap = { fullScreen = true }, description = stringResource(Res.string.street_route_map),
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
            TopPill(title)
        },
        handle = route != null, sky = route == null, picture = route != null,
    ) {
        if (area == null) part(key = "lengths") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                s.lengths.forEach { l -> FitChip(ActivityFormat.distanceUnit(l, s.units).resolve(), l == s.length, { vm.pick(l) }) }
            }
        }
        when {
            s.busy -> loadingPart()
            s.error != null -> part(key = "error", top = 22.dp) { SmallNote(s.error.orEmpty()) }
            now == null -> part(key = "none", top = 22.dp) { SmallNote(stringResource(if (area == null) Res.string.street_route_none else Res.string.street_route_no_way)) }
            else -> part(key = "route", top = 22.dp) {
                Column(Modifier.testTag(TestTags.STREET_ROUTE).semantics(mergeDescendants = true) { heading() }) {
                    RollingText(distance.orEmpty(), style = MaterialTheme.typography.displayMedium)
                    Text(
                        if (area != null) stringResource(Res.string.street_route_win, ActivityFormat.distanceShort(now.newM.toDouble(), s.units).resolve())
                        else if (now.newM >= now.meters * 0.98) stringResource(Res.string.street_route_all_new) else stringResource(Res.string.street_route_new, ActivityFormat.distanceShort(now.newM.toDouble(), s.units).resolve()),
                        style = MaterialTheme.typography.bodyLarge, color = FitColors.Muted,
                    )
                }
                FitPrimaryButton(stringResource(Res.string.street_route_run), { vm.run(); onRun() }, Modifier.fillMaxWidth().padding(top = 18.dp).testTag(TestTags.STREET_ROUTE_RUN))
                FitSecondaryButton(
                    stringResource(Res.string.street_route_send),
                    {
                        sharing = true
                        scope.launch {
                            failed = !sharer.share(fileName, Gpx.of(fileName, decodePolyline(now.line)))
                            sharing = false
                        }
                    },
                    Modifier.fillMaxWidth().padding(top = 10.dp).testTag(TestTags.STREET_ROUTE_SEND), loading = sharing,
                )
                if (s.routes.size > 1) FitSecondaryButton(stringResource(Res.string.street_route_another), vm::another, Modifier.fillMaxWidth().padding(top = 10.dp).testTag(TestTags.STREET_ROUTE_ANOTHER))
                SmallNote(stringResource(if (failed) Res.string.street_route_failed else Res.string.street_route_check), Modifier.padding(top = 12.dp))
            }
        }
    }
    if (fullScreen && route != null) {
        FullScreenRouteMap(
            route = route, marks = emptyList(), cursor = null, title = title,
            stats = listOf(StatValue(distance.orEmpty(), stringResource(Res.string.street_route_long))), onClose = { fullScreen = false },
        )
    }
}
