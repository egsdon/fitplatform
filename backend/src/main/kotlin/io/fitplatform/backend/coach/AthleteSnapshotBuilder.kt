package io.fitplatform.backend.coach

import io.fitplatform.backend.activity.TimedActivity
import io.fitplatform.backend.training.engine.RunningFitness
import io.fitplatform.backend.training.monday
import io.fitplatform.contracts.api.activity.EffortType
import io.fitplatform.contracts.api.activity.PersonalRecordDto
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.coach.AthleteSnapshotDto
import io.fitplatform.contracts.api.coach.BodySnapshotDto
import io.fitplatform.contracts.api.coach.ComplianceSnapshotDto
import io.fitplatform.contracts.api.coach.HeartRateZoneDto
import io.fitplatform.contracts.api.coach.HeartSnapshotDto
import io.fitplatform.contracts.api.coach.LoadSnapshotDto
import io.fitplatform.contracts.api.coach.MissingFactDto
import io.fitplatform.contracts.api.coach.Provenance
import io.fitplatform.contracts.api.coach.RecordSnapshotDto
import io.fitplatform.contracts.api.coach.ResultSnapshotDto
import io.fitplatform.contracts.api.coach.RunningSnapshotDto
import io.fitplatform.contracts.api.coach.RunningWeekSnapshotDto
import io.fitplatform.contracts.api.coach.SnapshotFact
import io.fitplatform.contracts.api.plan.PlanSummaryDto
import io.fitplatform.contracts.api.plan.ScheduledWorkoutDto
import io.fitplatform.contracts.api.plan.ScheduledWorkoutKind
import io.fitplatform.contracts.api.plan.ScheduledWorkoutStatus
import io.fitplatform.contracts.api.profile.ProfileDto
import io.fitplatform.contracts.api.profile.ValueSource
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import kotlin.math.roundToInt
import kotlin.time.Instant

/** An activity on its own local day. */
class DatedActivity(val date: LocalDate, val activity: TimedActivity)

/** A race on the calendar that a run completed. */
class RaceDone(val on: LocalDate, val activity: TimedActivity)

/** A result entered for a plan: the day the plan was made, not the day it was run. */
class EnteredResult(val enteredOn: LocalDate, val meters: Int, val seconds: Int)

/** An effort for fitness: a best effort in a run, a race, or a result entered for a plan. */
class EffortInput(val type: EffortType, val seconds: Double, val activityId: String, val on: LocalDate)

/** Everything the snapshot is built from, read by [CoachSnapshotService]. */
class SnapshotInput(
    val today: LocalDate,
    val now: Instant,
    val zone: TimeZone,
    val profile: ProfileDto,
    /** At least the last [AthleteSnapshotBuilder.LOAD_DAYS] days, every sport. */
    val activities: List<DatedActivity>,
    /** Best efforts of runs in the last [AthleteSnapshotBuilder.EFFORT_DAYS] days. */
    val efforts: List<EffortInput>,
    val records: List<PersonalRecordDto>,
    /** Scheduled workouts of the last year up to yesterday. */
    val workouts: List<ScheduledWorkoutDto>,
    val races: List<RaceDone>,
    val entered: List<EnteredResult>,
    val plan: PlanSummaryDto?,
    /** Garmin's own VO2max: the newest of the last [AthleteSnapshotBuilder.EFFORT_DAYS] days, with its day. */
    val garminVo2max: Pair<LocalDate, Double>? = null,
)

/**
 * Builds the athlete snapshot by fixed rules, for the coach and for you to see. Nothing here is estimated beyond the
 * named calculations, and nothing missing is filled in: a fact that cannot be known is `MISSING` with the reason.
 */
object AthleteSnapshotBuilder {
    const val WEEKS = 8
    const val LOAD_DAYS = 90
    const val EFFORT_DAYS = 84
    const val COMPLIANCE_DAYS = 28
    private const val RECENT_DAYS = 28
    const val FITNESS_DAYS = 42.0
    const val FATIGUE_DAYS = 7.0

    /** Edwards zones, as activity loads use them: shares of max heart rate. */
    private val ZONE_SHARES = listOf(0.5, 0.6, 0.7, 0.8, 0.9, 1.0)

