package io.fitplatform.shared.home

import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.progress.ProgressDto
import io.fitplatform.contracts.api.streets.TerritoryDto
import io.fitplatform.domain.ServerClock
import io.fitplatform.domain.StreetsRepository
import io.fitplatform.shared.rank.RankBook
import io.fitplatform.shared.rank.RankNow
import io.fitplatform.shared.rank.SeasonBook
import io.fitplatform.shared.rank.SeasonOver
import io.fitplatform.shared.rank.WeekBook
import io.fitplatform.shared.rank.WeekOver
import io.fitplatform.shared.record.RunRecorder
import io.fitplatform.shared.trophies.Trophy
import io.fitplatform.shared.trophies.TrophyBook
import io.fitplatform.shared.trophies.TrophyMath
import io.fitplatform.shared.widget.HomeWidgets
import io.fitplatform.shared.reminders.MorningReminders
import io.fitplatform.shared.reminders.RunNews
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import io.fitplatform.domain.ProgressRepository
import io.fitplatform.contracts.api.progress.RecoveryDto
import io.fitplatform.shared.resources.workout_moved_to
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.calendar.busyDays
import io.fitplatform.shared.uiText
import io.fitplatform.shared.UiText
import io.fitplatform.domain.userMessage
import io.fitplatform.domain.ActivitySummary
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.fitplatform.contracts.api.integration.IntegrationDto
import io.fitplatform.contracts.api.integration.IntegrationStatus
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.domain.ActivityRepository
import io.fitplatform.domain.AppError
import io.fitplatform.domain.CalendarDay
import io.fitplatform.domain.CalendarWeek
import io.fitplatform.domain.IntegrationRepository
import io.fitplatform.domain.OfflineCopies
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.PlanSummary
import io.fitplatform.domain.PlannedWorkout
import io.fitplatform.domain.Profile
import io.fitplatform.domain.ProfileRepository
import io.fitplatform.domain.TrainingRepository
import io.fitplatform.shared.calendar.TrainingFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.todayIn
import kotlin.time.Clock

data class HomeState(
    val today: LocalDate,
    /** This week, from the server or as last saved on this device; null until read, or when never fetched. */
    val week: CalendarWeek? = null,
    /** The week after it, so that Sunday knows about Monday. */
    val nextWeek: CalendarWeek? = null,
    /** The week before this one, while Home looks back on it. */
    val lastWeek: CalendarWeek? = null,
    /** The first week of a plan still to start. */
    val firstWeek: CalendarWeek? = null,
    val currentPlan: PlanSummary? = null,
    /** Whether the calendar has been read at all, saved or fetched: until then, nothing is said about today. */
    val loaded: Boolean = false,
    /** The last fetch failed for want of a connection: what is shown is as last saved. */
    val offline: Boolean = false,
    val units: UnitSystem = UnitSystem.METRIC,
    /** Garmin's connection as last read; null until read, or when it couldn't be. */
    val garmin: IntegrationDto? = null,
    /** The latest activity that recorded where it was, for the map. */
    val lastRun: ActivitySummary? = null,
    /** A workout's file for the watch is being fetched, or a workout moved. */
    val busy: Boolean = false,
    val message: UiText? = null,
    val messageIsError: Boolean = false,
    /** Sleep, HRV and the like, with their weeks, as last fetched or saved; null until then. */
    val progress: ProgressDto? = null,
) {
    val recovery: RecoveryDto? get() = progress?.recovery
    val todayDay: CalendarDay? get() = week?.days?.firstOrNull { it.date == today }

    /** The next planned workout after today, this week or next. */
    val next: PlannedWorkout? get() = (week?.days.orEmpty() + nextWeek?.days.orEmpty()).filter { it.date > today }.flatMap { it.workouts }
        .firstOrNull { TrainingFormat.state(it, today) == io.fitplatform.shared.calendar.WorkoutState.PLANNED }
}

/**
 * Today: what is planned and how the week stands, from the calendar, where the last run was, and Garmin's connection.
 * The saved copy of the calendar shows at once. Opening the app lands here, so this also has the server look for
 * new activities at Garmin.
 */
