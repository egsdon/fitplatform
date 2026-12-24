package io.fitplatform.backend.training.engine

import io.fitplatform.contracts.api.plan.PlanFocus
import io.fitplatform.contracts.api.error.FieldError
import io.fitplatform.contracts.workout.EstimateContext
import io.fitplatform.contracts.workout.StepDuration
import io.fitplatform.contracts.workout.StepIntent
import io.fitplatform.contracts.workout.WorkoutDefinition
import io.fitplatform.contracts.workout.WorkoutEstimator
import io.fitplatform.contracts.workout.WorkoutStep
import io.fitplatform.contracts.workout.WorkoutText
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The deterministic periodization engine: the same inputs always give the same plan, with no AI involved. It is
 * the safety net under the coach (Phase 6), which may adjust a plan only within the limits enforced here.
 *
 * - **Weeks** run Monday to Sunday. Race plans end with a taper of [PlanGoal.taperWeeks] (the race week included);
 *   the weeks before it are base (about 40 %), build (35 %, at most [MAX_BUILD_WEEKS]) and peak (25 %, at most
 *   [MAX_PEAK_WEEKS]). General fitness is base then build.
 * - **Recovery weeks** come every fourth week, counted back from the taper, so the last three weeks before it build
 *   to the peak: three loading weeks to one recovery week. Never the first week.
 * - **Volume** is running time. It starts at the current weekly volume (at least [MIN_START_WEEKLY]) and each loading
 *   week aims [GROWTH] above the most done in any week so far, never more than [MAX_GROWTH], up to the goal's cap
 *   (or the current volume, if that is higher). A recovery week is [RECOVERY_FACTOR] of the most so far. The taper
 *   steps down from the biggest week planned to [RACE_WEEK_FACTOR] of it in race week, and never goes back up.
 * - **Long run** on the chosen day, a larger part of the week the longer the race ([longShare]); at most a tenth, or
 *   [LONG_MIN_STEP], longer than the longest of the [LONG_WINDOW_DAYS] days before it (Schuster Brandt Frandsen et
 *   al., 2025: more than that went with more injuries); within the goal's cap, and [LONG_MAX_METERS] where the easy
 *   pace is known. A fifth shorter in a recovery
 *   week, and 70 % then 55 % of the longest in the taper. Easy runs stay under [EASY_OF_LONG] of the long run and [EASY_MAX].
 * - **Hard sessions** go from general to like the race: hills and short tempo in base (never the first week),
 *   threshold and intervals in build, the race's own pace at the peak. For 5K and 10K that is in repeats; for the half
 *   and the marathon it is mostly the end of every other long run, and that week has one other hard session at most.
 *   None in recovery weeks (strides instead, when paces are known). One in the taper, and a short one three to five
 *   days before the race: the taper cuts time, not speed (Bosquet et al., 2007).
 * - **How much:** at most runs per week minus two hard sessions, never over two, and [HARD_SHARE] of the week with
 *   warm-up and cool-down. Threshold work is 10 % of the week, intervals 8 %, hills 5 %; all fast running together at
 *   most [FAST_SHARE], so about four fifths stay easy.
 * - **Days:** never on a rest day. Hard sessions go on the days furthest from the long run and from each other;
 *   easy runs fill the rest, in 5-minute steps, and are dropped, nearest the long run first, if the week is too small
 *   for 20 minutes each.
 *
 * What someone wants from the plan chooses among these rules, and never past them: [PlanShape].
 *
 * Everything is rounded down to 5 minutes, so a plan never asks for more than these rules allow.
 */
object PlanGenerator {
    /** The most weeks without a race. */
    const val MAX_WEEKS = 24

    /** The most weeks to a race: a target far from today's fitness needs most of a year. */
    const val MAX_RACE_WEEKS = 52

