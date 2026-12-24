package io.fitplatform.shared.activities

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.contracts.api.streets.StreetRunDto
import io.fitplatform.contracts.api.streets.TownStreetsDto
import io.fitplatform.contracts.api.streets.WonAreaDto
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitPrimaryButton
import io.fitplatform.designsystem.FitRow
import io.fitplatform.designsystem.FitSecondaryButton
import io.fitplatform.designsystem.FitSheet
import io.fitplatform.designsystem.RollingText
import io.fitplatform.designsystem.RowLine
import io.fitplatform.designsystem.StatGrid
import io.fitplatform.designsystem.StatValue
import io.fitplatform.domain.ActivityRepository
import io.fitplatform.domain.ActivitySummary
import io.fitplatform.domain.ProfileRepository
import io.fitplatform.domain.StreetsRepository
import io.fitplatform.shared.UiText
import io.fitplatform.shared.rank.RankMath
import io.fitplatform.shared.reminders.ArrivalNoteRow
import io.fitplatform.shared.reminders.RunArrivals
import io.fitplatform.shared.reminders.RunNews
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.area_none
import io.fitplatform.shared.resources.area_yours
import io.fitplatform.shared.resources.arrived_add
import io.fitplatform.shared.resources.arrived_done
import io.fitplatform.shared.resources.arrived_run
import io.fitplatform.shared.resources.arrived_see
import io.fitplatform.shared.resources.detail_distance
import io.fitplatform.shared.resources.detail_time
import io.fitplatform.shared.resources.run_points
import io.fitplatform.shared.resources.streets_finished
import io.fitplatform.shared.resources.streets_new
import io.fitplatform.shared.resources.territory_count
import io.fitplatform.shared.resources.won_from
import io.fitplatform.shared.resources.won_more
import io.fitplatform.shared.ui.TestTags
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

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

/** What a run brought: [points], the streets it was the first to go along, and the areas it won. */
data class Won(val points: Int = 0, val streets: StreetRunDto? = null, val areas: List<WonAreaDto> = emptyList()) {
    companion object {
        fun of(run: ActivitySummary, town: TownStreetsDto?) =
            Won(RankMath.points(run), town?.runs?.firstOrNull { it.activityId == run.id }, town?.territory?.news.orEmpty().filter { it.runId == run.id }.flatMap { it.areas })
    }
}

/** [ask]: whether the town is asked for again here; the run's own page does that already. */
class RunDoneViewModel(id: String, ask: Boolean, activities: ActivityRepository, streets: StreetsRepository, news: RunNews, profiles: ProfileRepository) : ViewModel() {
    private val run = activities.observe().map { all -> all.firstOrNull { it.id == id } }.distinctUntilChanged()

    val done: StateFlow<Arrived?> = combine(run, profiles.observe()) { run, p ->
        if (run == null) return@combine null
        val units = p?.unitSystem ?: UnitSystem.METRIC
        Arrived(run, if (run.sport == Sport.RUNNING) news.special(run, activities.observe().first(), units) else null, news.joke(run), units, listOf(run))
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** The points at once, the streets and areas once the server has them. */
    val won: StateFlow<Won> = combine(run, streets.observe()) { run, town -> run?.let { Won.of(it, town) } ?: Won() }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), Won())

    init {
        if (ask) viewModelScope.launch { if (activities.cachedSummary(id)?.let { it.sport == Sport.RUNNING && it.polyline != null } == true) streets.refresh() }
    }
}

/** Over the page of a run that was just recorded. */
@Composable
internal fun RunDoneSheet(id: String, onAdd: () -> Unit, onDismiss: () -> Unit) {
    val done by koinViewModel<RunDoneViewModel>(key = "done-$id") { parametersOf(id, false) }.done.collectAsStateWithLifecycle()
    done?.let { ArrivedSheet(it, onSee = {}, onAdd, onDismiss, ask = false) }
}

/** What it brought, the largest first; only what there is. */
@Composable
private fun WonPart(won: Won, run: ActivitySummary, units: UnitSystem) {
    if (won.points > 0) RollingText(pluralStringResource(Res.plurals.run_points, won.points, won.points), Modifier.testTag(TestTags.RUN_WON), style = MaterialTheme.typography.headlineMedium, color = FitColors.Accent)
    val streets = won.streets
    if (streets == null && won.areas.isEmpty()) return
    // Areas along one long street are named after it alike.
    val rows = remember(won) { won.areas.groupBy { it.name to it.from }.values.sortedByDescending { it.size } }
    val more = rows.drop(AREAS).sumOf { it.size }
    Column(Modifier.testTag(TestTags.RUN_WON + "-streets")) {
        rows.take(AREAS).forEachIndexed { i, same ->
            if (i > 0) RowLine()
            FitRow(
                same.first().name ?: stringResource(Res.string.area_none), remark = same.first().from?.let { stringResource(Res.string.won_from, it) }, titleColor = FitColors.Accent,
                value = if (same.size == 1) stringResource(Res.string.area_yours) else pluralStringResource(Res.plurals.territory_count, same.size, same.size),
            )
        }
        if (more > 0) {
            RowLine()
            FitRow(pluralStringResource(Res.plurals.won_more, more, more))
        }
        if (streets != null) {
            if (rows.isNotEmpty()) RowLine()
            // The town's streets are measured in pieces: never more of them than the run was long.
            FitRow(
                stringResource(Res.string.streets_new), value = ActivityFormat.distanceShort(minOf(streets.newM.toDouble(), run.distanceM ?: Double.MAX_VALUE), units).resolve(),
                remark = streets.newStreets.takeIf { it > 0 }?.let { pluralStringResource(Res.plurals.streets_finished, it, it) },
            )
        }
    }
}

private const val AREAS = 3

/** Once, when a run came in from a watch or was just recorded: what it was, and the moment to give it a title or a photo. */
@Composable
internal fun ArrivedSheet(a: Arrived, onSee: () -> Unit, onAdd: () -> Unit, onDismiss: () -> Unit, ask: Boolean = true) {
    val run = a.run
    val won by koinViewModel<RunDoneViewModel>(key = "done-${run.id}") { parametersOf(run.id, ask) }.won.collectAsStateWithLifecycle()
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
            WonPart(won, run, a.units)
            StatGrid((listOfNotNull(size) + mainStats(run, a.units)).take(3), style = MaterialTheme.typography.titleLarge)
            if (ask) ArrivalNoteRow()
        }
    }
}