class HomeViewModel(
    private val profiles: ProfileRepository,
    private val training: TrainingRepository,
    private val integrations: IntegrationRepository,
    private val activities: ActivityRepository,
    private val clock: Clock = ServerClock,
    private val offlineCopies: OfflineCopies = OfflineCopies { },
    private val progress: ProgressRepository? = null,
    private val reminders: MorningReminders? = null,
    private val widgets: HomeWidgets? = null,
    private val news: RunNews? = null,
    trophies: TrophyBook? = null,
    private val yearSeen: YearSeen? = null,
    private val recorder: RunRecorder? = null,
    ranks: RankBook? = null,
    seasons: SeasonBook? = null,
    weeks: WeekBook? = null,
    streets: StreetsRepository? = null,
) : ViewModel() {
    /** Whose the town is, as last looked at; null until something in it is yours. */
    val territory: StateFlow<TerritoryDto?> = streets?.observe()?.map { t -> t?.territory?.takeIf { it.areas.any { a -> a.yours } } }
        ?.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null) ?: MutableStateFlow(null)

    val profile: StateFlow<Profile?> = profiles.observe().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Trophies earned and not seen on their page yet, newest first. */
    val newTrophies: StateFlow<List<Trophy>> = trophies?.let { book -> combine(book.observe(), book.seen) { all, seen -> TrophyMath.unseen(all, seen) } }
        ?.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList()) ?: MutableStateFlow(emptyList())

    /** A higher rank than the last one seen. */
    val climbed: StateFlow<RankNow?> = ranks?.climbed()?.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null) ?: MutableStateFlow(null)

    /** The season that just ended, until its page was opened. */
    val seasonOver: StateFlow<SeasonOver?> = seasons?.news()?.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null) ?: MutableStateFlow(null)

    /** Last week, until its page was opened. */
    val weekOver: StateFlow<WeekOver?> = weeks?.news()?.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null) ?: MutableStateFlow(null)

    /** For the hill of someone without friends. */
    val rank: StateFlow<RankNow?> = ranks?.observe()?.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null) ?: MutableStateFlow(null)

    /** The year's video, ready to watch and not opened yet. */
    val yearReady: StateFlow<YearReady?> = yearSeen?.let { seen ->
        combine(activities.observe(Sport.RUNNING), seen.year) { runs, year -> YearReady.of(runs, zone, clock.todayIn(zone))?.takeIf { it.year != year } }.flowOn(Dispatchers.Default)
    }?.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null) ?: MutableStateFlow(null)

    fun openYear(year: Int) = yearSeen?.see(year)

    private var zone: TimeZone = TimeZone.currentSystemDefault()
    private val _state = MutableStateFlow(HomeState(today = clock.todayIn(zone)))
    val state: StateFlow<HomeState> = _state.asStateFlow()
    private var fetchJob: Job? = null
    private var garminJob: Job? = null

    /** Whether today came from the server, which knows the profile's time zone for sure. */
    private var todayFromServer = false

    init {
        viewModelScope.launch {
            profiles.observe().collect { p ->
                if (p == null) return@collect
                zone = runCatching { TimeZone.of(p.timezone) }.getOrDefault(zone)
                _state.update { s -> s.copy(units = p.unitSystem, today = if (todayFromServer) s.today else clock.todayIn(zone)) }
            }
        }
        viewModelScope.launch { readSaved() }
        viewModelScope.launch { progress?.cached(RECOVERY_WEEKS)?.let { p -> _state.update { s -> if (s.progress == null) s.copy(progress = p) else s } } }
        viewModelScope.launch {
            activities.observe().collect { list -> _state.update { s -> s.copy(lastRun = list.firstOrNull { it.polyline != null }) } }
        }
    }

    fun move(workout: PlannedWorkout, to: LocalDate) {
        if (to == workout.scheduledOn) return
        work {
            when (val r = training.move(workout.id, to, workout.version)) {
                is Outcome.Success -> say(uiText(Res.string.workout_moved_to, TrainingFormat.date(to)))
                is Outcome.Failure -> say(UiText.Plain(r.error.userMessage()), isError = true)
            }
            fetchCalendar()
        }
    }

    /** The days from [from] to [to] with a workout on them, as far as they are saved on this device. */
    suspend fun busyDays(from: LocalDate, to: LocalDate) = training.busyDays(from, to)

    fun dismissMessage() = _state.update { it.copy(message = null) }

    private fun say(text: UiText, isError: Boolean = false) = _state.update { it.copy(message = text, messageIsError = isError) }

    private fun work(block: suspend () -> Unit) {
        if (_state.value.busy) return
        _state.update { it.copy(busy = true, message = null) }
        viewModelScope.launch {
            block()
            _state.update { it.copy(busy = false) }
        }
    }

    fun refresh() {
        viewModelScope.launch { profiles.refresh() }
        fetchJob?.cancel()
        fetchJob = viewModelScope.launch { fetchCalendar() }
        if (garminJob?.isActive != true) garminJob = viewModelScope.launch {
            recorder?.catchUp()
            activities.sync() // the map above shows the last run, also for someone who just signed in
            checkGarmin()
            // Shown here: no note about these runs later.
            news?.seenInApp()
            fetchRecovery()
            // Apart from this job: it may take a while, and the next visit should look at Garmin again meanwhile.
            viewModelScope.launch { offlineCopies.topUp() }
        }
    }

    private suspend fun checkGarmin() {
        val garmin = readGarmin() ?: return
        if (garmin.status != IntegrationStatus.CONNECTED || !garmin.capabilities.activityImport) return
        // A new activity may have completed a planned workout.
        if (activities.fetchFromGarmin()) fetchCalendar()
        readGarmin()
    }

    /** Last night, which the server has just asked Garmin for. At most every few minutes; saved with the Progress tab. */
    private suspend fun fetchRecovery() {
        val repo = progress ?: return
        val now = clock.now()
        if (recoveryAt?.let { now - it < RECOVERY_EVERY } == true) return
        val r = repo.progress(RECOVERY_WEEKS) as? Outcome.Success ?: return
        recoveryAt = now
        _state.update { it.copy(progress = r.value) }
    }

    private var recoveryAt: Instant? = null

    /** Not saved on the device: null when it can't be read, and the line stays as it was. */
    private suspend fun readGarmin(): IntegrationDto? = (integrations.garmin() as? Outcome.Success)?.value
        ?.also { garmin -> _state.update { it.copy(garmin = garmin) } }

    private suspend fun fetchCalendar() {
        val (from, to) = window()
        when (val r = training.refreshCalendar(from, to)) {
            is Outcome.Success -> {
                r.value.today?.let { todayFromServer = true; _state.update { s -> s.copy(today = it) } }
                reminders?.let { viewModelScope.launch { it.refreshQuietly() } }
                widgets?.update()
                _state.update { s ->
                    s.copy(
                        loaded = true,
                        offline = false,
                        week = r.value.weeks.firstOrNull { it.startsOn == TrainingFormat.monday(s.today) } ?: s.week,
                        lastWeek = r.value.weeks.firstOrNull { it.startsOn < TrainingFormat.monday(s.today) },
                        firstWeek = s.firstWeek.takeIf { r.value.currentPlan?.startDate.let { it != null && it > s.today } },
                        nextWeek = r.value.weeks.firstOrNull { it.startsOn > TrainingFormat.monday(s.today) },
                        currentPlan = r.value.currentPlan,
                    )
                }
                r.value.currentPlan?.startDate?.takeIf { it > _state.value.today }?.let { start ->
                    val inside = weekOf(start, r.value.weeks)
                    showFirstWeek(start, inside ?: (training.refreshCalendar(start, start) as? Outcome.Success)?.value?.weeks.let { weekOf(start, it) })
                }
            }
            is Outcome.Failure -> _state.update { it.copy(loaded = true, offline = r.error == AppError.Network) }
        }
    }

    private suspend fun readSaved() {
        val (from, to) = window()
        val saved = training.cachedCalendar(from, to) ?: return
        _state.update { s ->
            // A fetch that finished first is newer.
            if (s.loaded && !s.offline) s else s.copy(
                loaded = true,
                week = saved.weeks.firstOrNull { it.startsOn == TrainingFormat.monday(s.today) },
                lastWeek = saved.weeks.firstOrNull { it.startsOn < TrainingFormat.monday(s.today) },
                nextWeek = saved.weeks.firstOrNull { it.startsOn > TrainingFormat.monday(s.today) },
                currentPlan = saved.currentPlan,
            )
        }
        saved.currentPlan?.startDate?.takeIf { it > _state.value.today }?.let { start -> showFirstWeek(start, weekOf(start, training.cachedCalendar(start, start)?.weeks)) }
    }

    private fun weekOf(day: LocalDate, weeks: List<CalendarWeek>?): CalendarWeek? = weeks?.firstOrNull { it.startsOn == TrainingFormat.monday(day) }

    private fun showFirstWeek(start: LocalDate, week: CalendarWeek?) = _state.update { s -> if (start > s.today && week != null) s.copy(firstWeek = week) else s }

    /** This week and the next; and the one before, while it is looked back on. */
    private fun window(): Pair<LocalDate, LocalDate> {
        val today = _state.value.today
        val monday = TrainingFormat.monday(today)
        return (if (WeekDone.looksBack(today)) monday.minus(DatePeriod(days = 7)) else monday) to monday.plus(DatePeriod(days = 13))
    }

    private companion object {
        /** The shortest Progress range: it has last night like the others. */
        const val RECOVERY_WEEKS = 12
        val RECOVERY_EVERY = 5.minutes
    }
}