    /** However long the plan, its last part is no longer than in one of 24 weeks: the rest is base. */
    const val MAX_BUILD_WEEKS = 8
    const val MAX_PEAK_WEEKS = 6
    const val MIN_RUN_DAYS = 3
    const val MAX_RUN_DAYS = 6
    const val GROWTH = 1.08
    const val MAX_GROWTH = 1.10
    const val RECOVERY_FACTOR = 0.7
    const val RACE_WEEK_FACTOR = 0.4
    const val EASY_OF_LONG = 0.75
    const val HARD_SHARE = 0.5
    const val LONG_GROWTH = 1.10
    const val LONG_MIN_STEP = 5 * 60
    const val LONG_WINDOW_DAYS = 30
    const val RECOVERY_LONG = 0.8
    const val EASY_MAX = 90 * 60
    const val LONG_MAX_METERS = 32_000
    const val FAST_SHARE = 0.22
    const val FAST_SHARE_WITH_LONG = 0.28
    const val MIN_LONG = 30 * 60
    const val MIN_RUN = 20 * 60
    const val RACE_WEEK_RUN_MAX = 40 * 60
    const val MIN_START_WEEKLY = 90 * 60
    const val MAX_WEEKLY = 20 * 3600
    const val MAX_LONGEST = 6 * 3600
    const val THRESHOLD_SHARE = 0.10
    const val INTERVAL_SHARE = 0.08
    const val THRESHOLD_MIN = 10 * 60
    const val THRESHOLD_MAX = 40 * 60
    const val INTERVAL_WORK_MIN = 6 * 60
    const val INTERVAL_WORK_MAX = 20 * 60
    const val HILL_SHARE = 0.05

    /** Race pace between 2:30 and 12:00 per km. */
    const val FASTEST_GOAL_PACE = 150
    const val SLOWEST_GOAL_PACE = 720

    private val TAPER_FACTORS = mapOf(0 to emptyList(), 1 to listOf(0.7), 2 to listOf(0.8, 0.6))

    /** The longest a run may be after [longest] seconds as the longest of the last [LONG_WINDOW_DAYS] days. */
    fun longestNext(longest: Int): Int = max(longest + LONG_MIN_STEP, (longest * LONG_GROWTH).toInt())

    /** The long run in a taper, as a part of the longest: a little over half of it a week before the race, 70 % two weeks before. */
    private fun taperLong(weeksBefore: Int): Double = if (weeksBefore <= 1) 0.55 else 0.70

    /** The long run's part of a week with [runs] runs: marathon plans give it up to half of a small week, 5K plans two fifths. */
    fun longShare(goal: PlanGoal, runs: Int): Double = when (goal) {
        PlanGoal.MARATHON -> min(0.50, 2.5 / (runs + 1))
        PlanGoal.HALF_MARATHON -> min(0.45, 2.25 / (runs + 1))
        else -> min(0.40, 2.0 / (runs + 1))
    }

