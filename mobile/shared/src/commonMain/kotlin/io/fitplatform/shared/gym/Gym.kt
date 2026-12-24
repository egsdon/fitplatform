package io.fitplatform.shared.gym

import io.fitplatform.contracts.api.gym.GymExerciseDto
import io.fitplatform.contracts.api.gym.GymSessionDto
import io.fitplatform.contracts.api.gym.GymSetDto
import io.fitplatform.contracts.api.gym.WatchSetDto
import kotlin.time.Instant

/** An exercise while it is being written down; no [name] yet when the watch couldn't tell what it was. */
data class DraftExercise(val key: Int, val name: String?, val sets: List<GymSetDto>)

object Gym {
    /** The watch's sets as a start: those of one exercise in a row together, as nobody writes a name down twice. */
    fun draft(sets: List<WatchSetDto>): List<DraftExercise> {
        val out = mutableListOf<DraftExercise>()
        for (s in sets) {
            // How long a set of repetitions took isn't what was done.
            val set = if (s.reps != null) GymSetDto(s.reps, s.weightKg) else GymSetDto(null, s.weightKg, s.seconds.takeIf { it > 0 } ?: continue)
            val open = out.lastOrNull()
            if (open != null && open.name == s.exercise) out[out.lastIndex] = open.copy(sets = open.sets + set)
            else out += DraftExercise(out.size, s.exercise, listOf(set))
        }
        return out
    }

    /** What was lifted the last time before [before], per exercise in lower case. */
    fun lastTimes(sessions: List<GymSessionDto>, before: Instant): Map<String, List<GymSetDto>> {
        val out = mutableMapOf<String, List<GymSetDto>>()
        for (s in sessions.filter { it.startAt < before }.sortedByDescending { it.startAt }) {
            for (e in s.exercises) out.getOrPut(e.name.lowercase()) { e.sets }
        }
        return out
    }

    /** The names used so far, latest first, then the usual exercises. */
    fun names(sessions: List<GymSessionDto>): List<String> =
        (sessions.sortedByDescending { it.startAt }.flatMap { s -> s.exercises.map(GymExerciseDto::name) } + USUAL).distinctBy { it.lowercase() }

    /** As the server names what the watch saw, with the strength days' own exercises. */
    private val USUAL = listOf(
        "Bench press", "Squats", "Deadlifts", "Shoulder press", "Rows", "Pull-ups", "Push-ups", "Biceps curls", "Triceps extensions",
        "Lateral raises", "Romanian deadlifts", "Split squats", "Lunges", "Hip thrusts", "Leg press", "Leg curls", "Leg extensions",
        "Calf raises", "Lat pulldowns", "Chest flyes", "Shrugs", "Leg raises", "Sit-ups", "Crunches", "Plank", "Side plank", "Pogo jumps",
    )
}
