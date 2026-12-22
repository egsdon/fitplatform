package io.fitplatform.backend.coach.proposal

import io.fitplatform.backend.coach.SnapshotFacts
import io.fitplatform.backend.training.engine.PlanGenerator
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.coach.AthleteSnapshotDto
import io.fitplatform.contracts.api.coach.CoachAnswer
import io.fitplatform.contracts.api.coach.Provenance
import io.fitplatform.contracts.api.coach.ProposedChange
import io.fitplatform.contracts.api.plan.ScheduledWorkoutDto
import io.fitplatform.contracts.api.plan.ScheduledWorkoutKind
import io.fitplatform.contracts.api.plan.ScheduledWorkoutStatus
import io.fitplatform.contracts.api.plan.TrainingPhase
import io.fitplatform.contracts.api.plan.WorkoutRole
import io.fitplatform.contracts.workout.EstimateContext
import io.fitplatform.contracts.workout.WorkoutDefinition
import io.fitplatform.contracts.workout.WorkoutEstimate
import io.fitplatform.contracts.workout.WorkoutEstimator
import io.fitplatform.contracts.workout.WorkoutValidation
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import kotlinx.serialization.Serializable
import kotlin.math.max
import kotlin.math.roundToInt

/** A rule an answer broke. [change] is the index of the change it is about, or null for the answer as a whole. */
data class Violation(val change: Int?, val rule: String, val message: String)

/** The calendar around a review, for [ProposalGuard]. */
class GuardInput(
    val today: LocalDate,
    val snapshot: AthleteSnapshotDto,
    /** Every workout from the Monday of last week to the end of [ProposalGuard.windowEnd], done and skipped ones included. */
    val workouts: List<ScheduledWorkoutDto>,
    /** The phase of each week of the current plan, by its Monday. */
    val phases: Map<LocalDate, TrainingPhase>,
    /** The first and last day of each plan a workout belongs to, by plan id. */
    val plans: Map<String, ClosedRange<LocalDate>>,
) {
    val maxHr: Int? = snapshot.heart.maxHr.value?.roundToInt()
    val thresholdPaceSecondsPerKm: Int? = snapshot.running.thresholdPaceSecondsPerKm.value?.roundToInt()

    /** For estimating a new workout's time; the pace by zone isn't in the snapshot, so distance steps need a pace target. */
    val context = EstimateContext(maxHr = maxHr)
}

/** What a week may hold after a proposal; given to the model, and what [ProposalGuard] holds it to. */
@Serializable
data class WeekLimits(
    val startsOn: LocalDate,
    val phase: TrainingPhase?,
    val plannedSeconds: Int,
    val maxSeconds: Int,
    val maxSingleRunSeconds: Int,
    val hardSessions: Int,
    val maxHardSessions: Int,
    val restDays: Int,
)

/**
 * The training rules every proposal is held to, whoever wrote it. A proposal may change the coming days only
 * (today to the end of next week), and only planned workouts, never a race. And it may not make a week worse than
 * it was planned on any of these:
 * - **Volume:** a week's running time grows to at most [GROWTH] × your recent weekly average (measured, the last
 *   four full weeks). In a recovery, taper or race week it doesn't grow at all.
 * - **Long run:** no new or changed run longer than the week's longest, or than the plan would let follow your
 *   longest recent run ([PlanGenerator.longestNext]). In a recovery, taper or race week, not longer than the week's longest.
 * - **Hard sessions:** at most [MAX_HARD] a week (threshold or faster, see [WorkoutIntensity]); none added in a base,
 *   recovery, taper or race week.
 * - **Recovery:** no more back-to-back days of demanding sessions (hard, long or a race) than before, and every week
 *   keeps a rest day if it had one.
 *
 * The limits are the plan engine's own ([PlanGenerator]). A proposal that breaks a rule is rejected as a whole.
 */
object ProposalGuard {
    const val MAX_CHANGES = 10
    const val SUMMARY_MAX = 1200
    const val REASON_MAX = 300
    const val MAX_CITATIONS = 30
    const val GROWTH = PlanGenerator.MAX_GROWTH
    const val MAX_HARD = 2
    const val RECENT_WEEKS = 4