    fun validate(inputs: PlanInputs): List<FieldError> = buildList {
        val goal = inputs.goal
        if (goal == PlanGoal.FIRST_FIVE_K && inputs.runDaysPerWeek != FirstFiveK.RUNS_A_WEEK) {
            add(FieldError("runDaysPerWeek", "OUT_OF_RANGE", "This plan has ${FirstFiveK.RUNS_A_WEEK} runs a week"))
        } else if (inputs.runDaysPerWeek !in MIN_RUN_DAYS..MAX_RUN_DAYS) {
            add(FieldError("runDaysPerWeek", "OUT_OF_RANGE", "Run $MIN_RUN_DAYS to $MAX_RUN_DAYS days a week"))
        } else if (7 - inputs.restDays.size < inputs.runDaysPerWeek) {
            add(FieldError("restDays", "TOO_MANY", "${inputs.runDaysPerWeek} runs a week need ${inputs.runDaysPerWeek} days that are not rest days"))
        }
        if (inputs.longRunDay in inputs.restDays) add(FieldError("longRunDay", "IS_REST_DAY", "The long run day is one of your rest days"))
        if (inputs.currentWeeklySeconds !in 0..MAX_WEEKLY) add(FieldError("currentWeeklySeconds", "OUT_OF_RANGE", "Enter 0 to 20 hours a week"))
        if (inputs.longestRecentRunSeconds !in 0..MAX_LONGEST) add(FieldError("longestRecentRunSeconds", "OUT_OF_RANGE", "Enter 0 to 6 hours"))

        if (goal.isRace) {
            val race = inputs.raceDate
            if (race == null) {
                add(FieldError("raceDate", "REQUIRED", "Choose the race date"))
            } else if (race < inputs.startDate) {
                add(FieldError("raceDate", "BEFORE_START", "The race must be after the plan starts"))
            } else {
                val weeks = weekCount(inputs.startDate, race)
                if (weeks < goal.minWeeks) {
                    add(FieldError("raceDate", "TOO_SOON", "A ${goalLabel(goal)} plan needs at least ${goal.minWeeks} weeks; this one would have $weeks"))
                } else if (weeks > MAX_RACE_WEEKS) {
                    val earliest = race.minus(race.dayOfWeek.isoDayNumber - 1, DateTimeUnit.DAY).minus((MAX_RACE_WEEKS - 1) * 7, DateTimeUnit.DAY)
                    add(FieldError("startDate", "TOO_EARLY", "Plans run at most $MAX_RACE_WEEKS weeks: start on $earliest or later"))
                }
            }
            val target = inputs.targetTimeSeconds
            if (target != null) {
                val pace = target / (goal.raceMeters!! / 1000.0)
                if (pace < FASTEST_GOAL_PACE || pace > SLOWEST_GOAL_PACE) {
                    add(FieldError("targetTimeSeconds", "OUT_OF_RANGE", "That target is a pace of ${WorkoutText.time(pace.roundToInt())} per km; use a target between 2:30 and 12:00 per km"))
                }
            }
        } else {
            val weeks = inputs.weeks
            if (goal != PlanGoal.FIRST_FIVE_K && (weeks == null || weeks !in goal.minWeeks..MAX_WEEKS)) {
                add(FieldError("weeks", "OUT_OF_RANGE", "Plan ${goal.minWeeks} to $MAX_WEEKS weeks"))
            }
            if (inputs.targetTimeSeconds != null) add(FieldError("targetTimeSeconds", "NOT_FOR_GOAL", "A target time needs a race"))
        }

        if (inputs.focus != null && goal != PlanGoal.GENERAL_FITNESS) add(FieldError("focus", "NOT_FOR_GOAL", "This goal has its own purpose"))
        if (inputs.focus == PlanFocus.COMEBACK) {
            if (inputs.away == null) add(FieldError("away", "REQUIRED", "Say how long the break was"))
            val usual = inputs.usualWeeklySeconds
            if (usual == null) {
                add(FieldError("usualWeeklySeconds", "REQUIRED", "Say how much you ran a week before the break"))
            } else if (usual !in 0..MAX_WEEKLY) {
                add(FieldError("usualWeeklySeconds", "OUT_OF_RANGE", "Enter 0 to 20 hours a week"))
            }
        }
        val most = inputs.wishes.maxRunSeconds
        if (most != null && most !in PlanShape.MAX_RUN_RANGE) add(FieldError("wishes.maxRunSeconds", "OUT_OF_RANGE", "Choose 45 minutes to 4 hours"))
    }

    fun generate(inputs: PlanInputs): GeneratedPlan {
        val errors = validate(inputs)
        require(errors.isEmpty()) { "Invalid plan inputs: ${errors.joinToString { "${it.field} ${it.code}" }}" }
        return if (inputs.goal == PlanGoal.FIRST_FIVE_K) FirstFiveK.generate(inputs) else Builder(inputs).build()
    }

    /** Weeks from the Monday of [start]'s week through the week containing [last]. */
    fun weekCount(start: LocalDate, last: LocalDate): Int = monday(start).daysUntil(last) / 7 + 1

    fun monday(date: LocalDate): LocalDate = date.minus(date.dayOfWeek.isoDayNumber - 1, DateTimeUnit.DAY)