    fun build(input: SnapshotInput): AthleteSnapshotDto {
        val missing = mutableListOf<MissingFactDto>()
        fun SnapshotFact.at(path: String, listed: Boolean = true): SnapshotFact {
            if (listed && provenance == Provenance.MISSING) missing += MissingFactDto(path, note.orEmpty())
            return this
        }

        val p = input.profile
        val body = BodySnapshotDto(
            ageYears = (p.birthDate?.let { calculated(ageOn(it, input.today).toDouble(), "from-birth-date") }
                ?: missing("No birth date in your profile.")).at("body.ageYears"),
            weightKg = (p.weightKg?.let { entered(it) } ?: missing("No weight in your profile.")).at("body.weightKg"),
            heightCm = (p.heightCm?.let { entered(it) } ?: missing("No height in your profile.")).at("body.heightCm"),
            sex = p.sex,
        )

        val maxHr = p.maxHr
        val heart = HeartSnapshotDto(
            maxHr = (maxHr?.let { profileValue(it, p.maxHrSource) }
                ?: missing("No max heart rate in your profile: zones, load and zone-2 pace need it.")).at("heart.maxHr"),
            restingHr = (p.restingHr?.let { profileValue(it, p.restingHrSource) }
                ?: missing("No resting heart rate in your profile.")).at("heart.restingHr"),
            zones = maxHr?.let(::zones).orEmpty(),
            zonesSource = (if (maxHr != null) SnapshotFact(provenance = Provenance.CALCULATED, method = "percent-of-max-hr")
            else missing("Needs your max heart rate.")).at("heart.zones"),
            lactateThresholdHr = missing("Measured by some Garmin watches; this app doesn't read it yet.")
                .at("heart.lactateThresholdHr"),
        )

        val running = running(input, maxHr) { path, fact, listed -> fact.at(path, listed) }
        val load = load(input, maxHr) { path, fact -> fact.at(path) }

        val records = input.records.map { r ->
            RecordSnapshotDto(
                type = r.type,
                seconds = SnapshotFact(r.elapsedS, Provenance.CALCULATED, "fastest-stretch-of-a-run", activityIds = listOf(r.activityId)),
                achievedOn = r.achievedAt.toLocalDateTime(input.zone).date,
            )
        }

        return AthleteSnapshotDto(
            asOf = input.today,
            generatedAt = input.now,
            body = body,
            heart = heart,
            running = running,
            load = load,
            records = records,
            results = results(input),
            compliance = compliance(input) { path, fact -> fact.at(path) },
            plan = input.plan,
            missing = missing,
        )
    }

    private fun running(
        input: SnapshotInput,
        maxHr: Int?,
        at: (String, SnapshotFact, Boolean) -> SnapshotFact,
    ): RunningSnapshotDto {
        val runs = input.activities.filter { it.activity.summary.sport == Sport.RUNNING && it.date <= input.today }
        val thisWeek = monday(input.today)
        val starts = (WEEKS - 1 downTo 0).map { thisWeek.minus(7 * it, DateTimeUnit.DAY) }
        val weeks = starts.mapIndexed { i, start ->
            val inWeek = runs.filter { it.date >= start && it.date <= start.plus(6, DateTimeUnit.DAY) }.map { it.activity }
            week(start, inWeek) { name, fact, listed -> at("running.weeks[$i].$name", fact, listed) }
        }

        // Consistency from the full weeks: this week is not over.
        val full = weeks.dropLast(1)
        val withRuns = full.count { (it.runs.value ?: 0.0) > 0 }
        val runCount = full.sumOf { it.runs.value ?: 0.0 }

        val recent = runs.filter { it.date > input.today.minus(RECENT_DAYS, DateTimeUnit.DAY) }.map { it.activity }
        val longestByTime = recent.filter { time(it) != null }.maxByOrNull { time(it)!! }
        val longestByDistance = recent.filter { it.summary.distanceM != null }.maxByOrNull { it.summary.distanceM!! }
        val noRecent = "No runs in the last 4 weeks."

        val before = runs.filter {
            it.date <= input.today.minus(RECENT_DAYS, DateTimeUnit.DAY) && it.date > input.today.minus(2 * RECENT_DAYS, DateTimeUnit.DAY)
        }.map { it.activity }

        val fitness = fitness(input)
        val fitnessMissing = "No outdoor run of a mile or longer, race or entered result in the last 12 weeks."
        return RunningSnapshotDto(
            weeks = weeks,
            weeksWithRunning = at("running.weeksWithRunning", SnapshotFact(withRuns.toDouble(), Provenance.MEASURED, note = "Of the ${full.size} weeks before this one."), true),
            runsPerWeek = at("running.runsPerWeek", SnapshotFact(round1(runCount / full.size), Provenance.CALCULATED, "mean-over-full-weeks", note = "Over the ${full.size} weeks before this one."), true),
            longestRunSeconds = at(
                "running.longestRunSeconds",
                longestByTime?.let { SnapshotFact(time(it)!!.roundToInt().toDouble(), Provenance.MEASURED, activityIds = listOf(it.summary.id)) } ?: missing(noRecent),
                true,
            ),
            longestRunMeters = at(
                "running.longestRunMeters",
                longestByDistance?.let { SnapshotFact(it.summary.distanceM!!.roundToInt().toDouble(), Provenance.MEASURED, activityIds = listOf(it.summary.id)) } ?: missing(noRecent),
                true,
            ),
            zone2PaceSecondsPerKm = at("running.zone2PaceSecondsPerKm", zone2Pace(recent, maxHr), true),
            zone2PacePreviousSecondsPerKm = at("running.zone2PacePreviousSecondsPerKm", zone2Pace(before, maxHr), true),
            // An estimate too, but Garmin's.
            vo2maxDevice = at(
                "running.vo2maxDevice",
                input.garminVo2max?.let { (on, value) -> SnapshotFact(value, Provenance.CALCULATED, "garmin", "Garmin's own figure, of $on.") }
                    ?: missing("Garmin has sent none in the last 12 weeks."),
                true,
            ),
            vo2maxEstimate = at(
                "running.vo2maxEstimate",
                fitness?.let { (f, source) -> SnapshotFact(round1(f.vo2max), Provenance.CALCULATED, RunningFitness.METHOD, source.note, source.ids) }
                    ?: missing(fitnessMissing),
                true,
            ),
            thresholdPaceSecondsPerKm = at(
                "running.thresholdPaceSecondsPerKm",
                fitness?.let { (f, source) ->
                    SnapshotFact(f.thresholdSecondsPerKm.toDouble(), Provenance.CALCULATED, RunningFitness.METHOD, source.note, source.ids)
                } ?: missing(fitnessMissing),
                true,
            ),
        )
    }

