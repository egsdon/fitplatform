package io.fitplatform.shared.gym

import io.fitplatform.contracts.api.gym.GymExerciseDto
import io.fitplatform.contracts.api.gym.GymSessionDto
import io.fitplatform.contracts.api.gym.GymSetDto
import io.fitplatform.contracts.api.gym.WatchSetDto
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/** An exercise while it is being written down; no [name] yet when the watch couldn't tell what it was. */
data class DraftExercise(val key: Int, val name: String?, val sets: List<GymSetDto>)

/** What a lift is measured by: its weight, else its repetitions, else how long it was held. */
enum class LiftBy { WEIGHT, REPS, TIME }

/** The best set of one session. */
data class LiftPoint(val day: LocalDate, val best: GymSetDto)

/** One exercise over the sessions, oldest first. */
data class Lift(val name: String, val by: LiftBy, val points: List<LiftPoint>) {
    val last: LiftPoint get() = points.last()
    val best: LiftPoint get() = points.maxWith { a, b -> Gym.BETTER.compare(a.best, b.best) }
    fun value(p: LiftPoint): Double? = when (by) {
        LiftBy.WEIGHT -> p.best.weightKg
        LiftBy.REPS -> p.best.reps?.toDouble()
        LiftBy.TIME -> p.best.seconds?.toDouble()
    }
}

object Gym {
    /** Heavier is better, then more repetitions, then longer. */
    val BETTER: Comparator<GymSetDto> = compareBy({ it.weightKg ?: 0.0 }, { it.reps ?: 0 }, { it.seconds ?: 0 })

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

    /** Every exercise written down, the one done last first. */
    fun lifts(sessions: List<GymSessionDto>, zone: TimeZone): List<Lift> {
        val byName = linkedMapOf<String, MutableList<LiftPoint>>()
        val called = mutableMapOf<String, String>()
        for (s in sessions.sortedBy { it.startAt }) {
            val day = s.startAt.toLocalDateTime(zone).date
            for ((key, same) in s.exercises.groupBy { it.name.lowercase() }) {
                val best = same.flatMap { it.sets }.maxWithOrNull(BETTER) ?: continue
                called[key] = same.last().name
                byName.getOrPut(key) { mutableListOf() } += LiftPoint(day, best)
            }
        }
        return byName.map { (key, points) ->
            val by = when {
                points.any { it.best.weightKg != null } -> LiftBy.WEIGHT
                points.any { it.best.reps != null } -> LiftBy.REPS
                else -> LiftBy.TIME
            }
            Lift(called.getValue(key), by, points)
        }.sortedWith(compareByDescending<Lift> { it.last.day }.thenByDescending { it.points.size })
    }

    /** As the server names what the watch saw, with the strength days' own exercises. */
    private val USUAL = listOf(
        "Bench press", "Squats", "Deadlifts", "Shoulder press", "Rows", "Pull-ups", "Push-ups", "Biceps curls", "Triceps extensions",
        "Lateral raises", "Romanian deadlifts", "Split squats", "Lunges", "Hip thrusts", "Leg press", "Leg curls", "Leg extensions",
        "Calf raises", "Lat pulldowns", "Chest flyes", "Shrugs", "Leg raises", "Sit-ups", "Crunches", "Plank", "Side plank", "Pogo jumps",
    )
}
