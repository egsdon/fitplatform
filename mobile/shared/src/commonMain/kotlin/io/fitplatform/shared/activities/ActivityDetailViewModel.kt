package io.fitplatform.shared.activities

import androidx.compose.ui.graphics.ImageBitmap
import io.fitplatform.contracts.api.activity.ActivityShoeDto
import io.fitplatform.contracts.api.activity.ShoeDto
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.friends.ReplayDto
import io.fitplatform.contracts.api.gym.GymSessionDto
import io.fitplatform.contracts.api.streets.StreetRunDto
import io.fitplatform.domain.ActivityStoryRepository
import io.fitplatform.domain.FriendGamesRepository
import io.fitplatform.domain.GymRepository
import io.fitplatform.domain.ShoeRepository
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.domain.ActivityDetail
import io.fitplatform.domain.ActivityDetailBundle
import io.fitplatform.domain.ActivityRepository
import io.fitplatform.domain.ActivitySummary
import io.fitplatform.domain.AppError
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.ProfileRepository
import io.fitplatform.domain.StreetsRepository
import io.fitplatform.domain.TownPlayRepository
import io.fitplatform.domain.userMessage
import io.fitplatform.shared.UiText
import io.fitplatform.shared.film.Duel
import io.fitplatform.shared.film.Film
import io.fitplatform.shared.profile.PHOTO_UNREADABLE
import io.fitplatform.shared.record.RunRecorder
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.activity_deleted
import io.fitplatform.shared.resources.activity_offline_nothing
import io.fitplatform.shared.resources.activity_offline_saved
import io.fitplatform.shared.resources.activity_offline_summary_only
import io.fitplatform.shared.resources.duel_failed
import io.fitplatform.shared.resources.duel_impossible
import io.fitplatform.shared.uiText
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ActivityDetailUiState(
    /** The list entry: enough for the header and the main stats before the detail arrives. */
    val summary: ActivitySummary? = null,
    val detail: ActivityDetail? = null,
    val charts: ChartData? = null,
    /** Where it went: the recorded GPS track once the detail is here, else the list entry's simplified line. */
    val route: RouteGeometry? = null,
    /** True until the saved copy has been read; then whatever is known is shown while [refreshing]. */
    val loading: Boolean = true,
    val refreshing: Boolean = false,
    val units: UnitSystem = UnitSystem.METRIC,
    val timezone: String? = null,
    val message: UiText? = null,
    val messageIsError: Boolean = false,
    /** For the run's shoe: every pair, as saved and then from the server. */
    val shoes: List<ShoeDto> = emptyList(),
    /** The activity no longer exists (deleted, possibly on another device). */
    val deleted: Boolean = false,
    /** Every run on the same route, when there are others. */
    val race: RouteRace? = null,
    val duel: DuelState? = null,
    val story: StoryState = StoryState(),
    /** What was lifted, once written down. */
    val gym: GymSessionDto? = null,
    /** What it added to the streets run, if anything. */
    val newStreets: StreetRunDto? = null,
    /** Fetching the run to race; then handed to the recorder: time to go there. */
    val ghostBusy: Boolean = false,
    val ghostReady: Boolean = false,
    val segment: SegmentState = SegmentState(),
    /** Friends who ran a part of the same way. */
    val replays: List<ReplayDto> = emptyList(),
)

/** Sending a picked stretch; [done] once it is a segment. */
data class SegmentState(val busy: Boolean = false, val error: String? = null, val done: Boolean = false)

/** This run against [other], an earlier or later one on its route; [duel] once both recordings are here. */
data class DuelState(val other: ActivitySummary? = null, val duel: Duel? = null, val error: UiText? = null, /** Whose run it is, when it is a friend's. */ val friend: String? = null)

/** Changing the name, note and photos. */
data class StoryState(val busy: Boolean = false, val error: UiText? = null)