    private fun week(start: LocalDate, runs: List<TimedActivity>, at: (String, SnapshotFact, Boolean) -> SnapshotFact): RunningWeekSnapshotDto {
        val timed = runs.mapNotNull(::time)
        val measured = runs.mapNotNull { it.summary.distanceM }
        val both = runs.filter { time(it) != null && (it.summary.distanceM ?: 0.0) > 0 }
        fun leftOut(count: Int, what: String) = if (count == 0) null else "$count run${if (count == 1) " has" else "s have"} no $what, left out."
        val pace = if (both.isEmpty()) {
            missing(if (runs.isEmpty()) "No runs this week." else "No run this week has both time and distance.")
        } else {
            val seconds = both.sumOf { time(it)!! }
            val meters = both.sumOf { it.summary.distanceM!! }
            SnapshotFact((seconds / meters * 1000).roundToInt().toDouble(), Provenance.CALCULATED, "time-over-distance")
        }
        return RunningWeekSnapshotDto(
            startsOn = start,
            runs = SnapshotFact(runs.size.toDouble(), Provenance.MEASURED, activityIds = runs.map { it.summary.id }),
            seconds = SnapshotFact(timed.sum().roundToInt().toDouble(), Provenance.MEASURED, note = leftOut(runs.size - timed.size, "time")),
            meters = SnapshotFact(measured.sum().roundToInt().toDouble(), Provenance.MEASURED, note = leftOut(runs.size - measured.size, "distance")),
            // A week without runs has no pace, and that is not worth listing as missing.
            paceSecondsPerKm = at("paceSecondsPerKm", pace, runs.isNotEmpty()),
        )
    }

    /** Average pace of the runs whose average heart rate is in zone 2. */
    private fun zone2Pace(runs: List<TimedActivity>, maxHr: Int?): SnapshotFact {
        if (maxHr == null) return missing("Needs your max heart rate.")
        val low = maxHr * ZONE_SHARES[1]
        val high = maxHr * ZONE_SHARES[2]
        val easy = runs.filter { r ->
            val hr = r.summary.avgHr
            hr != null && hr >= low && hr < high && time(r) != null && (r.summary.distanceM ?: 0.0) > 0
        }
        if (easy.isEmpty()) return missing("No runs with an average heart rate in zone 2 in these 4 weeks.")
        val pace = easy.sumOf { time(it)!! } / easy.sumOf { it.summary.distanceM!! } * 1000
        return SnapshotFact(
            pace.roundToInt().toDouble(), Provenance.CALCULATED, "zone-2-runs-average",
            note = "From ${easy.size} run${if (easy.size == 1) "" else "s"} with an average heart rate in zone 2.",
            activityIds = easy.map { it.summary.id },
        )
    }