    /** A replacement of a long run stays a long run while it keeps this share of its time. */
    const val LONG_KEPT = 0.75

    private val EASING = setOf(TrainingPhase.RECOVERY, TrainingPhase.TAPER, TrainingPhase.RACE)
    private val NO_NEW_HARD = EASING + TrainingPhase.BASE

    /** The last day a proposal may change: the Sunday of next week. */
    fun windowEnd(today: LocalDate): LocalDate = PlanGenerator.monday(today).plus(13, DateTimeUnit.DAY)

    /** Estimates a new definition as the guard counts it. */
    fun estimate(definition: WorkoutDefinition, input: GuardInput): WorkoutEstimate = WorkoutEstimator.estimate(definition, input.context)

    fun limits(input: GuardInput): List<WeekLimits> {
        val slots = slots(input.workouts, input)
        val first = PlanGenerator.monday(input.today)
        return listOf(first, first.plus(7, DateTimeUnit.DAY)).map { m -> week(m, slots, input) }
    }

    fun check(answer: CoachAnswer, input: GuardInput): List<Violation> = checkText(answer, input) + checkChanges(answer.changes, input)

    /** What the answer says: a summary, and facts cited that are in the snapshot and known. */
    fun checkText(answer: CoachAnswer, input: GuardInput): List<Violation> {
        val violations = mutableListOf<Violation>()
        fun add(change: Int?, rule: String, message: String) {
            violations += Violation(change, rule, message)
        }
        if (answer.summary.isBlank()) add(null, "SUMMARY", "Say what you found, in a sentence or more.")
        if (answer.summary.length > SUMMARY_MAX) add(null, "SUMMARY", "Keep the summary within $SUMMARY_MAX characters.")
        if (answer.citations.size > MAX_CITATIONS) add(null, "CITATIONS", "Cite at most $MAX_CITATIONS facts.")
        val facts = SnapshotFacts.of(input.snapshot)
        val missing = input.snapshot.missing.map { it.path }.toSet()
        answer.citations.distinct().forEach { path ->
            val fact = facts[path]
            when {
                path in missing || fact?.provenance == Provenance.MISSING ->
                    add(null, "CITES_MISSING", "$path is missing: list it in unknowns rather than citing it.")
                fact == null -> add(null, "UNKNOWN_FACT", "$path is not a fact in the snapshot.")
            }
        }
        answer.unknowns.distinct().filter { it !in missing }.forEach { add(null, "NOT_MISSING", "$it is not missing from the snapshot.") }
        answer.changes.forEachIndexed { i, change ->
            if (change.reason.isBlank()) add(i, "REASON", "Give the reason for this change.")
            if (change.reason.length > REASON_MAX) add(i, "REASON", "Keep a reason within $REASON_MAX characters.")
        }
        return violations
    }

