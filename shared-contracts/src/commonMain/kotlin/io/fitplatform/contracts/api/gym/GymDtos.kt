package io.fitplatform.contracts.api.gym

import io.fitplatform.contracts.api.IsoInstantSerializer
import kotlin.time.Instant
import kotlinx.serialization.Serializable

/** One set as it was done. What isn't known is null: a plank has seconds and no [reps], a pull-up no [weightKg]. */
@Serializable
data class GymSetDto(val reps: Int? = null, val weightKg: Double? = null, val seconds: Int? = null)

/** An exercise and its sets, in the order they were done. */
@Serializable
data class GymExerciseDto(val name: String, val sets: List<GymSetDto>)

/** What was lifted in one strength activity, as you wrote it down. */
@Serializable
data class GymSessionDto(
    val activityId: String,
    @Serializable(with = IsoInstantSerializer::class) val startAt: Instant,
    val exercises: List<GymExerciseDto>,
)

/** Every session with a log, newest first. */
@Serializable
data class GymLogDto(val sessions: List<GymSessionDto>)

/** The whole log of one activity, in place of the one before; no exercises takes the log away. */
@Serializable
data class SaveGymSessionRequest(val exercises: List<GymExerciseDto>) {
    companion object {
        const val MAX_EXERCISES = 40
        const val MAX_SETS = 40
        const val MAX_NAME = 40
        const val MAX_REPS = 999
        const val MAX_KG = 1000.0
        const val MAX_SECONDS = 7200
    }
}

/** A set as the watch counted it. */
@Serializable
data class WatchSetDto(
    val seconds: Int,
    /** MEASURED by the watch; it can miscount. */
    val reps: Int? = null,
    /** Only when it was entered on the watch. */
    val weightKg: Double? = null,
    /** What the watch took it for; null when it couldn't tell. */
    val exercise: String? = null,
)

@Serializable
data class WatchSetsDto(val sets: List<WatchSetDto>)