    class FitnessSource(val note: String, val ids: List<String>)

    private fun fitness(input: SnapshotInput) = fitness(input.today, input.efforts, input.races, input.entered)

    /** The best fitness the 12 weeks up to [on] show: from efforts in runs, races, and results entered for a plan. */
    fun fitness(on: LocalDate, efforts: List<EffortInput>, races: List<RaceDone>, entered: List<EnteredResult>): Pair<RunningFitness, FitnessSource>? {
        val since = on.minus(EFFORT_DAYS, DateTimeUnit.DAY)
        val candidates = buildList {
            efforts.filter { it.on > since && it.on <= on }.forEach { e ->
                RunningFitness.fromPerformance(e.type.distanceM, e.seconds)?.let {
                    add(it to FitnessSource("From your fastest ${effortName(e.type)} in a run, on ${day(e.on)}.", listOf(e.activityId)))
                }
            }
            races.filter { it.on > since && it.on <= on }.forEach { r ->
                val meters = r.activity.summary.distanceM
                val seconds = r.activity.summary.elapsedS
                if (meters != null && seconds != null) {
                    RunningFitness.fromPerformance(meters, seconds)?.let {
                        add(it to FitnessSource("From your race on ${day(r.on)}.", listOf(r.activity.summary.id)))
                    }
                }
            }
            entered.filter { it.enteredOn > since && it.enteredOn <= on }.forEach { e ->
                RunningFitness.fromPerformance(e.meters.toDouble(), e.seconds.toDouble())?.let {
                    add(it to FitnessSource("From a result you entered for a plan on ${day(e.enteredOn)}.", emptyList()))
                }
            }
        }
        return candidates.maxByOrNull { it.first.vo2max }
    }

    private fun load(input: SnapshotInput, maxHr: Int?, at: (String, SnapshotFact) -> SnapshotFact): LoadSnapshotDto {
        val first = input.today.minus(LOAD_DAYS - 1, DateTimeUnit.DAY)
        val window = input.activities.filter { it.date >= first && it.date <= input.today }
        val loads = window.mapNotNull { a -> a.activity.summary.trainingLoad?.value?.let { a.date to it } }
        if (loads.isEmpty()) {
            val why = if (maxHr == null) "Needs your max heart rate and activities with heart rate." else "No activities with heart rate in the last 90 days."
            return LoadSnapshotDto(
                fitness = at("load.fitness", missing(why)),
                fatigue = at("load.fatigue", missing(why)),
                form = at("load.form", missing(why)),
                weekly = List(4) { at("load.weekly[$it]", missing(why)) },
            )
        }

        val byDay = loads.groupBy({ it.first }, { it.second }).mapValues { (_, v) -> v.sum() }
        var fitness = 0.0
        var fatigue = 0.0
        generateSequence(first) { it.plus(1, DateTimeUnit.DAY) }.takeWhile { it <= input.today }.forEach { d ->
            val l = byDay[d] ?: 0.0
            fitness += (l - fitness) / FITNESS_DAYS
            fatigue += (l - fatigue) / FATIGUE_DAYS
        }

        val sixWeeks = input.today.minus(FITNESS_DAYS.toInt() - 1, DateTimeUnit.DAY)
        val recent = window.filter { it.date >= sixWeeks }
        val withoutLoad = recent.count { it.activity.summary.trainingLoad == null }
        val notes = listOfNotNull(
            if (withoutLoad > 0) "$withoutLoad of ${recent.size} activities in the last 6 weeks have no load (no heart rate or no max heart rate) and count as 0." else null,
            if (window.none { it.date < sixWeeks }) "Less than 6 weeks of activities here, so fitness is still building up from zero." else null,
        ).joinToString(" ").ifEmpty { null }
        val method = "exponential-average-42d-7d"

        val thisWeek = monday(input.today)
        val weekly = (3 downTo 0).map { back ->
            val start = thisWeek.minus(7 * back, DateTimeUnit.DAY)
            val sum = byDay.filterKeys { it >= start && it <= start.plus(6, DateTimeUnit.DAY) }.values.sum()
            at("load.weekly[${3 - back}]", SnapshotFact(sum.roundToInt().toDouble(), Provenance.CALCULATED, "sum-of-edwards-load"))
        }
        return LoadSnapshotDto(
            fitness = at("load.fitness", SnapshotFact(round1(fitness), Provenance.CALCULATED, method, notes)),
            fatigue = at("load.fatigue", SnapshotFact(round1(fatigue), Provenance.CALCULATED, method, notes)),
            form = at("load.form", SnapshotFact(round1(fitness - fatigue), Provenance.CALCULATED, method, notes)),
            weekly = weekly,
        )
    }