    /** Each week's phase; without a race the first [baseWeeks] are base. */
    fun phases(goal: PlanGoal, weeks: Int, baseWeeks: Int = weeks - weeks / 2): List<WeekPhase> {
        val taperStart = weeks - goal.taperWeeks
        val phases = MutableList(weeks) { WeekPhase.BASE }
        if (goal.isRace) {
            for (i in taperStart until weeks - 1) phases[i] = WeekPhase.TAPER
            phases[weeks - 1] = WeekPhase.RACE
            val peak = max(1, (taperStart * 0.25).roundToInt()).coerceAtMost(MAX_PEAK_WEEKS)
            val build = max(1, (taperStart * 0.35).roundToInt()).coerceAtMost(MAX_BUILD_WEEKS)
            val base = taperStart - peak - build
            for (i in base until base + build) phases[i] = WeekPhase.BUILD
            for (i in base + build until taperStart) phases[i] = WeekPhase.PEAK
        } else {
            for (i in baseWeeks until weeks) phases[i] = WeekPhase.BUILD
        }
        var recovery = taperStart - 4
        while (recovery > 0) {
            phases[recovery] = WeekPhase.RECOVERY
            recovery -= 4
        }
        return phases
    }

    private fun goalLabel(goal: PlanGoal) = when (goal) {
        PlanGoal.FIRST_FIVE_K -> "first 5K"
        PlanGoal.FIVE_K -> "5K"
        PlanGoal.TEN_K -> "10K"
        PlanGoal.HALF_MARATHON -> "half marathon"
        PlanGoal.MARATHON -> "marathon"
        PlanGoal.GENERAL_FITNESS -> "general fitness"
    }

    private fun floor5(seconds: Double): Int = (seconds / 300).toInt().coerceAtLeast(0) * 300

    /** Days apart around the week: Sunday and Monday are 1 apart. */
    private fun gap(a: DayOfWeek, b: DayOfWeek): Int = abs(a.isoDayNumber - b.isoDayNumber).let { min(it, 7 - it) }

    /** Picks, one at a time, the candidate furthest from everything already placed; on a tie, the earliest in the week. */
    internal fun spread(candidates: List<DayOfWeek>, placed: List<DayOfWeek>, count: Int): List<DayOfWeek> {
        val chosen = mutableListOf<DayOfWeek>()
        val anchors = placed.toMutableList()
        repeat(count) {
            val next = candidates.filter { it !in anchors }
                .maxWithOrNull(compareBy<DayOfWeek> { d -> anchors.minOfOrNull { gap(d, it) } ?: 7 }.thenByDescending { it.isoDayNumber })
                ?: return chosen
            chosen += next
            anchors += next
        }
        return chosen
    }

    /** [fast] is how much of it is run faster than easy. */
    private class Session(val role: SessionRole, val workout: WorkoutDefinition, val seconds: Int, val fast: Int = 0)

    private class Builder(private val inputs: PlanInputs) {
        private val goal = inputs.goal
        private val shape = PlanShape.of(inputs)
        private val firstMonday = monday(inputs.startDate)
        private val weekCount = inputs.raceDate?.let { weekCount(inputs.startDate, it) } ?: inputs.weeks!!
        private val endDate = inputs.raceDate ?: firstMonday.plus(weekCount * 7 - 1, DateTimeUnit.DAY)
        private val goalPace: Int? = goal.raceMeters?.let { meters ->
            inputs.targetTimeSeconds?.let { (it / (meters / 1000.0)).roundToInt() }
        }
        private val library = WorkoutLibrary(inputs.paces, goalPace, shape.strides)
        private val context = EstimateContext(inputs.zonePaces, inputs.maxHr)
        private val startWeekly = shape.startWeeklySeconds

        /** The first day of the weeks built here: later than the plan's when it is built anew. */
        private val firstDay = maxOf(inputs.startDate, firstMonday.plus(inputs.fromWeek * 7, DateTimeUnit.DAY))

        /** The run days, the long run day first, then spread out from it. */
        private val runDays: List<DayOfWeek> = listOf(inputs.longRunDay) +
            spread(DayOfWeek.entries.filter { it !in inputs.restDays }, listOf(inputs.longRunDay), inputs.runDaysPerWeek - 1)

