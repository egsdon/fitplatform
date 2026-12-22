package io.fitplatform.backend.gym

import com.garmin.fit.ExerciseCategory
import com.garmin.fit.FitDecoder
import com.garmin.fit.FitRuntimeException
import com.garmin.fit.SetMesg
import com.garmin.fit.SetType
import io.fitplatform.contracts.api.gym.WatchSetDto
import java.io.ByteArrayInputStream
import kotlin.math.roundToInt

/** The sets a watch wrote into a strength activity's file: how long, and what it counted and took them for. */
object WatchSets {
    /** Empty for a file that can't be read or has none. */
    fun read(fit: ByteArray): List<WatchSetDto> {
        val sets = try {
            FitDecoder().decode(ByteArrayInputStream(fit)).setMesgs
        } catch (_: FitRuntimeException) {
            return emptyList()
        }
        return sets.filter { it.setType == SetType.ACTIVE }.map { set ->
            WatchSetDto(
                seconds = set.duration?.roundToInt() ?: 0,
                reps = set.repetitions?.takeIf { it > 0 },
                weightKg = set.weight?.toDouble()?.takeIf { it > 0 },
                exercise = exercise(set),
            )
        }
    }

    /** The watch lists what it could have been, likeliest first: only the first counts, and only when it is known. */
    private fun exercise(set: SetMesg): String? {
        val category = if (set.numCategory > 0) set.getCategory(0) else null
        if (category == null || category == ExerciseCategory.UNKNOWN || category == ExerciseCategory.INVALID) return null
        NAMES[category]?.let { return it }
        return ExerciseCategory.getStringFromValue(category).takeIf { it.isNotBlank() }?.lowercase()?.replace('_', ' ')?.replaceFirstChar { it.uppercase() }
    }

    /** As the app's own list names them. */
    private val NAMES = mapOf(
        ExerciseCategory.CURL to "Biceps curls",
        ExerciseCategory.LATERAL_RAISE to "Lateral raises",
        ExerciseCategory.ROW to "Rows",
        ExerciseCategory.TRICEPS_EXTENSION to "Triceps extensions",
        ExerciseCategory.PUSH_UP to "Push-ups",
        ExerciseCategory.PULL_UP to "Pull-ups",
        ExerciseCategory.SIT_UP to "Sit-ups",
        ExerciseCategory.DEADLIFT to "Deadlifts",
        ExerciseCategory.SQUAT to "Squats",
        ExerciseCategory.LUNGE to "Lunges",
        ExerciseCategory.CALF_RAISE to "Calf raises",
        ExerciseCategory.HIP_RAISE to "Hip thrusts",
        ExerciseCategory.LEG_CURL to "Leg curls",
        ExerciseCategory.LEG_RAISE to "Leg raises",
        ExerciseCategory.FLYE to "Chest flyes",
        ExerciseCategory.SHRUG to "Shrugs",
        ExerciseCategory.CRUNCH to "Crunches",
    )
}