class ActivityDetailViewModel(
    private val id: String,
    private val activities: ActivityRepository,
    profiles: ProfileRepository,
    /** Where charts and routes are worked out: thousands of samples, so never on the thread that draws. */
    private val work: CoroutineDispatcher = Dispatchers.Default,
    private val shoeRepo: ShoeRepository? = null,
    private val story: ActivityStoryRepository? = null,
    gym: GymRepository? = null,
    streets: StreetsRepository? = null,
    private val games: FriendGamesRepository? = null,
    private val town: TownPlayRepository? = null,
    private val recorder: RunRecorder? = null,
) : ViewModel() {
    private val _state = MutableStateFlow(ActivityDetailUiState())
    val state: StateFlow<ActivityDetailUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            profiles.observe().collect { p ->
                if (p != null) _state.update { it.copy(units = p.unitSystem, timezone = p.timezone) }
            }
        }
        viewModelScope.launch {
            // The saved copy first, so the screen opens instantly and offline; then the server's.
            val summary = activities.cachedSummary(id)
            val saved = activities.cachedDetail(id)
            val shown = saved?.let { workedOut(it) }
            val route = shown?.route ?: withContext(work) { routeOf(summary?.polyline) }
            _state.update { it.copy(summary = saved?.detail?.summary ?: summary, loading = false, route = route).with(shown) }
            refresh()
        }
        viewModelScope.launch {
            activities.observe().map { all -> all.firstOrNull { it.id == id }?.let { SameRoute.race(it, all) } }
                .flowOn(work).distinctUntilChanged().collect { r -> _state.update { it.copy(race = r) } }
        }
        // A new name, note or photo, from here or another phone.
        viewModelScope.launch {
            activities.observe().map { all -> all.firstOrNull { it.id == id } }.distinctUntilChanged().collect { now ->
                if (now != null) _state.update { s -> if (s.loading) s else s.copy(summary = now, detail = s.detail?.copy(summary = now)) }
            }
        }
        if (streets != null) {
            viewModelScope.launch { streets.observe().collect { t -> _state.update { it.copy(newStreets = t?.runs?.firstOrNull { r -> r.activityId == id }) } } }
            viewModelScope.launch { if (activities.cachedSummary(id)?.let { it.sport == Sport.RUNNING && it.polyline != null } == true) streets.refresh() }
        }
        if (games != null) viewModelScope.launch {
            if (activities.cachedSummary(id)?.let { it.sport == Sport.RUNNING && it.polyline != null } != true) return@launch
            (games.replays(id) as? Outcome.Success)?.let { r -> _state.update { it.copy(replays = r.value.replays) } }
        }
        if (gym != null) {
            viewModelScope.launch { gym.observe().collect { all -> _state.update { it.copy(gym = all?.firstOrNull { g -> g.activityId == id }) } } }
            viewModelScope.launch { if (activities.cachedSummary(id)?.sport == Sport.STRENGTH) gym.refresh() }
        }
        shoeRepo?.let { repo ->
            viewModelScope.launch {
                repo.cached()?.let { saved -> _state.update { it.copy(shoes = saved) } }
                (repo.refresh() as? Outcome.Success)?.let { r -> _state.update { it.copy(shoes = r.value) } }
            }
        }
    }

    /** [done] once the server has them. */
    fun saveStory(name: String, note: String, hidden: Boolean, done: () -> Unit) = change(done) { change(id, name.trim(), note.trim().ifEmpty { null }, hidden) }

    fun addPhoto(picture: ImageBitmap) = change {
        val jpeg = withContext(work) { runCatching { picture.toSend() }.getOrNull() }
        if (jpeg == null) null else addPhoto(id, jpeg)
    }

    fun removePhoto(photo: String) = change { removePhoto(id, photo) }

    fun photoFailed(error: UiText) = _state.update { it.copy(story = StoryState(error = error)) }

    fun editing() = _state.update { it.copy(story = it.story.copy(error = null)) }

    /** One at a time; [block] gives null for a picture that can't be read. */
    private fun change(done: () -> Unit = {}, block: suspend ActivityStoryRepository.() -> Outcome<ActivitySummary>?) {
        val repo = story ?: return
        if (_state.value.story.busy) return
        _state.update { it.copy(story = StoryState(busy = true)) }
        viewModelScope.launch {
            val result = repo.block()
            val error = if (result == null) PHOTO_UNREADABLE else (result as? Outcome.Failure)?.let { UiText.Plain(it.error.userMessage()) }
            _state.update { s ->
                val now = (result as? Outcome.Success)?.value ?: s.summary
                s.copy(story = StoryState(error = error), summary = now, detail = if (now == null) s.detail else s.detail?.copy(summary = now))
            }
            if (error == null) done()
        }
    }

    /** The shoe the run was done in, or none; shown at once, put back if the server says no. */
    fun setShoe(shoeId: String?) {
        val repo = shoeRepo ?: return
        val before = _state.value.detail ?: return
        val picked = shoeId?.let { id -> _state.value.shoes.firstOrNull { it.id == id }?.let { ActivityShoeDto(it.id, it.name) } }
        _state.update { it.copy(detail = before.copy(shoe = picked)) }
        viewModelScope.launch {
            when (val r = repo.setOnActivity(id, shoeId)) {
                is Outcome.Success -> {
                    val shoes = repo.cached()
                    _state.update { s -> s.copy(detail = s.detail?.copy(shoe = r.value), shoes = shoes ?: s.shoes) }
                }
                is Outcome.Failure -> _state.update { s -> s.copy(detail = s.detail?.copy(shoe = before.shoe), message = UiText.Plain(r.error.userMessage()), messageIsError = true) }
            }
        }
    }

    /** On open and on pull-to-refresh. */
    fun refresh() {
        if (_state.value.refreshing || _state.value.deleted) return
        _state.update { it.copy(refreshing = true) }
        viewModelScope.launch {
            val result = activities.refreshDetail(id)
            val shown = (result as? Outcome.Success)?.let { workedOut(it.value) }
            _state.update { s ->
                when (result) {
                    is Outcome.Success -> s.copy(
                        summary = result.value.detail.summary,
                        refreshing = false,
                        message = null,
                    ).with(shown)
                    is Outcome.Failure -> when (result.error) {
                        AppError.NotFound -> s.copy(refreshing = false, deleted = true, message = DELETED, messageIsError = true)
                        AppError.Network -> s.copy(
                            refreshing = false,
                            message = when {
                                s.detail != null -> OFFLINE_SAVED
                                s.summary != null -> OFFLINE_SUMMARY_ONLY
                                else -> OFFLINE_NOTHING
                            },
                            messageIsError = s.detail == null,
                        )
                        else -> s.copy(refreshing = false, message = UiText.Plain(result.error.userMessage()), messageIsError = true)
                    }
                }
            }
        }
    }

    /** Races this run against [other]: the saved recording, or the server's. */
    fun raceAgainst(other: ActivitySummary) {
        _state.update { it.copy(duel = DuelState(other)) }
        viewModelScope.launch {
            val fetched = activities.cachedDetail(other.id)?.takeIf { it.streams != null }?.let { Outcome.Success(it) } ?: activities.refreshDetail(other.id)
            val s = _state.value
            val duel = (fetched as? Outcome.Success)?.value?.let { withContext(work) { Duel.of(film(s.charts, s.summary), film(charts(it), other)) } }
            val error = if (duel != null) null else if (fetched is Outcome.Failure) DUEL_FAILED else DUEL_IMPOSSIBLE
            _state.update { if (it.duel?.other?.id == other.id) it.copy(duel = DuelState(other, duel, error)) else it }
        }
    }

    /** You and a friend as two dots, both setting off at once. */
    fun replay(r: ReplayDto) {
        _state.update { it.copy(duel = DuelState(friend = r.name)) }
        viewModelScope.launch {
            val duel = withContext(work) { Duel.of(Film.of(decodePolyline(r.yours.line), r.yours.seconds), Film.of(decodePolyline(r.theirs.line), r.theirs.seconds)) }
            _state.update { if (it.duel?.friend == r.name) it.copy(duel = DuelState(duel = duel, error = if (duel == null) DUEL_IMPOSSIBLE else null, friend = r.name)) else it }
        }
    }

    /** The next recording races your fastest run on this route: this one, when it is the only one. */
    fun raceBest() {
        val games = games ?: return
        if (_state.value.ghostBusy) return
        _state.update { it.copy(ghostBusy = true, message = null) }
        viewModelScope.launch {
            val r = games.ownGhost(_state.value.race?.runs?.first()?.id ?: id)
            if (r is Outcome.Success) recorder?.race(r.value)
            _state.update {
                if (r is Outcome.Failure) it.copy(ghostBusy = false, message = UiText.Plain(r.error.userMessage()), messageIsError = true)
                else it.copy(ghostBusy = false, ghostReady = true)
            }
        }
    }

    fun ghostSeen() = _state.update { it.copy(ghostReady = false) }

    fun makeSegment(fromS: Int, toS: Int) {
        val town = town ?: return
        if (_state.value.segment.busy) return
        _state.update { it.copy(segment = SegmentState(busy = true)) }
        viewModelScope.launch {
            val r = town.pick(id, fromS, toS)
            val error = (r as? Outcome.Failure)?.error
            _state.update { it.copy(segment = SegmentState(error = (error as? AppError.Validation)?.fieldErrors?.values?.firstOrNull() ?: error?.userMessage(), done = error == null)) }
        }
    }

    fun segmentSeen() = _state.update { it.copy(segment = SegmentState()) }

    fun endRace() = _state.update { it.copy(duel = null) }

    private fun film(charts: ChartData?, run: ActivitySummary?): Film? = if (charts == null || run == null) null else Film.of(charts, run)

    private fun charts(bundle: ActivityDetailBundle): ChartData? = bundle.streams?.let { Charts.build(it, bundle.detail.summary.sport) }

    fun dismissMessage() = _state.update { it.copy(message = null) }

    private class WorkedOut(val detail: ActivityDetail, val charts: ChartData?, val route: RouteGeometry?)

    private suspend fun workedOut(bundle: ActivityDetailBundle) = withContext(work) {
        val charts = charts(bundle)
        val recorded = charts?.route?.takeIf { it.isNotEmpty() }
        WorkedOut(bundle.detail, charts, if (recorded != null) RouteGeometry.of(recorded) else routeOf(bundle.detail.summary.polyline))
    }

    private fun routeOf(polyline: String?): RouteGeometry? = polyline?.let { RouteGeometry.of(decodePolyline(it)) }

    private fun ActivityDetailUiState.with(shown: WorkedOut?): ActivityDetailUiState =
        if (shown == null) this else copy(detail = shown.detail, charts = shown.charts, route = shown.route)

    companion object {
        val OFFLINE_SAVED: UiText = uiText(Res.string.activity_offline_saved)
        val OFFLINE_SUMMARY_ONLY: UiText = uiText(Res.string.activity_offline_summary_only)
        val OFFLINE_NOTHING: UiText = uiText(Res.string.activity_offline_nothing)
        val DUEL_FAILED: UiText = uiText(Res.string.duel_failed)
        val DUEL_IMPOSSIBLE: UiText = uiText(Res.string.duel_impossible)
        val DELETED: UiText = uiText(Res.string.activity_deleted)
    }
}