        /**
         * The days for [count] hard sessions: of all choices, the one whose closest pair of hard days (the long run
         * included) is furthest apart; then the one furthest from the long run in all; then the earliest.
         */
        private fun hardDays(count: Int): List<DayOfWeek> {
            if (count == 0) return emptyList()
            val candidates = (runDays - inputs.longRunDay).sortedBy { it.isoDayNumber }
            fun closest(days: List<DayOfWeek>): Int {
                val all = days + inputs.longRunDay
                return all.indices.minOf { i -> all.indices.filter { it != i }.minOf { gap(all[i], all[it]) } }
            }
            return combinations(candidates, count).maxWithOrNull(
                compareBy<List<DayOfWeek>> { closest(it) }
                    .thenBy { days -> days.sumOf { gap(it, inputs.longRunDay) } }
                    .thenByDescending { days -> days.joinToString { it.isoDayNumber.toString() } },
            ) ?: emptyList()
        }

        private fun combinations(items: List<DayOfWeek>, k: Int): List<List<DayOfWeek>> = when {
            k == 0 -> listOf(emptyList())
            items.size < k -> emptyList()
            else -> combinations(items.drop(1), k - 1).map { listOf(items[0]) + it } + combinations(items.drop(1), k)
        }

        private var mostSoFar = startWeekly

        /** Long runs by day, the recent one counted from the start. */
        private val longs = mutableListOf(firstDay to max(inputs.longestRecentRunSeconds, MIN_LONG))
        private var lastFinished = false
        private val longCap = min(shape.longCapSeconds, inputs.paces?.let { floor5(LONG_MAX_METERS / 1000.0 * it.easy) } ?: Int.MAX_VALUE)

        fun build(): GeneratedPlan {
            val phases = phases(goal, weekCount, shape.baseWeeks(weekCount))
            val taperFactors = TAPER_FACTORS.getValue(goal.taperWeeks - (if (goal.isRace) 1 else 0))
            // The taper is measured from the biggest week actually planned, and never goes back up. Built anew inside
            // it, from what is run now.
            var peak = if (inputs.fromWeek > 0) startWeekly else 0
            var previous = Double.MAX_VALUE
            val weeks = (inputs.fromWeek until weekCount).map { i ->
                val phase = phases[i]
                val target = when (phase) {
                    WeekPhase.BASE, WeekPhase.BUILD, WeekPhase.PEAK ->
                        if (i == inputs.fromWeek) startWeekly.toDouble() else min(shape.peakCapSeconds.toDouble(), shape.next(mostSoFar, phase))
                    WeekPhase.RECOVERY -> mostSoFar * RECOVERY_FACTOR
                    WeekPhase.TAPER -> min(peak * taperFactors[i - (weekCount - goal.taperWeeks)], previous)
                    WeekPhase.RACE -> min(peak * RACE_WEEK_FACTOR, previous)
                }
                val week = if (phase == WeekPhase.RACE) raceWeek(i, target) else trainingWeek(i, phase, target, place(phases, i))
                mostSoFar = max(mostSoFar, week.trainingSeconds)
                if (phase != WeekPhase.TAPER && phase != WeekPhase.RACE) peak = max(peak, week.trainingSeconds)
                previous = week.trainingSeconds.toDouble()
                week
            }
            return GeneratedPlan(goal, inputs.startDate, endDate, startWeekly, goalPace, weeks, warnings(weeks))
        }

        /** Which week of its phase week [i] is, from 0, and how far through the phase that is, 0 to 1. */
        private fun place(phases: List<WeekPhase>, i: Int): Pair<Int, Double> {
            val before = phases.take(i).count { it == phases[i] }
            val all = phases.count { it == phases[i] }
            return before to if (all > 1) before.toDouble() / (all - 1) else 1.0
        }

