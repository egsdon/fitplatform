package io.fitplatform.shared.streets

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.contracts.api.streets.SegmentDto
import io.fitplatform.contracts.api.streets.TownPlayDto
import io.fitplatform.contracts.api.streets.TreasureDto
import io.fitplatform.designsystem.FitCard
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitPrimaryButton
import io.fitplatform.designsystem.FitRow
import io.fitplatform.designsystem.FitSecondaryButton
import io.fitplatform.designsystem.FitSheet
import io.fitplatform.designsystem.RowsCard
import io.fitplatform.designsystem.SectionTitle
import io.fitplatform.designsystem.SmallNote
import io.fitplatform.designsystem.part
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.ServerClock
import io.fitplatform.domain.TownPlayRepository
import io.fitplatform.domain.userMessage
import io.fitplatform.shared.activities.ActivityFormat
import io.fitplatform.shared.activities.MapBounds
import io.fitplatform.shared.activities.RouteGeometry
import io.fitplatform.shared.activities.RoutePicture
import io.fitplatform.shared.activities.decodePolyline
import io.fitplatform.shared.record.RunRecorder
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.streets_play
import io.fitplatform.shared.resources.town_segment
import io.fitplatform.shared.resources.town_segment_drop
import io.fitplatform.shared.resources.town_segment_map
import io.fitplatform.shared.resources.town_segment_new
import io.fitplatform.shared.resources.town_segment_place
import io.fitplatform.shared.resources.town_segment_run
import io.fitplatform.shared.resources.town_segments
import io.fitplatform.shared.resources.town_segments_none
import io.fitplatform.shared.resources.town_treasure
import io.fitplatform.shared.resources.town_treasure_by
import io.fitplatform.shared.resources.town_treasure_days
import io.fitplatform.shared.resources.town_treasure_first
import io.fitplatform.shared.resources.town_treasure_found
import io.fitplatform.shared.resources.town_treasure_map
import io.fitplatform.shared.resources.town_treasure_text
import io.fitplatform.shared.resources.town_trophies
import io.fitplatform.shared.safety.Other
import io.fitplatform.shared.safety.SafetySheet
import io.fitplatform.shared.ui.TestTags
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

data class TownPlayState(val play: TownPlayDto? = null, val error: String? = null, /** A segment was handed to the recorder: time to go there. */ val runReady: Boolean = false)

/** The games in town; from the server each time. */
class TownPlayViewModel(private val town: TownPlayRepository, private val recorder: RunRecorder? = null) : ViewModel() {
    private val _state = MutableStateFlow(TownPlayState())
    val state: StateFlow<TownPlayState> = _state.asStateFlow()

    fun refresh() = ask { get() }
    fun drop(s: SegmentDto) = ask { drop(s.id) }

    /** The next recording leads along it. */
    fun run(s: SegmentDto) {
        recorder?.followWay(s.line)
        _state.update { it.copy(runReady = true) }
    }

    fun runSeen() = _state.update { it.copy(runReady = false) }

    private fun ask(call: suspend TownPlayRepository.() -> Outcome<TownPlayDto>) {
        viewModelScope.launch {
            val r = town.call()
            _state.update {
                when (r) {
                    is Outcome.Success -> it.copy(play = r.value, error = null)
                    is Outcome.Failure -> it.copy(error = r.error.userMessage())
                }
            }
        }
    }
}

internal fun LazyListScope.townPlayParts(s: TownPlayState, units: UnitSystem, onJoin: () -> Unit, onOpen: (SegmentDto) -> Unit) {
    val play = s.play ?: return
    if (play.town == null) return
    play.treasure?.let { t -> part(key = "treasure", top = 30.dp) { TreasurePart(t) } }
    part(key = "segments", top = 30.dp) {
        SectionTitle(stringResource(Res.string.town_segments))
        if (play.segments.isEmpty()) SmallNote(stringResource(Res.string.town_segments_none))
        else RowsCard(
            play.segments.map { x ->
                @Composable {
                    val at = x.places.indexOfFirst { it.you }
                    FitRow(
                        x.street ?: stringResource(Res.string.town_segment), remark = ActivityFormat.distanceShort(x.meters.toDouble(), units).resolve(),
                        value = if (at < 0) stringResource(Res.string.town_segment_new) else stringResource(Res.string.town_segment_place, at + 1, x.places.size), onClick = { onOpen(x) },
                    )
                }
            },
            Modifier.testTag(TestTags.SEGMENTS),
        )
        if (!play.sharing) FitSecondaryButton(stringResource(Res.string.streets_play), onJoin, Modifier.fillMaxWidth().padding(top = 12.dp))
        s.error?.let { SmallNote(it, Modifier.padding(top = 10.dp)) }
    }
}

