package io.fitplatform.shared.progress

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.fitplatform.contracts.api.activity.PersonalRecordDto
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.domain.ActivityRepository
import kotlin.time.Clock
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.Profile
import io.fitplatform.domain.ProfileRepository
import io.fitplatform.domain.ProgressRepository
import io.fitplatform.domain.ServerClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.toLocalDateTime

data class YouState(
    val loading: Boolean = true,
    /** Those with a run, the newest first. */
    val years: List<Int> = emptyList(),
    /** The one on the sky; null without a run. */
    val year: Int? = null,
    val thisYear: Boolean = false,
    val runs: Int = 0,
    val meters: Double = 0.0,
    val sky: YearSky = YearSky.Empty,
    /** The chosen month, 0 for January: the last with a run until you choose. */
    val month: Int? = null,
    val ranLastWeek: Boolean = false,
    /** Your fastest times, by the server. */
    val records: List<PersonalRecordDto> = emptyList(),
    val refreshing: Boolean = false,
    val units: UnitSystem = UnitSystem.METRIC,
    val profile: Profile? = null,
)

/** The You tab: a year of runs from those on the phone, so it is there offline too. */
class YouViewModel(
    activities: ActivityRepository,
    profiles: ProfileRepository,
    private val progress: ProgressRepository,
    private val clock: Clock = ServerClock,
    private val zone: TimeZone = TimeZone.currentSystemDefault(),
) : ViewModel() {
    private val _state = MutableStateFlow(YouState())
    val state: StateFlow<YouState> = _state.asStateFlow()

    /** Null until a year is picked: the newest. */
    private val picked = MutableStateFlow<Int?>(null)
    private val month = MutableStateFlow<Int?>(null)

    init {
        viewModelScope.launch { profiles.observe().filterNotNull().collect { p -> _state.update { it.copy(units = p.unitSystem, profile = p) } } }
        viewModelScope.launch {
            combine(activities.observe(Sport.RUNNING), picked, month) { runs, pick, chosen ->
                val today = clock.now().toLocalDateTime(zone).date
                val years = YearMath.years(runs, zone)
                val year = pick?.takeIf { it in years } ?: years.firstOrNull()
                val sky = year?.let { yearSky(runs, it, zone) } ?: YearSky.Empty
                val monday = today.minus(DatePeriod(days = today.dayOfWeek.ordinal))
                val lastWeek = monday.minus(DatePeriod(days = 7))
                val ran = runs.any { YearMath.dayOf(it, zone).let { d -> d >= lastWeek && d < monday } }
                YouState(false, years, year, year == today.year, sky.stars.size, sky.stars.sumOf { it.meters }, sky, chosen ?: sky.lastMonth, ran)
            }.flowOn(Dispatchers.Default).collect { new ->
                _state.update { new.copy(records = it.records, refreshing = it.refreshing, units = it.units, profile = it.profile) }
            }
        }
        viewModelScope.launch {
            progress.cached(WEEKS)?.let { p -> _state.update { it.copy(records = p.records) } }
            fetch()
        }
    }

    fun refresh() {
        viewModelScope.launch { fetch() }
    }

    private suspend fun fetch() {
        _state.update { it.copy(refreshing = true) }
        val r = progress.progress(WEEKS)
        _state.update { it.copy(refreshing = false, records = (r as? Outcome.Success)?.value?.records ?: it.records) }
    }

    fun choose(year: Int) {
        month.value = null
        picked.value = year
    }

    fun chooseMonth(month: Int) {
        this.month.value = month
    }

    /** To the year before it for 1, the one after it for -1, as far as there are any. */
    fun go(by: Int) {
        val s = _state.value
        s.years.getOrNull(s.years.indexOf(s.year ?: return) + by)?.let(::choose)
    }

    private companion object {
        /** The shortest range there is: records are the same in all of them. */
        const val WEEKS = 12
    }
}