        private fun trainingWeek(index: Int, phase: WeekPhase, target: Double, place: Pair<Int, Double>): PlannedWeek {
            val longDay = firstMonday.plus(index * 7 + inputs.longRunDay.isoDayNumber - 1, DateTimeUnit.DAY)
            val longest = longs.filter { it.first >= longDay.minus(LONG_WINDOW_DAYS, DateTimeUnit.DAY) }.maxOfOrNull { it.second } ?: MIN_LONG
            // Never under MIN_RUN: the smallest week (a recovery week from MIN_START_WEEKLY) still has room for it.
            val eased = when (phase) {
                WeekPhase.RECOVERY -> RECOVERY_LONG * longest
                WeekPhase.TAPER -> taperLong(weekCount - 1 - index) * longs.maxOf { it.second }
                else -> longCap.toDouble()
            }
            val long = max(MIN_RUN, floor5(minOf(longCap.toDouble(), eased, shape.longShare * target, longestNext(longest).toDouble())))
            val easyCap = max(MIN_RUN, minOf(EASY_MAX, floor5(long * EASY_OF_LONG), shape.maxRunSeconds?.let { floor5(it.toDouble()) } ?: EASY_MAX))
            val walks = shape.walks(index)
            val finish = if (shape.quiet(index)) 0 else finish(phase, place.first, long, min(target, long + (inputs.runDaysPerWeek - 1.0) * easyCap))
            lastFinished = finish > 0
            val sessions = mutableMapOf(inputs.longRunDay to session(SessionRole.LONG, if (walks) library.runWalk(long) else library.long(long, goal, finish), finish))

            // Hard sessions (warm-up and cool-down included) take at most HARD_SHARE of the week and leave room for an
            // easy run; the last one listed goes first.
            val hard = (if (shape.quiet(index)) emptyList() else hardSessions(phase, target, place, finish > 0)).toMutableList()
            fun easy() = easyRuns(target - long - hard.sumOf { it.seconds }, inputs.runDaysPerWeek - 1 - hard.size, easyCap)
            fun tooMuch(): Boolean {
                val work = hard.sumOf { it.seconds }
                val fast = finish + hard.sumOf { it.fast }
                return work > HARD_SHARE * target || target - long - work < MIN_RUN ||
                    fast > (if (finish > 0) FAST_SHARE_WITH_LONG else FAST_SHARE) * (long + work + easy().sum())
            }
            while (hard.isNotEmpty() && tooMuch()) hard.removeAt(hard.lastIndex)
            val hardDays = hardDays(hard.size)
            hard.forEachIndexed { i, s -> sessions[hardDays[i]] = s }

            val easyDays = (runDays - inputs.longRunDay - hardDays.toSet()).sortedByDescending { gap(it, inputs.longRunDay) * 10 - it.isoDayNumber }
            val placed = easyDays.zip(easy()).sortedBy { it.first.isoDayNumber }
            val stridesDay = placed.firstOrNull { it.second >= WorkoutLibrary.MIN_EASY_WITH_STRIDES }?.first
            placed.forEach { (day, seconds) ->
                sessions[day] = session(SessionRole.EASY, if (walks) library.runWalk(seconds) else library.easy(seconds, strides = day == stridesDay))
            }
            return week(index, phase, sessions)
        }

        /**
         * Splits [seconds] into at most [days] easy runs of [MIN_RUN] to [cap] each, in whole 5-minute units so the
         * total can grow 5 minutes at a time. The longer runs come first: they go on the days furthest from the long
         * run. Fewer runs when there is not enough time for [days] of them.
         */
        private fun easyRuns(seconds: Double, days: Int, cap: Int): List<Int> {
            val units = floor5(seconds) / 300
            val runs = min(days, units / (MIN_RUN / 300))
            if (runs == 0) return emptyList()
            return List(runs) { i -> min(cap, (units / runs + if (i < units % runs) 1 else 0) * 300) }
        }

        /** How much of the end of a long run is at race pace: every other one, for the half and the marathon. */
        private fun finish(phase: WeekPhase, week: Int, long: Int, target: Double): Int {
            val marathon = goal == PlanGoal.MARATHON
            if (!marathon && goal != PlanGoal.HALF_MARATHON) return 0
            val share = when {
                lastFinished || phase == WeekPhase.BUILD && week == 0 -> return 0
                phase == WeekPhase.BUILD -> if (marathon) 0.30 else 0.25
                phase == WeekPhase.PEAK -> if (marathon) 0.40 else 0.33
                else -> return 0
            }
            val most = if (marathon) min(0.20 * target, 80 * 60.0) else min(0.12 * target, 45 * 60.0)
            return floor5(min(share * long, most)).takeIf { it >= 10 * 60 } ?: 0
        }

