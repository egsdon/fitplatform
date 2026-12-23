package io.fitplatform.shared.trophies

import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.domain.ActivityRepository
import io.fitplatform.domain.ProfileRepository
import io.fitplatform.domain.ReminderSettings
import io.fitplatform.domain.StreetsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.datetime.TimeZone

/** The trophies of the runs on this phone, and which of them were seen on their page. */
class TrophyBook(
    private val activities: ActivityRepository,
    private val profiles: ProfileRepository,
    private val settings: ReminderSettings,
    private val zone: () -> TimeZone = { TimeZone.currentSystemDefault() },
    private val streets: StreetsRepository? = null,
) {
    private val _seen = MutableStateFlow(settings.trophiesSeen())

    /** Names of the trophies seen on their page. */
    val seen: StateFlow<Set<String>> = _seen.asStateFlow()

    /** Every trophy, earned or not, worked out again as runs come in. */
    fun observe(): Flow<List<Trophy>> = combine(
        activities.observe(Sport.RUNNING),
        profiles.observe().map { it?.unitSystem ?: UnitSystem.METRIC }.distinctUntilChanged(),
        streets?.observe() ?: flowOf(null),
    ) { runs, units, town -> TrophyMath.all(runs, zone(), units, town) }.flowOn(Dispatchers.Default)

    /** The town as it is now: a run may have added streets since it was last fetched. */
    suspend fun refreshTown() { streets?.refresh() }

    /** The page showed [trophies]: those earned are no longer new. */
    fun see(trophies: List<Trophy>) {
        val earned = trophies.filter { it.earned }.map { it.kind.name }.toSet()
        if (earned.isEmpty() || _seen.value.containsAll(earned)) return
        _seen.update { it + earned }
        settings.seeTrophies(_seen.value)
    }

    /** Signed out: the next account's trophies are all new. */
    fun forget() {
        _seen.value = emptySet()
        settings.seeTrophies(emptySet())
    }
}
