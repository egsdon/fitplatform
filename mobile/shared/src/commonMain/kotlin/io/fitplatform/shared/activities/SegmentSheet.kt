package io.fitplatform.shared.activities

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.contracts.api.streets.SegmentDto
import io.fitplatform.contracts.units.Units
import io.fitplatform.designsystem.FitPrimaryButton
import io.fitplatform.designsystem.FitSheet
import io.fitplatform.designsystem.FitWheels
import io.fitplatform.designsystem.SmallNote
import io.fitplatform.designsystem.WheelColumn
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.segment_from
import io.fitplatform.shared.resources.segment_length
import io.fitplatform.shared.resources.segment_pick
import io.fitplatform.shared.resources.segment_pick_text
import io.fitplatform.shared.resources.unit_km_short
import io.fitplatform.shared.resources.unit_miles_short
import io.fitplatform.shared.ui.TestTags
import kotlin.math.ceil
import kotlin.math.roundToInt
import org.jetbrains.compose.resources.stringResource

/** Where a segment can begin on a run and how long it can be, in tenths of the reader's kilometre or mile. */
internal class Stretches(private val charts: ChartData, units: UnitSystem) {
    val tenth = (if (units == UnitSystem.IMPERIAL) Units.METERS_PER_MILE else Units.METERS_PER_KM) / 10
    private val far = charts.distance?.lastOrNull { it != null } ?: 0.0

    /** A little over the least: along the road it may measure shorter than on the watch. */
    val shortest = ceil((SegmentDto.MIN_M + SPARE_M) / tenth).toInt()
    val lengths: List<Int> = (shortest..((SegmentDto.MAX_M - SPARE_M) / tenth).toInt()).filter { it * tenth <= far }

    /** With room for the shortest after it. */
    val starts: List<Int> = (0..((far / tenth).toInt() - shortest)).toList()

    /** The samples from [start] on for [length]; it ends where the run does. */
    fun samples(start: Int, length: Int): IntRange {
        val d = charts.distance.orEmpty()
        val from = d.indexOfFirst { it != null && it >= start * tenth }.coerceAtLeast(0)
        val to = d.indexOfFirst { it != null && it >= (start + length) * tenth }.let { if (it < 0) d.lastIndex else it }
        return from..to
    }

    fun seconds(range: IntRange): Pair<Int, Int> = (charts.time[range.first] ?: 0.0).toInt() to ceil(charts.time[range.last] ?: 0.0).roundToInt()

    private companion object {
        const val SPARE_M = 40
    }
}

/** Picks a stretch of this run for everyone in town: where it begins and how long it is, on the map as the wheels turn. */
@Composable
internal fun SegmentSheet(charts: ChartData, units: UnitSystem, s: SegmentState, onMake: (Int, Int) -> Unit, onMade: () -> Unit, onDismiss: () -> Unit) {
    val all = remember(charts, units) { Stretches(charts, units) }
    var start by rememberSaveable { mutableStateOf(all.starts.size / 3) }
    var length by rememberSaveable { mutableStateOf((KM_LONG - all.shortest).coerceIn(0, maxOf(0, all.lengths.lastIndex))) }
    LaunchedEffect(s.done) { if (s.done) onMade() }
    val possible = all.starts.isNotEmpty() && all.lengths.isNotEmpty()
    val range = if (possible) all.samples(all.starts[start.coerceIn(all.starts.indices)], all.lengths[length.coerceIn(all.lengths.indices)]) else null
    FitSheet(
        stringResource(Res.string.segment_pick), onDismiss, subtitle = stringResource(Res.string.segment_pick_text),
        buttons = {
            FitPrimaryButton(
                stringResource(Res.string.segment_pick), { range?.let { all.seconds(it) }?.let { (a, b) -> onMake(a, b) } },
                Modifier.weight(1f).testTag(TestTags.SEGMENT_PICK + "-go"), enabled = possible, loading = s.busy,
            )
        },
    ) {
        val route = remember(charts) { RouteGeometry.of(charts.route) }
        val part = remember(charts, range) { range?.let { RouteGeometry.of(charts.route.subList(it.first, it.last + 1)) } }
        RoutePicture(
            part, Modifier.fillMaxWidth().height(200.dp).clip(MaterialTheme.shapes.large), others = listOfNotNull(route),
            bounds = route?.let { MapBounds.around(listOf(it)) }, padding = PaddingValues(20.dp), lineWidth = 4.dp, creditBottom = 8.dp,
        )
        s.error?.let { SmallNote(it, Modifier.padding(top = 12.dp)) }
        if (possible) {
            val unit = stringResource(if (units == UnitSystem.IMPERIAL) Res.string.unit_miles_short else Res.string.unit_km_short)
            fun tenths(v: Int) = "${v / 10}.${v % 10}"
            FitWheels(
                listOf(
                    WheelColumn(stringResource(Res.string.segment_from), all.starts.map(::tenths), start.coerceIn(all.starts.indices), unit, width = 76.dp) { start = it },
                    WheelColumn(stringResource(Res.string.segment_length), all.lengths.map { "+" + tenths(it) }, length.coerceIn(all.lengths.indices), unit, width = 84.dp) { length = it },
                ),
                Modifier.padding(top = 12.dp),
            )
        }
    }
}

/** At first, a kilometre or a mile. */
private const val KM_LONG = 10