/** The circle this week's spot hides in; once found, the spot. */
@Composable
private fun TreasurePart(t: TreasureDto) {
    val days = remember(t.until) { (t.until - ServerClock.now()).inWholeHours.let { (it + 23) / 24 }.toInt().coerceAtLeast(1) }
    SectionTitle(stringResource(Res.string.town_treasure), remark = pluralStringResource(Res.plurals.town_treasure_days, days, days))
    FitCard(Modifier.fillMaxWidth().testTag(TestTags.TREASURE), padding = PaddingValues(0.dp)) {
        val circle = remember(t.lat, t.lng, t.radiusM) { Circle.around(t.lat, t.lng, t.radiusM.toDouble()) }
        // Some of the town around it, the more the smaller it is.
        val around = remember(circle) { Circle.around(t.lat, t.lng, maxOf(t.radiusM * 1.25, LEAST_AROUND_M))?.let { MapBounds.around(listOf(it)) } }
        RoutePicture(
            circle, Modifier.fillMaxWidth().height(230.dp), bounds = around, padding = PaddingValues(8.dp), lineWidth = 3.dp, startDot = false, creditBottom = 8.dp,
            description = stringResource(Res.string.town_treasure_map),
        )
        Column(Modifier.padding(18.dp)) {
            Text(
                stringResource(if (t.first) Res.string.town_treasure_first else if (t.found) Res.string.town_treasure_found else Res.string.town_treasure_text),
                style = MaterialTheme.typography.titleMedium, color = if (t.found) FitColors.Accent else FitColors.White,
            )
            if (t.finders.isNotEmpty()) Text(stringResource(Res.string.town_treasure_by, t.finders.joinToString()), Modifier.padding(top = 4.dp), color = FitColors.Muted)
            if (t.trophies > 0) Text(pluralStringResource(Res.plurals.town_trophies, t.trophies, t.trophies), Modifier.padding(top = 4.dp), color = FitColors.Muted)
        }
    }
}

/** One segment: where it goes, everyone's best time on it, and the way there. */
@Composable
internal fun SegmentPage(x: SegmentDto, units: UnitSystem, onRun: () -> Unit, onDrop: () -> Unit, onBlocked: () -> Unit, onDismiss: () -> Unit) {
    var other by remember { mutableStateOf<Other?>(null) }
    FitSheet(
        x.street ?: stringResource(Res.string.town_segment), onDismiss, subtitle = ActivityFormat.distanceShort(x.meters.toDouble(), units).resolve(),
        buttons = { sheet -> FitPrimaryButton(stringResource(Res.string.town_segment_run), { sheet.close(onRun) }, Modifier.weight(1f)) },
    ) { sheet ->
        val line = remember(x.line) { RouteGeometry.of(decodePolyline(x.line)) }
        RoutePicture(
            line, Modifier.fillMaxWidth().height(200.dp).clip(MaterialTheme.shapes.large), padding = PaddingValues(28.dp), creditBottom = 8.dp,
            description = stringResource(Res.string.town_segment_map),
        )
        if (x.places.isNotEmpty()) RowsCard(
            x.places.mapIndexed { i, p ->
                @Composable { FitRow("${i + 1}. ${p.name}", value = ActivityFormat.duration(p.seconds.toDouble()), titleColor = if (p.you) FitColors.Accent else FitColors.White, onClick = if (p.you || p.id.isEmpty()) null else ({ other = Other(p.id, p.name) })) }
            },
            Modifier.padding(top = 12.dp),
        )
        if (x.mine) FitSecondaryButton(stringResource(Res.string.town_segment_drop), { sheet.close(onDrop) }, Modifier.fillMaxWidth().padding(top = 12.dp), container = FitColors.Lifted)
    }
    other?.let { SafetySheet(it, onBlocked = { onDismiss(); onBlocked() }, onDismiss = { other = null }) }
}

internal object Circle {
    fun around(lat: Double, lng: Double, radiusM: Double): RouteGeometry? = RouteGeometry.of(
        (0..CORNERS).map { i ->
            val a = 2 * PI * i / CORNERS
            lat + radiusM * cos(a) / METERS_PER_DEGREE to lng + radiusM * sin(a) / (METERS_PER_DEGREE * cos(lat * PI / 180))
        },
    )

    private const val CORNERS = 72
    private const val METERS_PER_DEGREE = 111_195.0
}

private const val LEAST_AROUND_M = 350.0
