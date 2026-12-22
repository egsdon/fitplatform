package io.fitplatform.shared.gym

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.gym.GymExerciseDto
import io.fitplatform.contracts.api.gym.GymSessionDto
import io.fitplatform.contracts.api.gym.GymSetDto
import io.fitplatform.contracts.api.gym.SaveGymSessionRequest
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.domain.ActivityRepository
import io.fitplatform.domain.ActivitySummary
import io.fitplatform.domain.GymRepository
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.ProfileRepository
import io.fitplatform.domain.ServerClock
import io.fitplatform.domain.userMessage
import io.fitplatform.shared.activities.ActivityFormat
import kotlin.time.Clock
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.toLocalDateTime

/** Logs begun and not saved yet, so leaving the page by accident loses nothing. */
class GymDrafts {
    private val kept = mutableMapOf<String, List<DraftExercise>>()
    operator fun get(id: String): List<DraftExercise>? = kept[id]
    operator fun set(id: String, draft: List<DraftExercise>?) {
        if (draft == null) kept.remove(id) else kept[id] = draft
    }
    fun forget() = kept.clear()
}

data class GymEditState(
    val loading: Boolean = true,
    val day: LocalDate? = null,
    val exercises: List<DraftExercise> = emptyList(),
    /** Per exercise in lower case. */
    val lastTimes: Map<String, List<GymSetDto>> = emptyMap(),
    val names: List<String> = emptyList(),
    val units: UnitSystem = UnitSystem.METRIC,
    val busy: Boolean = false,
    val error: String? = null,
    /** Whether there is a log already, which an empty one would take away. */
    val written: Boolean = false,
    val saved: Boolean = false,
) {
    val unnamed: Boolean get() = exercises.any { it.name == null }
    val canSave: Boolean get() = !busy && (exercises.any { it.name != null } || (exercises.isEmpty() && written))

    fun lastTime(e: DraftExercise): List<GymSetDto>? = e.name?.let { lastTimes[it.lowercase()] }
}

/** Writing down one strength session: it starts from what the watch counted. */
class GymEditViewModel(
    private val id: String,
    private val gym: GymRepository,
    private val activities: ActivityRepository,
    profiles: ProfileRepository,
    private val drafts: GymDrafts,
    private val zone: TimeZone = TimeZone.currentSystemDefault(),
) : ViewModel() {
    private val _state = MutableStateFlow(GymEditState())
    val state: StateFlow<GymEditState> = _state.asStateFlow()
    private var nextKey = 1000

    init {
        viewModelScope.launch { profiles.observe().filterNotNull().collect { p -> _state.update { it.copy(units = p.unitSystem) } } }
        viewModelScope.launch {
            val summary = activities.cachedSummary(id)
            val sessions = gym.observe().first() ?: gym.refresh().let { gym.observe().first() }.orEmpty()
            val log = sessions.firstOrNull { it.activityId == id }
            val start = summary?.startAt ?: log?.startAt ?: ServerClock.now()
            _state.update {
                it.copy(
                    day = summary?.let { a -> ActivityFormat.localStart(a.startAt, a.utcOffsetS, zone).date }, written = log != null,
                    lastTimes = Gym.lastTimes(sessions.filter { s -> s.activityId != id }, start), names = Gym.names(sessions),
                )
            }
            val begun = drafts[id] ?: log?.exercises?.mapIndexed { i, e -> DraftExercise(i, e.name, e.sets) }
            val watch = if (begun == null) gym.watchSets(id) else null
            _state.update {
                it.copy(
                    loading = false, exercises = begun ?: (watch as? Outcome.Success)?.let { w -> Gym.draft(w.value) }.orEmpty(),
                    error = (watch as? Outcome.Failure)?.error?.userMessage(),
                )
            }
        }
    }

    fun add(name: String) = change { it + DraftExercise(nextKey++, name, listOf(GymSetDto(reps = START_REPS))) }

    /** Next to one of the same name, the two become one. */
    fun name(key: Int, name: String) = change { all ->
        val named = all.map { if (it.key == key) it.copy(name = name) else it }
        named.fold(emptyList()) { out, e ->
            val open = out.lastOrNull()
            if (open?.name != null && open.name.equals(e.name, ignoreCase = true) && (open.key == key || e.key == key)) out.dropLast(1) + open.copy(sets = open.sets + e.sets)
            else out + e
        }
    }

    fun remove(key: Int) = change { all -> all.filterNot { it.key == key } }

    /** One more, like the one before it. */
    fun addSet(key: Int) = change { all ->
        all.map { e -> if (e.key == key && e.sets.size < SaveGymSessionRequest.MAX_SETS) e.copy(sets = e.sets + (e.sets.lastOrNull() ?: GymSetDto(reps = START_REPS))) else e }
    }

    /** A weight given to a set also goes to those after it that have none yet: it is rarely another one. */
    fun setSet(key: Int, index: Int, set: GymSetDto) = change { all ->
        all.map { e ->
            if (e.key != key) return@map e
            val first = set.weightKg != null && e.sets.getOrNull(index)?.weightKg == null
            e.copy(sets = e.sets.mapIndexed { i, s ->
                when {
                    i == index -> set
                    first && i > index && s.weightKg == null -> s.copy(weightKg = set.weightKg)
                    else -> s
                }
            })
        }
    }

    fun removeSet(key: Int, index: Int) = change { all ->
        all.mapNotNull { e -> if (e.key != key) e else e.copy(sets = e.sets.filterIndexed { i, _ -> i != index }).takeIf { it.sets.isNotEmpty() } }
    }

    /** From this set on it was another exercise; its key, to give it a name. */
    fun split(key: Int, index: Int): Int {
        val new = nextKey++
        change { all ->
            all.flatMap { e -> if (e.key != key || index !in 1..e.sets.lastIndex) listOf(e) else listOf(e.copy(sets = e.sets.take(index)), DraftExercise(new, null, e.sets.drop(index))) }
        }
        return new
    }

    fun save() {
        val s = _state.value
        if (!s.canSave) return
        _state.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            val r = gym.save(id, s.exercises.mapNotNull { e -> e.name?.let { GymExerciseDto(it, e.sets) } })
            if (r is Outcome.Success) drafts[id] = null
            _state.update { it.copy(busy = false, saved = r is Outcome.Success, error = (r as? Outcome.Failure)?.error?.userMessage()) }
        }
    }

    private fun change(block: (List<DraftExercise>) -> List<DraftExercise>) {
        if (_state.value.busy) return
        _state.update { it.copy(exercises = block(it.exercises)) }
        drafts[id] = _state.value.exercises
    }

    private companion object {
        const val START_REPS = 10
    }
}

