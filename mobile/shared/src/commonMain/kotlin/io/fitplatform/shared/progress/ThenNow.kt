package io.fitplatform.shared.progress

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.designsystem.EmptyState
import io.fitplatform.designsystem.FitBar
import io.fitplatform.designsystem.FitCard
import io.fitplatform.designsystem.FitChip
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitIcons
import io.fitplatform.designsystem.FitPage
import io.fitplatform.designsystem.SkyHills
import io.fitplatform.designsystem.part
import io.fitplatform.domain.ActivityRepository
import io.fitplatform.domain.ActivitySummary
import io.fitplatform.domain.ProfileRepository
import io.fitplatform.domain.ServerClock
import io.fitplatform.shared.UiText
import io.fitplatform.shared.activities.ActivityFormat
import io.fitplatform.shared.calendar.TrainingFormat
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.then_distance
import io.fitplatform.shared.resources.then_heart
import io.fitplatform.shared.resources.then_line
import io.fitplatform.shared.resources.then_longest
import io.fitplatform.shared.resources.then_none_text
import io.fitplatform.shared.resources.then_none_title
import io.fitplatform.shared.resources.then_now
import io.fitplatform.shared.resources.then_pace
import io.fitplatform.shared.resources.then_runs
import io.fitplatform.shared.resources.then_six_months
import io.fitplatform.shared.resources.then_three_months
import io.fitplatform.shared.resources.then_time
import io.fitplatform.shared.resources.then_title
import io.fitplatform.shared.resources.then_two_years
import io.fitplatform.shared.resources.then_year
import io.fitplatform.shared.resources.value_bpm
import io.fitplatform.shared.ui.BackButton
import io.fitplatform.shared.ui.SkyLineText
import io.fitplatform.shared.ui.SkyTitle
import io.fitplatform.shared.ui.SkyTop
import io.fitplatform.shared.ui.TestTags
import io.fitplatform.shared.ui.loadingPart
import io.fitplatform.shared.uiText
import kotlin.math.roundToInt
import kotlin.time.Clock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.todayIn
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

/** How long ago to look back to. */
enum class Ago(val months: Int) { THREE_MONTHS(3), SIX_MONTHS(6), YEAR(12), TWO_YEARS(24) }

/** Four weeks of running, added up from its runs. */
data class FourWeeks(
    val runs: Int,
    val meters: Double,
    val seconds: Double,
    val longestM: Double,
    /** Over all runs with a distance and a time; null without one. */
    val speedMps: Double?,
    /** Over the time of the runs with a heart rate; null without one. */
    val bpm: Int?,
)

data class ThenNow(val now: FourWeeks, val then: Map<Ago, FourWeeks>)

internal object ThenNowMath {
    const val DAYS = 28

    /** The last four weeks beside the four weeks up to the same day some months ago, for each of [Ago] with a run in it. */
    fun of(runs: List<ActivitySummary>, today: LocalDate, zone: TimeZone): ThenNow {
        val dated = runs.filter { it.sport == Sport.RUNNING }.map { it to YearMath.dayOf(it, zone) }
        fun weeks(to: LocalDate): FourWeeks {
            val from = to.minus(DatePeriod(days = DAYS - 1))
            val list = dated.filter { it.second in from..to }.map { it.first }
            val measured = list.filter { (it.distanceM ?: 0.0) > 0 && time(it) > 0 }
            val pulse = list.filter { it.avgHr != null && time(it) > 0 }
            return FourWeeks(
                list.size, list.sumOf { it.distanceM ?: 0.0 }, list.sumOf(::time), list.maxOfOrNull { it.distanceM ?: 0.0 } ?: 0.0,
                if (measured.isEmpty()) null else measured.sumOf { it.distanceM!! } / measured.sumOf(::time),
                if (pulse.isEmpty()) null else (pulse.sumOf { it.avgHr!! * time(it) } / pulse.sumOf(::time)).roundToInt(),
            )
        }
        return ThenNow(weeks(today), Ago.entries.associateWith { weeks(today.minus(DatePeriod(months = it.months))) }.filterValues { it.runs > 0 })
    }

    private fun time(a: ActivitySummary): Double = a.movingS ?: a.elapsedS ?: 0.0
}

data class ThenNowState(val all: ThenNow? = null, val ago: Ago? = null, val units: UnitSystem = UnitSystem.METRIC)