    /** What it changes: real, planned workouts in the coming days, and the training rules for the weeks they're in. */
    fun checkChanges(changes: List<ProposedChange>, input: GuardInput): List<Violation> {
        val violations = mutableListOf<Violation>()
        fun add(change: Int?, rule: String, message: String) {
            violations += Violation(change, rule, message)
        }
        if (changes.size > MAX_CHANGES) add(null, "TOO_MANY", "Propose at most $MAX_CHANGES changes.")
        val end = windowEnd(input.today)
        val window = input.today..end
        val byId = input.workouts.associateBy { it.id }
        val seen = mutableSetOf<String>()
        changes.forEachIndexed { i, change ->
            val id = when (change) {
                is ProposedChange.Move -> change.workoutId
                is ProposedChange.Replace -> change.workoutId
                is ProposedChange.Skip -> change.workoutId
                is ProposedChange.Add -> null
            }
            val workout = id?.let { byId[it] }
            if (id != null) {
                when {
                    workout == null -> add(i, "UNKNOWN_WORKOUT", "There's no workout $id in the calendar you were given.")
                    !seen.add(id) -> add(i, "TWICE", "Change workout $id once at most.")
                    workout.kind == ScheduledWorkoutKind.RACE -> add(i, "RACE_FIXED", "The race stays as it is.")
                    workout.status != ScheduledWorkoutStatus.PLANNED -> add(i, "NOT_PLANNED", "Workout $id is ${workout.status}: only planned workouts change.")
                    workout.scheduledOn !in window -> add(i, "OUTSIDE_WINDOW", "Change only workouts from ${input.today} to $end.")
                }
            }
            when (change) {
                is ProposedChange.Move -> if (workout != null) {
                    val bounds = workout.planId?.let { input.plans[it] }
                    when {
                        change.to == workout.scheduledOn -> add(i, "SAME_DAY", "Moving it to the day it's on changes nothing.")
                        change.to !in window -> add(i, "OUTSIDE_WINDOW", "Move it to a day from ${input.today} to $end.")
                        bounds != null && change.to !in bounds -> add(i, "OUTSIDE_PLAN", "Keep it within the plan: ${bounds.start} to ${bounds.endInclusive}.")
                    }
                }
                is ProposedChange.Replace -> {
                    if (workout != null && change.definition.sport != workout.definition.sport) {
                        add(i, "SPORT", "Replace a ${workout.definition.sport} workout with a ${workout.definition.sport} workout.")
                    }
                    definition(i, change.definition, input, ::add)
                }
                is ProposedChange.Add -> {
                    if (change.on !in window) add(i, "OUTSIDE_WINDOW", "Add it on a day from ${input.today} to $end.")
                    if (change.definition.sport != Sport.RUNNING) add(i, "SPORT", "Add runs only.")
                    definition(i, change.definition, input, ::add)
                }
                is ProposedChange.Skip -> Unit
            }
        }
        // The week rules need a sound proposal to measure.
        if (violations.isNotEmpty()) return violations

        val before = slots(input.workouts, input)
        val after = apply(before, changes, input)
        val touched = changes.flatMap { change ->
            when (change) {
                is ProposedChange.Move -> listOfNotNull(byId[change.workoutId]?.scheduledOn, change.to)
                is ProposedChange.Replace -> listOfNotNull(byId[change.workoutId]?.scheduledOn)
                is ProposedChange.Skip -> listOfNotNull(byId[change.workoutId]?.scheduledOn)
                is ProposedChange.Add -> listOf(change.on)
            }
        }.map { PlanGenerator.monday(it) }.distinct().sorted()

        for (m in touched) {
            val limits = week(m, before, input)
            val days = m..m.plus(6, DateTimeUnit.DAY)
            val inWeek = after.filter { it.on in days }
            val seconds = inWeek.filterNot { it.race }.sumOf { it.seconds }
            if (seconds > limits.maxSeconds) {
                add(null, "VOLUME", "The week of $m would have ${minutes(seconds)} of running: at most ${minutes(limits.maxSeconds)} (planned ${minutes(limits.plannedSeconds)}).")
            }
            inWeek.filter { it.change != null && !it.race && it.seconds > limits.maxSingleRunSeconds }.forEach {
                add(it.change, "LONG_RUN", "A run of ${minutes(it.seconds)} in the week of $m: at most ${minutes(limits.maxSingleRunSeconds)}.")
            }
            val hard = inWeek.count { it.hard }
            if (hard > limits.maxHardSessions) {
                add(null, "HARD_SESSIONS", "The week of $m would have $hard hard sessions: at most ${limits.maxHardSessions}.")
            }
            val rest = 7 - inWeek.map { it.on }.distinct().size
            if (rest < minOf(limits.restDays, 1)) add(null, "REST_DAY", "Keep a rest day in the week of $m.")
        }
        val backToBack = { slots: List<Slot> -> slots.filter { it.demanding }.map { it.on }.toSet().let { d -> d.count { it.plus(1, DateTimeUnit.DAY) in d } } }
        if (backToBack(after) > backToBack(before)) {
            add(null, "BACK_TO_BACK", "Leave a day between demanding sessions (hard, long or a race): this adds a back-to-back pair.")
        }
        return violations
    }

    private fun definition(i: Int, definition: WorkoutDefinition, input: GuardInput, add: (Int?, String, String) -> Unit) {
        WorkoutValidation.validate(definition).forEach { add(i, "DEFINITION", "definition.${it.field}: ${it.message}") }
        if (estimate(definition, input).durationSeconds == null) {
            add(i, "NO_DURATION", "Give its steps a time, or a distance with a pace target, so its length is known.")
        }
    }