    private fun results(input: SnapshotInput): List<ResultSnapshotDto> {
        val races = input.races.mapNotNull { r ->
            val meters = r.activity.summary.distanceM ?: return@mapNotNull null
            val seconds = r.activity.summary.elapsedS ?: return@mapNotNull null
            val ids = listOf(r.activity.summary.id)
            ResultSnapshotDto(
                on = r.on,
                distanceMeters = SnapshotFact(meters.roundToInt().toDouble(), Provenance.MEASURED, activityIds = ids),
                seconds = SnapshotFact(seconds.roundToInt().toDouble(), Provenance.MEASURED, activityIds = ids),
            )
        }
        val note = "Entered for a plan on this day; the day it was run isn't known."
        val entered = input.entered.distinctBy { it.meters to it.seconds }.map { e ->
            ResultSnapshotDto(
                on = e.enteredOn,
                distanceMeters = SnapshotFact(e.meters.toDouble(), Provenance.USER_ENTERED, note = note),
                seconds = SnapshotFact(e.seconds.toDouble(), Provenance.USER_ENTERED, note = note),
            )
        }
        return (races + entered).sortedByDescending { it.on }.take(MAX_RESULTS)
    }

    private fun compliance(input: SnapshotInput, at: (String, SnapshotFact) -> SnapshotFact): ComplianceSnapshotDto {
        val from = input.today.minus(COMPLIANCE_DAYS, DateTimeUnit.DAY)
        val to = input.today.minus(1, DateTimeUnit.DAY)
        val past = input.workouts.filter { it.scheduledOn in from..to }
        val completed = past.count { it.status == ScheduledWorkoutStatus.COMPLETED }
        return ComplianceSnapshotDto(
            from = from,
            to = to,
            planned = past.size,
            completed = completed,
            skipped = past.count { it.status == ScheduledWorkoutStatus.SKIPPED },
            missed = past.count { it.status == ScheduledWorkoutStatus.PLANNED },
            completedShare = at(
                "compliance.completedShare",
                if (past.isEmpty()) missing("No workouts were planned in the last 4 weeks.")
                else SnapshotFact(round2(completed.toDouble() / past.size), Provenance.CALCULATED, "completed-over-planned"),
            ),
        )
    }

    /** Races on the calendar that a run completed. */
    fun racesDone(workouts: List<ScheduledWorkoutDto>): List<ScheduledWorkoutDto> =
        workouts.filter { it.kind == ScheduledWorkoutKind.RACE && it.status == ScheduledWorkoutStatus.COMPLETED && it.completedActivityId != null }

    private const val MAX_RESULTS = 10

    private fun zones(maxHr: Int) = (1..5).map { z ->
        HeartRateZoneDto(z, (maxHr * ZONE_SHARES[z - 1]).roundToInt(), (maxHr * ZONE_SHARES[z]).roundToInt())
    }

    private fun profileValue(value: Int, source: ValueSource?) = SnapshotFact(
        value.toDouble(),
        when (source) {
            ValueSource.MEASURED -> Provenance.MEASURED
            ValueSource.CALCULATED -> Provenance.CALCULATED
            ValueSource.USER_ENTERED, null -> Provenance.USER_ENTERED
        },
    )

    fun time(a: TimedActivity): Double? = a.timerS ?: a.summary.elapsedS

    private fun ageOn(birth: LocalDate, today: LocalDate): Int {
        val years = today.year - birth.year
        val hadBirthday = today.month.ordinal > birth.month.ordinal || (today.month == birth.month && today.day >= birth.day)
        return if (hadBirthday) years else years - 1
    }

    private fun effortName(type: EffortType) = when (type) {
        EffortType.KM_1 -> "1 km"
        EffortType.MILE_1 -> "mile"
        EffortType.KM_5 -> "5 km"
        EffortType.KM_10 -> "10 km"
        EffortType.HALF_MARATHON -> "half marathon"
        EffortType.MARATHON -> "marathon"
    }

    private fun day(d: LocalDate) = d.toString()

    private fun missing(reason: String) = SnapshotFact(provenance = Provenance.MISSING, note = reason)
    private fun calculated(value: Double, method: String) = SnapshotFact(value, Provenance.CALCULATED, method)
    private fun entered(value: Double) = SnapshotFact(round1(value), Provenance.USER_ENTERED)
    private fun round1(v: Double) = (v * 10).roundToInt() / 10.0
    private fun round2(v: Double) = (v * 100).roundToInt() / 100.0
}
