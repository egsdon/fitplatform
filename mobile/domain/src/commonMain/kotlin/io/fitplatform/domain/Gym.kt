package io.fitplatform.domain

import io.fitplatform.contracts.api.gym.GymExerciseDto
import io.fitplatform.contracts.api.gym.GymSessionDto
import io.fitplatform.contracts.api.gym.WatchSetDto
import kotlinx.coroutines.flow.Flow

/** What was lifted in each strength activity, as the user wrote it down. Kept on this phone too, for offline. */
interface GymRepository {
    /** Every session with a log, newest first, as this phone last knew them; null before the first time. */
    fun observe(): Flow<List<GymSessionDto>?>

    suspend fun refresh(): Outcome<Unit>

    /** The activity's whole log; none of them takes it away. */
    suspend fun save(activityId: String, exercises: List<GymExerciseDto>): Outcome<Unit>

    /** The sets the watch counted, in order. */
    suspend fun watchSets(activityId: String): Outcome<List<WatchSetDto>>
}