    /** A workout that counts, as the rules see it; [change] is the index of the change that made or moved it. */
    private data class Slot(val id: String?, val on: LocalDate, val seconds: Int, val hard: Boolean, val long: Boolean, val race: Boolean, val change: Int? = null) {
        val demanding: Boolean get() = hard || long || race
    }

    private fun slots(workouts: List<ScheduledWorkoutDto>, input: GuardInput): List<Slot> =
        workouts.filter { it.status != ScheduledWorkoutStatus.SKIPPED }.map { w ->
            val race = w.kind == ScheduledWorkoutKind.RACE || w.role == WorkoutRole.RACE
            val hard = w.role == WorkoutRole.THRESHOLD || w.role == WorkoutRole.INTERVALS ||
                (w.role == null && !race && WorkoutIntensity.isHard(w.definition, input.maxHr, input.thresholdPaceSecondsPerKm))
            Slot(w.id, w.scheduledOn, w.estimate.durationSeconds ?: 0, hard, w.role == WorkoutRole.LONG, race)
        }

    private fun apply(slots: List<Slot>, changes: List<ProposedChange>, input: GuardInput): List<Slot> {
        val result = slots.toMutableList()
        changes.forEachIndexed { i, change ->
            fun at(id: String) = result.indexOfFirst { it.id == id }
            fun hard(d: WorkoutDefinition) = WorkoutIntensity.isHard(d, input.maxHr, input.thresholdPaceSecondsPerKm)
            when (change) {
                is ProposedChange.Move -> at(change.workoutId).let { result[it] = result[it].copy(on = change.to, change = i) }
                is ProposedChange.Skip -> at(change.workoutId).let { result.removeAt(it) }
                is ProposedChange.Replace -> at(change.workoutId).let {
                    val old = result[it]
                    val seconds = estimate(change.definition, input).durationSeconds ?: 0
                    result[it] = old.copy(seconds = seconds, hard = hard(change.definition), long = old.long && seconds >= LONG_KEPT * old.seconds, change = i)
                }
                is ProposedChange.Add -> result += Slot(
                    null, change.on, estimate(change.definition, input).durationSeconds ?: 0, hard(change.definition), long = false, race = false, change = i,
                )
            }
        }
        return result
    }

    private fun week(monday: LocalDate, slots: List<Slot>, input: GuardInput): WeekLimits {
        val days = monday..monday.plus(6, DateTimeUnit.DAY)
        val inWeek = slots.filter { it.on in days }
        val phase = input.phases[monday]
        val planned = inWeek.filterNot { it.race }.sumOf { it.seconds }
        val longest = inWeek.filterNot { it.race }.maxOfOrNull { it.seconds } ?: 0
        val easing = phase in EASING
        val recent = recentWeeklySeconds(input.snapshot)
        val recentLongest = input.snapshot.running.longestRunSeconds.takeIf { it.provenance == Provenance.MEASURED }?.value?.roundToInt()
        val hard = inWeek.count { it.hard }
        return WeekLimits(
            startsOn = monday,
            phase = phase,
            plannedSeconds = planned,
            maxSeconds = if (easing || recent == null) planned else max(planned, (recent * GROWTH).roundToInt()),
            maxSingleRunSeconds = if (easing || recentLongest == null) longest else max(longest, PlanGenerator.longestNext(recentLongest)),
            hardSessions = hard,
            maxHardSessions = if (phase in NO_NEW_HARD) hard else max(hard, MAX_HARD),
            restDays = 7 - inWeek.map { it.on }.distinct().size,
        )
    }

    /** Mean measured running time of the last [RECENT_WEEKS] full weeks; null when none was measured. */
    fun recentWeeklySeconds(snapshot: AthleteSnapshotDto): Double? =
        snapshot.running.weeks.dropLast(1).takeLast(RECENT_WEEKS)
            .mapNotNull { w -> w.seconds.takeIf { it.provenance == Provenance.MEASURED }?.value }
            .takeIf { it.isNotEmpty() }?.average()

    private fun minutes(seconds: Int) = "${(seconds / 60.0).roundToInt()} min"
}