class ThenNowViewModel(
    activities: ActivityRepository,
    profiles: ProfileRepository,
    clock: Clock = ServerClock,
    zone: TimeZone = TimeZone.currentSystemDefault(),
) : ViewModel() {
    private val picked = MutableStateFlow<Ago?>(null)

    val state: StateFlow<ThenNowState> = combine(activities.observe(Sport.RUNNING), profiles.observe(), picked) { runs, p, ago ->
        val all = ThenNowMath.of(runs, clock.todayIn(zone), zone)
        // A year ago had the same weather: the fairest to begin with.
        ThenNowState(all, ago?.takeIf { it in all.then } ?: Ago.YEAR.takeIf { it in all.then } ?: all.then.keys.lastOrNull(), p?.unitSystem ?: UnitSystem.METRIC)
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ThenNowState())

    fun pick(ago: Ago) { picked.value = ago }
}

private fun name(ago: Ago) = when (ago) {
    Ago.THREE_MONTHS -> Res.string.then_three_months
    Ago.SIX_MONTHS -> Res.string.then_six_months
    Ago.YEAR -> Res.string.then_year
    Ago.TWO_YEARS -> Res.string.then_two_years
}

/** The last four weeks beside the same ones some time ago. */
@Composable
fun ThenNowScreen(onBack: () -> Unit) {
    val vm = koinViewModel<ThenNowViewModel>()
    val s by vm.state.collectAsStateWithLifecycle()
    val title = stringResource(Res.string.then_title)
    FitPage(
        sky = true,
        top = {
            SkyTop(hills = SkyHills.plain(), room = 132.dp) {
                SkyTitle(title, style = MaterialTheme.typography.headlineLarge)
                SkyLineText(stringResource(Res.string.then_line))
            }
        },
        bar = { BackButton(onBack) },
    ) {
        val all = s.all
        val ago = s.ago
        if (all == null) {
            loadingPart()
            return@FitPage
        }
        val then = ago?.let { all.then[it] }
        if (then == null) {
            part(key = "none") { EmptyState(icon = FitIcons.Progress, title = stringResource(Res.string.then_none_title), message = stringResource(Res.string.then_none_text)) }
            return@FitPage
        }
        if (all.then.size > 1) {
            part(key = "ago") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    all.then.keys.forEach { a -> FitChip(stringResource(name(a)), a == ago, { vm.pick(a) }, Modifier.testTag(TestTags.thenAgo(a.name))) }
                }
            }
        }
        val now = all.now
        val rows = listOf(
            Measure(Res.string.then_distance, now.meters, then.meters) { ActivityFormat.distanceShort(it, s.units) },
            Measure(Res.string.then_time, now.seconds, then.seconds) { TrainingFormat.hoursMinutes(it.roundToInt()) },
            Measure(Res.string.then_runs, now.runs.toDouble(), then.runs.toDouble()) { UiText.Plain("${it.roundToInt()}") },
            Measure(Res.string.then_longest, now.longestM, then.longestM) { ActivityFormat.distanceShort(it, s.units) },
            // Not from nothing up: a pace or a pulse has no bar that means anything.
            Measure(Res.string.then_pace, now.speedMps, then.speedMps, bars = false) { ActivityFormat.paceOrSpeed(Sport.RUNNING, it, s.units) ?: UiText.Plain("–") },
            Measure(Res.string.then_heart, now.bpm?.toDouble(), then.bpm?.toDouble(), bars = false) { uiText(Res.string.value_bpm, "${it.roundToInt()}") },
        )
        rows.filter { it.now != null || it.then != null }.forEachIndexed { i, m ->
            part(key = "measure-$i", top = if (i == 0) 18.dp else 12.dp) { Beside(m, stringResource(name(ago))) }
        }
    }
}

private class Measure(val title: org.jetbrains.compose.resources.StringResource, val now: Double?, val then: Double?, val bars: Boolean = true, val words: (Double) -> UiText)

@Composable
private fun Beside(m: Measure, ago: String) {
    val most = maxOf(m.now ?: 0.0, m.then ?: 0.0)
    FitCard(Modifier.fillMaxWidth()) {
        Text(stringResource(m.title), style = MaterialTheme.typography.titleMedium)
        for ((label, value, color) in listOf(Triple(stringResource(Res.string.then_now), m.now, FitColors.Accent), Triple(ago, m.then, FitColors.Bar))) {
            Column(Modifier.padding(top = 10.dp).semantics(mergeDescendants = true) { }) {
                Row {
                    Text(label, Modifier.weight(1f).alignByBaseline(), style = MaterialTheme.typography.bodyMedium, color = FitColors.Muted)
                    Text(value?.let { m.words(it).resolve() } ?: "–", Modifier.alignByBaseline(), style = MaterialTheme.typography.titleLarge)
                }
                if (m.bars && most > 0) FitBar(((value ?: 0.0) / most).toFloat(), Modifier.padding(top = 4.dp), color = color)
            }
        }
    }
}