        private fun hardSessions(phase: WeekPhase, target: Double, place: Pair<Int, Double>, finish: Boolean): List<Session> {
            val (week, progress) = place
            val kinds = shape.hard(phase, week).take(if (finish) 1 else 2)
            // A taper week keeps the speed and halves the work.
            val ease = if (phase == WeekPhase.TAPER) 0.5 else 1.0
            return kinds.mapIndexed { n, kind ->
                when (kind) {
                    Hard.HILLS -> fitting((HILL_SHARE * target).toInt()) { hard(SessionRole.INTERVALS, library.hills(it, progress)) }
                    Hard.FAST -> fitting((HILL_SHARE * target).toInt()) { hard(SessionRole.INTERVALS, library.fast(it, progress)) }
                    Hard.INTERVALS -> {
                        val (share, least, most) = shape.intervalWork
                        // A second one in the same week has the shorter repeats.
                        val of = if (n > 0 && kinds[0] == kind) 0.0 else progress
                        fitting((share * target).toInt().coerceIn(least, most)) { hard(SessionRole.INTERVALS, library.intervals(it, of)) }
                    }
                    Hard.THRESHOLD -> {
                        val share = if (finish) THRESHOLD_SHARE * 0.7 else THRESHOLD_SHARE
                        tempo(floor5(share * target).coerceIn(THRESHOLD_MIN, THRESHOLD_MAX), if (phase == WeekPhase.BASE) 0.0 else progress)
                    }
                    Hard.RACE_PACE -> {
                        val (share, most) = when (goal) {
                            PlanGoal.FIVE_K -> 0.08 to 20
                            PlanGoal.TEN_K -> 0.10 to 35
                            PlanGoal.HALF_MARATHON -> 0.12 to 45
                            else -> 0.15 to 60
                        }
                        val role = if (goal == PlanGoal.FIVE_K || goal == PlanGoal.TEN_K) SessionRole.INTERVALS else SessionRole.THRESHOLD
                        fitting((ease * min(share * target, most * 60.0)).toInt()) { hard(role, library.racePace(goal, it, if (phase == WeekPhase.TAPER) 0.0 else progress)) }
                    }
                }
            }
        }

        private fun tempo(work: Int, progress: Double): Session = fitting(work) { hard(SessionRole.THRESHOLD, library.threshold(it, progress)) }

        /**
         * The session with [work] seconds of hard running, or as much as there is time for: less work, never a shorter
         * warm-up. One whose shortest form takes too long becomes a tempo run, which always fits.
         */
        private fun fitting(work: Int, session: (Int) -> Session): Session {
            val limit = shape.maxRunSeconds ?: return session(work)
            return generateSequence(work) { it - 60 }.takeWhile { it >= THRESHOLD_MIN / 2 }.map(session).firstOrNull { it.seconds <= limit }
                ?: tempoWithin(limit)
        }

        private fun tempoWithin(limit: Int): Session {
            val work = min(THRESHOLD_MIN.coerceAtLeast(floor5((limit - WorkoutLibrary.WARMUP - WorkoutLibrary.COOLDOWN).toDouble())), WorkoutLibrary.CONTINUOUS_TEMPO_MAX)
            return hard(SessionRole.THRESHOLD, library.threshold(work, 0.0))
        }

        /** A session with how much of it is fast: its active steps. */
        private fun hard(role: SessionRole, workout: WorkoutDefinition): Session {
            fun active(steps: List<WorkoutStep>): Int = steps.sumOf { s ->
                when (s) {
                    is WorkoutStep.Repeat -> s.count * active(s.steps)
                    is WorkoutStep.Single -> (s.duration as? StepDuration.Time)?.seconds?.takeIf { s.intent == StepIntent.ACTIVE } ?: 0
                }
            }
            return session(role, workout, active(workout.steps))
        }

