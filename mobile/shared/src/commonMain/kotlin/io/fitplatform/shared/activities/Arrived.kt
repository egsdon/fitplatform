package io.fitplatform.shared.activities

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitPrimaryButton
import io.fitplatform.designsystem.FitSecondaryButton
import io.fitplatform.designsystem.FitSheet
import io.fitplatform.designsystem.StatGrid
import io.fitplatform.designsystem.StatValue
import io.fitplatform.domain.ActivityRepository
import io.fitplatform.domain.ActivitySummary
import io.fitplatform.domain.ProfileRepository
import io.fitplatform.shared.UiText
import io.fitplatform.shared.reminders.ArrivalNoteRow
import io.fitplatform.shared.reminders.RunArrivals
import io.fitplatform.shared.reminders.RunNews
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.arrived_add
import io.fitplatform.shared.resources.arrived_done
import io.fitplatform.shared.resources.arrived_run
import io.fitplatform.shared.resources.arrived_see
import io.fitplatform.shared.resources.detail_distance
import io.fitplatform.shared.resources.detail_time
import io.fitplatform.shared.ui.TestTags
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import org.jetbrains.compose.resources.stringResource

/** A run that just came in from a watch: [special] is what stands out about it, [joke] a few words in the chosen tone. */
class Arrived(val run: ActivitySummary, val special: UiText?, val joke: UiText?, val units: UnitSystem, internal val all: List<ActivitySummary>)

class ArrivedViewModel(private val arrivals: RunArrivals, private val news: RunNews, private val activities: ActivityRepository, profiles: ProfileRepository) : ViewModel() {
    /** The newest one to greet; the others that came with it are in the feed. */
    val arrived: StateFlow<Arrived?> = combine(arrivals.toGreet, profiles.observe()) { new, p ->
        val run = new.firstOrNull() ?: return@combine null
        val units = p?.unitSystem ?: UnitSystem.METRIC
        Arrived(run, if (run.sport == Sport.RUNNING) news.special(run, activities.observe().first(), units) else null, news.joke(run), units, new)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** How many the feed has that weren't looked at. */
    val inFeed: StateFlow<Int> = arrivals.newInFeed.map { it.size }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    fun greeted() {
        arrived.value?.let { arrivals.greeted(it.all) }
    }
}

/** Once, when a run came in from a watch: what it was, and the moment to give it a title or a photo. */
@Composable
internal fun ArrivedSheet(a: Arrived, onSee: () -> Unit, onAdd: () -> Unit, onDismiss: () -> Unit) {
    val run = a.run
    FitSheet(
        stringResource(if (run.sport == Sport.RUNNING) Res.string.arrived_run else Res.string.arrived_done), onDismiss, subtitle = a.joke?.resolve(),
        buttons = { sheet ->
            FitSecondaryButton(stringResource(Res.string.arrived_see), { sheet.close(onSee) }, Modifier.weight(1f).testTag(TestTags.ARRIVED + "-see"), container = FitColors.Lifted)
            FitPrimaryButton(stringResource(Res.string.arrived_add), { sheet.close(onAdd) }, Modifier.weight(1f).testTag(TestTags.ARRIVED + "-add"))
        },
    ) {
        Column(Modifier.testTag(TestTags.ARRIVED), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if (run.polyline != null) RunMedia(run, Modifier.fillMaxWidth().height(170.dp).clip(MaterialTheme.shapes.large))
            Column {
                a.special?.let { Text(it.resolve(), style = MaterialTheme.typography.titleMedium, color = FitColors.Accent) }
                Text(run.name.ifBlank { ActivityFormat.sportLabel(run.sport).resolve() }, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            val size = ActivityFormat.size(run, a.units)?.let { StatValue(it.resolve(), stringResource(if ((run.distanceM ?: 0.0) > 0) Res.string.detail_distance else Res.string.detail_time)) }
            StatGrid((listOfNotNull(size) + mainStats(run, a.units)).take(3), style = MaterialTheme.typography.titleLarge)
            ArrivalNoteRow()
        }
    }
}
