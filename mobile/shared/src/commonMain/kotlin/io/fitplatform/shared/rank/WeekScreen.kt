package io.fitplatform.shared.rank

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.contracts.units.Units
import io.fitplatform.designsystem.FitBarChart
import io.fitplatform.designsystem.FitCard
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitIcons
import io.fitplatform.designsystem.FitPage
import io.fitplatform.designsystem.FitPrimaryButton
import io.fitplatform.designsystem.FitRow
import io.fitplatform.designsystem.RowsCard
import io.fitplatform.designsystem.SectionTitle
import io.fitplatform.designsystem.SkyHills
import io.fitplatform.designsystem.StatGrid
import io.fitplatform.designsystem.StatValue
import io.fitplatform.designsystem.part
import io.fitplatform.domain.Profile
import io.fitplatform.domain.ProfileRepository
import io.fitplatform.shared.Dates
import io.fitplatform.shared.UiText
import io.fitplatform.shared.activities.ActivityFormat
import io.fitplatform.shared.friends.rememberTextSharer
import io.fitplatform.shared.joinedBy
import io.fitplatform.shared.progress.RecoveryFormat
import io.fitplatform.shared.progress.YearFormat
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.runs_count
import io.fitplatform.shared.resources.share_button
import io.fitplatform.shared.resources.then_runs
import io.fitplatform.shared.resources.then_time
import io.fitplatform.shared.resources.week_day
import io.fitplatform.shared.resources.week_days
import io.fitplatform.shared.resources.week_less
import io.fitplatform.shared.resources.week_longest
import io.fitplatform.shared.resources.week_more
import io.fitplatform.shared.resources.week_points
import io.fitplatform.shared.resources.week_rest
import io.fitplatform.shared.resources.week_share
import io.fitplatform.shared.resources.week_title
import io.fitplatform.shared.ui.BackButton
import io.fitplatform.shared.ui.SkyLineText
import io.fitplatform.shared.ui.SkyTitle
import io.fitplatform.shared.ui.SkyTop
import io.fitplatform.shared.ui.TestTags
import io.fitplatform.shared.ui.loadingPart
import io.fitplatform.shared.uiText
import kotlin.math.abs
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

class WeekViewModel(private val monday: LocalDate, private val book: WeekBook, profiles: ProfileRepository) : ViewModel() {
    val week: StateFlow<WeekOver?> = book.observe(monday).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val profile: StateFlow<Profile?> = profiles.observe().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun seen() = book.see(monday)
}

internal object WeekWords {
    /** Against the week before; null when that was empty or as long. */
    fun change(w: WeekOver, units: UnitSystem): UiText? {
        val by = w.meters - w.before
        if (w.before <= 0 || abs(by) < LEAST_M) return null
        return uiText(if (by > 0) Res.string.week_more else Res.string.week_less, ActivityFormat.distanceRound(abs(by), units)!!)
    }

    private const val LEAST_M = 500.0
}

/** A look back at a week: how far, on which days, and the longest run. */
@Composable
fun WeekScreen(monday: LocalDate, onBack: () -> Unit, onOpenActivity: (String) -> Unit) {
    val vm = koinViewModel<WeekViewModel>(key = "$monday") { parametersOf(monday) }
    val week by vm.week.collectAsStateWithLifecycle()
    val profile by vm.profile.collectAsStateWithLifecycle()
    val units = profile?.unitSystem ?: UnitSystem.METRIC
    val share = rememberTextSharer()
    var picked by rememberSaveable { mutableStateOf<Int?>(null) }
    LaunchedEffect(Unit) { vm.seen() }
    FitPage(
        sky = true,
        top = {
            SkyTop(hills = SkyHills.plain(), room = 132.dp) {
                week?.let { w ->
                    SkyLineText(Dates.range(w.monday, w.monday.plus(DatePeriod(days = 6))).resolve())
                    SkyTitle(ActivityFormat.distanceRound(w.meters, units)?.resolve().orEmpty(), style = MaterialTheme.typography.displaySmall)
                    WeekWords.change(w, units)?.let { SkyLineText(it.resolve()) }
                }
            }
        },
        bar = { BackButton(onBack) },
    ) {
        val w = week
        if (w == null) {
            loadingPart()
            return@FitPage
        }
        part(key = "numbers") {
            FitCard {
                StatGrid(
                    listOf(
                        StatValue("${w.runs}", stringResource(Res.string.then_runs)),
                        StatValue(YearFormat.hours(w.seconds).resolve(), stringResource(Res.string.then_time)),
                        StatValue(RecoveryFormat.grouped(w.points), stringResource(Res.string.week_points)),
                    ),
                )
            }
        }
        part(key = "days", top = 26.dp) {
            val at = picked ?: w.days.indices.maxBy { w.days[it] }
            SectionTitle(stringResource(Res.string.week_days))
            FitBarChart(
                values = w.days.map { it / (if (units == UnitSystem.IMPERIAL) Units.METERS_PER_MILE else Units.METERS_PER_KM) }, selected = at, onSelect = { picked = it }, barDescription = { dayLine(w, it, units) },
                valueLabel = { "${it.toInt()}" }, xLabels = w.days.indices.associateWith { Dates.shortWeekday(DayOfWeek(it + 1)).resolve() }, ongoing = null,
            )
            Text(dayLine(w, at, units), Modifier.padding(top = 10.dp), style = MaterialTheme.typography.bodyMedium, color = FitColors.Muted)
        }
        if (w.runs > 1) part(key = "longest", top = 26.dp) {
            RowsCard(
                listOf {
                    FitRow(stringResource(Res.string.week_longest), remark = w.longest.name, value = ActivityFormat.distanceRound(w.longest.distanceM, units)?.resolve(), onClick = { onOpenActivity(w.longest.id) })
                },
            )
        }
        part(key = "share", top = 26.dp) {
            val text = stringResource(Res.string.week_share, ActivityFormat.distanceRound(w.meters, units)?.resolve().orEmpty(), pluralStringResource(Res.plurals.runs_count, w.runs, w.runs))
            FitPrimaryButton(stringResource(Res.string.share_button), { share(text) }, Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun dayLine(w: WeekOver, day: Int, units: UnitSystem): String =
    stringResource(Res.string.week_day, Dates.weekday(DayOfWeek(day + 1)).resolve(), if (w.days[day] > 0) ActivityFormat.distanceRound(w.days[day], units)!!.resolve() else stringResource(Res.string.week_rest))

/** On Home from Monday, until it was opened. */
@Composable
internal fun WeekOverCard(w: WeekOver, units: UnitSystem, modifier: Modifier = Modifier, onClick: () -> Unit) {
    FitCard(modifier.testTag(TestTags.HOME_WEEK_OVER), onClick = onClick, padding = PaddingValues(18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(Res.string.week_title), style = MaterialTheme.typography.labelLarge, color = FitColors.Muted)
                Text(listOf(ActivityFormat.distanceRound(w.meters, units)!!, UiText.Plain(pluralStringResource(Res.plurals.runs_count, w.runs, w.runs))).joinedBy(", ").resolve(), style = MaterialTheme.typography.titleLarge)
            }
            Icon(FitIcons.ChevronRight, null, Modifier.size(20.dp), tint = FitColors.Muted)
        }
    }
}