        private fun raceWeek(index: Int, target: Double): PlannedWeek {
            val race = inputs.raceDate!!
            val dayBefore = race.minus(1, DateTimeUnit.DAY)
            val weekStart = firstMonday.plus(index * 7, DateTimeUnit.DAY)
            val runs = runDays.filter { day ->
                val date = weekStart.plus(day.isoDayNumber - 1, DateTimeUnit.DAY)
                date < dayBefore && date >= firstDay
            }.sortedByDescending { it.isoDayNumber } // the runs nearest the race are kept
            val sessions = mutableMapOf<DayOfWeek, Session>()
            // Three to five days before the race, as near to four as the run days allow.
            val opener = session(SessionRole.INTERVALS, library.opener(goal)).takeIf { it.seconds <= target && !shape.quiet(index) }
            val openerDay = runs.filter { weekStart.plus(it.isoDayNumber - 1, DateTimeUnit.DAY).daysUntil(race) in 3..5 }
                .minByOrNull { abs(weekStart.plus(it.isoDayNumber - 1, DateTimeUnit.DAY).daysUntil(race) - 4) }
            if (opener != null && openerDay != null) sessions[openerDay] = opener
            val easyDays = runs - sessions.keys
            val placed = easyDays.zip(easyRuns(target - sessions.values.sumOf { it.seconds }, easyDays.size, RACE_WEEK_RUN_MAX))
            placed.forEach { (day, seconds) -> sessions[day] = session(SessionRole.EASY, library.easy(seconds, strides = sessions.isEmpty() && day == placed.first().first)) }
            sessions[race.dayOfWeek] = session(SessionRole.RACE, library.race(goal))
            return week(index, WeekPhase.RACE, sessions)
        }

        private fun session(role: SessionRole, workout: WorkoutDefinition, fast: Int = 0) =
            Session(role, workout, WorkoutEstimator.estimate(workout, context).durationSeconds ?: 0, fast)

        private fun week(index: Int, phase: WeekPhase, sessions: Map<DayOfWeek, Session>): PlannedWeek {
            val start = firstMonday.plus(index * 7, DateTimeUnit.DAY)
            val days = (0 until 7).map { start.plus(it, DateTimeUnit.DAY) }
                .filter { it >= firstDay && it <= endDate }
                .map { date ->
                    val s = sessions[date.dayOfWeek]
                    when {
                        s == null -> PlannedDay(date, DayKind.REST)
                        else -> {
                            if (s.role == SessionRole.LONG) longs += date to s.seconds
                            PlannedDay(date, if (s.role == SessionRole.RACE) DayKind.RACE else DayKind.WORKOUT, s.role, s.workout, WorkoutEstimator.estimate(s.workout, context))
                        }
                    }
                }
            return PlannedWeek(index, start, phase, days)
        }

        private fun warnings(weeks: List<PlannedWeek>): List<PlanWarning> = buildList {
            if (inputs.currentWeeklySeconds < MIN_START_WEEKLY && inputs.focus != PlanFocus.COMEBACK) {
                add(PlanWarning("LOW_START", "You run ${WorkoutText.time(inputs.currentWeeklySeconds)} a week now; the plan starts at ${WorkoutText.time(MIN_START_WEEKLY)}."))
            }
            if (inputs.paces == null) {
                add(PlanWarning("NO_PACES", "Sessions use heart-rate zones. Choose your paces for pace targets."))
            }
            // Built anew in its last weeks, there is nothing left to grow.
            if (weeks.none { it.phase == WeekPhase.BASE || it.phase == WeekPhase.BUILD || it.phase == WeekPhase.PEAK }) return@buildList
            val peak = weeks.maxOf { it.trainingSeconds }
            goal.recommendedPeakSeconds?.let { if (peak < it) add(PlanWarning("LIGHT_PEAK", "The plan peaks at ${WorkoutText.time(peak)} a week; ${goalLabel(goal)} plans usually reach ${WorkoutText.time(it)}. A longer plan would allow more.")) }
            val longest = weeks.flatMap { it.days }.filter { it.role == SessionRole.LONG }.maxOfOrNull { it.estimate?.durationSeconds ?: 0 } ?: 0
            goal.recommendedLongRunSeconds?.let { if (longest < it) add(PlanWarning("SHORT_LONG_RUN", "The longest run is ${WorkoutText.time(longest)}; ${goalLabel(goal)} plans usually reach ${WorkoutText.time(it)}.")) }
        }
    }
}