/** A month and how often you were at the gym. */
data class GymMonth(val month: LocalDate, val times: Int)

data class GymState(
    val loading: Boolean = true,
    /** Strength sessions this year. */
    val thisYear: Int = 0,
    /** The last twelve, the one going on last. */
    val months: List<GymMonth> = emptyList(),
    val selected: Int? = null,
    val lifts: List<Lift> = emptyList(),
    /** The newest sessions, with what was written down of each. */
    val latest: List<Pair<ActivitySummary, GymSessionDto?>> = emptyList(),
    val units: UnitSystem = UnitSystem.METRIC,
)

class GymViewModel(
    private val gym: GymRepository,
    activities: ActivityRepository,
    profiles: ProfileRepository,
    private val clock: Clock = ServerClock,
    private val zone: TimeZone = TimeZone.currentSystemDefault(),
    work: CoroutineDispatcher = Dispatchers.Default,
) : ViewModel() {
    private val _state = MutableStateFlow(GymState())
    val state: StateFlow<GymState> = _state.asStateFlow()

    init {
        viewModelScope.launch { profiles.observe().filterNotNull().collect { p -> _state.update { it.copy(units = p.unitSystem) } } }
        viewModelScope.launch {
            combine(activities.observe(Sport.STRENGTH), gym.observe()) { all, logs ->
                val today = clock.now().toLocalDateTime(zone).date
                val days = all.map { ActivityFormat.localStart(it.startAt, it.utcOffsetS, zone).date }
                val now = LocalDate(today.year, today.month, 1)
                val months = (MONTHS - 1 downTo 0).map { back ->
                    val month = now.minus(DatePeriod(months = back))
                    GymMonth(month, days.count { it.year == month.year && it.month == month.month })
                }
                val byId = logs.orEmpty().associateBy { it.activityId }
                GymState(
                    loading = false, thisYear = days.count { it.year == today.year }, months = months, lifts = Gym.lifts(logs.orEmpty(), zone),
                    latest = all.sortedByDescending { it.startAt }.take(LATEST).map { it to byId[it.id] },
                )
            }.flowOn(work).collect { v -> _state.update { v.copy(units = it.units, selected = it.selected) } }
        }
        viewModelScope.launch { gym.refresh() }
    }

    fun select(month: Int) = _state.update { it.copy(selected = month) }

    private companion object {
        const val MONTHS = 12
        const val LATEST = 10
    }
}
