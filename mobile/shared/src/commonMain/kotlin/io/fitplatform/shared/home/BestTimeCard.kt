package io.fitplatform.shared.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.designsystem.FitBarChart
import io.fitplatform.designsystem.FitCard
import io.fitplatform.designsystem.FitColors
import io.fitplatform.domain.ServerClock
import io.fitplatform.shared.Hours
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.best_now
import io.fitplatform.shared.resources.best_time
import io.fitplatform.shared.resources.best_time_other
import io.fitplatform.shared.sky.BestTime
import io.fitplatform.shared.sky.RunHour
import io.fitplatform.shared.sky.RunHours
import io.fitplatform.shared.sky.clock
import io.fitplatform.shared.ui.TestTags
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource

/**
 * The hours still ahead today as bars, the taller the better to run, the best in orange. Slide across them and the sky
 * over the page turns to that hour ([onPeek]); let go, and it comes back to now after a moment.
 */
@Composable
internal fun BestTimeCard(h: RunHours, units: UnitSystem, onPeek: (RunHour?) -> Unit) {
    var picked by remember(h) { mutableStateOf<Int?>(null) }
    var touches by remember { mutableIntStateOf(0) }
    val shown = h.hours[picked ?: h.best]
    LaunchedEffect(touches) {
        if (picked == null) return@LaunchedEffect
        delay(PEEK_MS)
        picked = null
        onPeek(null)
    }
    DisposableEffect(h) { onDispose { onPeek(null) } }
    FitCard(Modifier.testTag(TestTags.HOME_BEST_TIME)) {
        Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { heading() }, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                if (picked == null || picked == h.best) stringResource(Res.string.best_time) else stringResource(Res.string.best_time_other, shown.clock()),
                Modifier.weight(1f).alignByBaseline(), style = MaterialTheme.typography.titleLarge,
            )
            Text(BestTime.words(shown, units).resolve(), Modifier.alignByBaseline(), style = MaterialTheme.typography.bodyMedium, color = FitColors.Muted)
        }
        val most = h.hours.maxOf { it.cost }.coerceAtLeast(20.0)
        val nowWord = stringResource(Res.string.best_now)
        val clocks = remember(h, nowWord, Hours.twentyFour) { ServerClock.now().let { now -> h.hours.map { if (it.at <= now) nowWord else it.clock() } } }
        val words = h.hours.map { BestTime.words(it, units).resolve() }
        FitBarChart(
            values = remember(h) { h.hours.map { (most - it.cost) / most * 0.88 + 0.12 } },
            selected = picked ?: h.best,
            onSelect = { i ->
                if (i in h.hours.indices) {
                    if (i != picked) {
                        picked = i
                        onPeek(h.hours[i])
                    }
                    touches++
                }
            },
            barDescription = { i -> "${clocks[i]}, ${words[i]}" },
            valueLabel = { clocks[picked ?: h.best] },
            xLabels = remember(h, Hours.twentyFour) { h.hours.indices.filter { h.hours[it].hour % 3 == 0 }.associateWith { Hours.short(h.hours[it].hour) } },
            modifier = Modifier.padding(top = 4.dp),
            height = 128.dp,
            ongoing = h.best,
        )
    }
}

/** How long the sky stays at the picked hour once the finger is up. */
private const val PEEK_MS = 2_500L
