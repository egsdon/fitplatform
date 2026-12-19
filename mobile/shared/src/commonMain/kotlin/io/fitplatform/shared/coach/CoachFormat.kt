package io.fitplatform.shared.coach

import io.fitplatform.contracts.api.coach.AthleteSnapshotDto
import io.fitplatform.contracts.api.coach.CoachProposalDto
import io.fitplatform.contracts.api.coach.ProposalChangeDto
import io.fitplatform.contracts.api.coach.ProposalStatus
import io.fitplatform.contracts.api.coach.ProposedChange
import io.fitplatform.contracts.api.coach.Provenance
import io.fitplatform.contracts.api.coach.RunningWeekSnapshotDto
import io.fitplatform.contracts.api.coach.SnapshotFact
import io.fitplatform.contracts.api.profile.Sex
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.shared.Dates
import io.fitplatform.shared.UiText
import io.fitplatform.shared.activities.ActivityFormat
import io.fitplatform.shared.calendar.TrainingFormat
import io.fitplatform.shared.joinedBy
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.fact_age
import io.fitplatform.shared.resources.fact_fatigue
import io.fitplatform.shared.resources.fact_fitness
import io.fitplatform.shared.resources.fact_form
import io.fitplatform.shared.resources.fact_height
import io.fitplatform.shared.resources.fact_hr_zones
import io.fitplatform.shared.resources.fact_load_last_week
import io.fitplatform.shared.resources.fact_load_this_week
import io.fitplatform.shared.resources.fact_load_weeks_ago
import io.fitplatform.shared.resources.fact_longest_run_distance
import io.fitplatform.shared.resources.fact_longest_run_time
import io.fitplatform.shared.resources.fact_max_hr
import io.fitplatform.shared.resources.fact_planned_done
import io.fitplatform.shared.resources.fact_race_distance
import io.fitplatform.shared.resources.fact_race_time
import io.fitplatform.shared.resources.fact_resting_hr
import io.fitplatform.shared.resources.fact_runs_per_week
import io.fitplatform.shared.resources.fact_threshold_hr
import io.fitplatform.shared.resources.fact_threshold_pace
import io.fitplatform.shared.resources.fact_vo2max_estimate
import io.fitplatform.shared.resources.fact_vo2max_watch
import io.fitplatform.shared.resources.fact_week_distance
import io.fitplatform.shared.resources.fact_week_of
import io.fitplatform.shared.resources.fact_week_pace
import io.fitplatform.shared.resources.fact_week_runs
import io.fitplatform.shared.resources.fact_week_time
import io.fitplatform.shared.resources.fact_weeks_with_running
import io.fitplatform.shared.resources.fact_weight
import io.fitplatform.shared.resources.fact_zone2_pace
import io.fitplatform.shared.resources.fact_zone2_pace_before
import io.fitplatform.shared.resources.no_runs
import io.fitplatform.shared.resources.proposal_a_workout
import io.fitplatform.shared.resources.proposal_add
import io.fitplatform.shared.resources.proposal_change
import io.fitplatform.shared.resources.proposal_change_undated
import io.fitplatform.shared.resources.proposal_move
import io.fitplatform.shared.resources.proposal_move_undated
import io.fitplatform.shared.resources.proposal_quoted
import io.fitplatform.shared.resources.proposal_skip
import io.fitplatform.shared.resources.proposal_skip_undated
import io.fitplatform.shared.resources.proposal_status_applied
import io.fitplatform.shared.resources.proposal_status_dismissed
import io.fitplatform.shared.resources.proposal_status_note
import io.fitplatform.shared.resources.proposal_status_pending
import io.fitplatform.shared.resources.proposal_status_stale
import io.fitplatform.shared.resources.proposal_status_stale_plain
import io.fitplatform.shared.resources.proposal_with_length
import io.fitplatform.shared.resources.provenance_calculated
import io.fitplatform.shared.resources.provenance_calculated_meaning
import io.fitplatform.shared.resources.provenance_entered
import io.fitplatform.shared.resources.provenance_entered_meaning
import io.fitplatform.shared.resources.provenance_measured
import io.fitplatform.shared.resources.provenance_measured_meaning
import io.fitplatform.shared.resources.provenance_missing
import io.fitplatform.shared.resources.provenance_missing_meaning
import io.fitplatform.shared.resources.runs_count
import io.fitplatform.shared.resources.sex_female
import io.fitplatform.shared.resources.sex_male
import io.fitplatform.shared.resources.sex_other
import io.fitplatform.shared.resources.value_bpm
import io.fitplatform.shared.resources.value_cm
import io.fitplatform.shared.resources.value_kg
import io.fitplatform.shared.resources.value_lb
import io.fitplatform.shared.resources.value_percent
import io.fitplatform.shared.uiText
import org.jetbrains.compose.resources.StringResource
import kotlin.math.roundToInt

/** What a fact's number is, for showing it. */
enum class FactKind { BPM, PACE, SECONDS, METERS, COUNT, DECIMAL, LOAD, SHARE, KG, CM, YEARS }

/**
 * The athlete snapshot as text: values in your units, where each came from, and what is missing; in the phone's
 * language (formats.xml). What the server writes (why a fact is missing, why a proposal is out of date) stays as sent.
 */
object CoachFormat {
    fun source(p: Provenance): UiText = uiText(
        when (p) {
            Provenance.MEASURED -> Res.string.provenance_measured
            Provenance.CALCULATED -> Res.string.provenance_calculated
            Provenance.USER_ENTERED -> Res.string.provenance_entered
            Provenance.MISSING -> Res.string.provenance_missing
        },
    )

    fun sourceMeaning(p: Provenance): UiText = uiText(
        when (p) {
            Provenance.MEASURED -> Res.string.provenance_measured_meaning
            Provenance.CALCULATED -> Res.string.provenance_calculated_meaning
            Provenance.USER_ENTERED -> Res.string.provenance_entered_meaning
            Provenance.MISSING -> Res.string.provenance_missing_meaning
        },
    )

    /** The value in your units, or null for a missing fact. */
    fun value(fact: SnapshotFact, kind: FactKind, units: UnitSystem): UiText? {
        val v = fact.value ?: return null
        return when (kind) {
            FactKind.BPM -> uiText(Res.string.value_bpm, v.roundToInt().toString())
            FactKind.PACE -> if (v > 0) ActivityFormat.pace(1000.0 / v, units) else null
            FactKind.SECONDS -> ActivityFormat.duration(v)?.let { UiText.Plain(it) }
            FactKind.METERS -> ActivityFormat.distance(v, units)
            FactKind.COUNT -> UiText.Plain(v.roundToInt().toString())
            FactKind.DECIMAL -> UiText.Number(oneDecimal(v))
            FactKind.LOAD -> UiText.Plain(v.roundToInt().toString())
            FactKind.SHARE -> uiText(Res.string.value_percent, (v * 100).roundToInt().toString())
            FactKind.KG -> if (units == UnitSystem.IMPERIAL) {
                uiText(Res.string.value_lb, (v * POUNDS_PER_KG).roundToInt().toString())
            } else {
                uiText(Res.string.value_kg, UiText.Number(oneDecimal(v)))
            }
            FactKind.CM -> uiText(Res.string.value_cm, v.roundToInt().toString())
            FactKind.YEARS -> UiText.Plain(v.roundToInt().toString())
        }
    }

    fun sex(sex: Sex): UiText? = when (sex) {
        Sex.FEMALE -> uiText(Res.string.sex_female)
        Sex.MALE -> uiText(Res.string.sex_male)
        Sex.OTHER -> uiText(Res.string.sex_other)
        Sex.UNSPECIFIED -> null
    }

    /** "3 runs · 1:50:00 · 18.00 km · 5:00 /km"; "No runs". A line breaks only between parts. */
    fun weekLine(week: RunningWeekSnapshotDto, units: UnitSystem): UiText {
        val runs = week.runs.value?.roundToInt() ?: 0
        if (runs == 0) return uiText(Res.string.no_runs)
        return listOfNotNull(
            UiText.Counted(Res.plurals.runs_count, runs),
            value(week.seconds, FactKind.SECONDS, units),
            value(week.meters, FactKind.METERS, units),
            value(week.paceSecondsPerKm, FactKind.PACE, units),
        ).map { UiText.NoBreak(it) }.joinedBy()
    }

    /** What a snapshot path is called on screen, e.g. `heart.maxHr` is "Max heart rate". */
    fun name(path: String, snapshot: AthleteSnapshotDto): UiText {
        WEEK.matchEntire(path)?.let { m ->
            val week = snapshot.running.weeks.getOrNull(m.groupValues[1].toInt())
            val field = m.groupValues[2]
            val what = WEEK_FIELDS[field]?.let { uiText(it) } ?: UiText.Plain(field)
            return uiText(Res.string.fact_week_of, what, week?.startsOn?.let { Dates.dayMonth(it) } ?: UiText.Plain("?"))
        }
        RECORD.matchEntire(path)?.let { m ->
            snapshot.records.getOrNull(m.groupValues[1].toInt())?.let { return ActivityFormat.fastest(it.type) }
        }
        RESULT.matchEntire(path)?.let { m ->
            snapshot.results.getOrNull(m.groupValues[1].toInt())?.let { r ->
                val what = if (m.groupValues[2] == "seconds") Res.string.fact_race_time else Res.string.fact_race_distance
                return uiText(what, TrainingFormat.date(r.on, snapshot.asOf.year))
            }
        }
        WEEKLY_LOAD.matchEntire(path)?.let { m ->
            return when (val back = 3 - m.groupValues[1].toInt()) {
                0 -> uiText(Res.string.fact_load_this_week)
                1 -> uiText(Res.string.fact_load_last_week)
                else -> UiText.Counted(Res.plurals.fact_load_weeks_ago, back)
            }
        }
        return NAMES[path]?.let { uiText(it) } ?: UiText.Plain(path)
    }

    /** What kind of number the fact at [path] is, for [value]. */
    fun kind(path: String): FactKind {
        val leaf = path.substringAfterLast(".")
        return when {
            path.startsWith("load.weekly") -> FactKind.LOAD
            leaf.startsWith("pace") || "Pace" in leaf -> FactKind.PACE
            leaf == "maxHr" || leaf == "restingHr" || leaf == "lactateThresholdHr" -> FactKind.BPM
            leaf == "seconds" || leaf.endsWith("Seconds") -> FactKind.SECONDS
            leaf == "meters" || leaf.endsWith("Meters") -> FactKind.METERS
            leaf == "runs" || leaf == "weeksWithRunning" -> FactKind.COUNT
            leaf == "completedShare" -> FactKind.SHARE
            leaf == "weightKg" -> FactKind.KG
            leaf == "heightCm" -> FactKind.CM
            leaf == "ageYears" -> FactKind.YEARS
            else -> FactKind.DECIMAL
        }
    }

    /**
     * A proposed change in a line: "Move “Easy run” from Tue 15 Dec to Fri 18 Dec", "Skip “Tempo” on Wed 16 Dec",
     * "Change “Tempo” on Wed 16 Dec to “Easy run”, 30 min", "Add “Easy run”, 20 min, on Thu 17 Dec".
     */
    fun change(c: ProposalChangeDto, thisYear: Int): UiText {
        val name = c.before?.let { quoted(it.definition.name) } ?: uiText(Res.string.proposal_a_workout)
        val on = c.before?.let { TrainingFormat.date(it.scheduledOn, thisYear) }
        val length = c.estimate?.durationSeconds?.let { TrainingFormat.hoursMinutes(it) }
        fun withLength(workout: UiText) = length?.let { uiText(Res.string.proposal_with_length, workout, it) } ?: workout
        return when (val ch = c.change) {
            is ProposedChange.Move -> {
                val to = TrainingFormat.date(ch.to, thisYear)
                if (on != null) uiText(Res.string.proposal_move, name, on, to) else uiText(Res.string.proposal_move_undated, name, to)
            }
            is ProposedChange.Skip -> if (on != null) uiText(Res.string.proposal_skip, name, on) else uiText(Res.string.proposal_skip_undated, name)
            is ProposedChange.Replace -> {
                val to = withLength(quoted(ch.definition.name))
                if (on != null) uiText(Res.string.proposal_change, name, on, to) else uiText(Res.string.proposal_change_undated, name, to)
            }
            is ProposedChange.Add -> uiText(Res.string.proposal_add, withLength(quoted(ch.definition.name)), TrainingFormat.date(ch.on, thisYear))
        }
    }

    /** What a proposal's state means for you. */
    fun status(p: CoachProposalDto, thisYear: Int): UiText {
        val day = TrainingFormat.date(p.basedOn, thisYear)
        return when (p.status) {
            ProposalStatus.PENDING -> uiText(Res.string.proposal_status_pending, day)
            ProposalStatus.NOTE -> uiText(Res.string.proposal_status_note, day)
            ProposalStatus.APPLIED -> uiText(Res.string.proposal_status_applied, day)
            ProposalStatus.DISMISSED -> uiText(Res.string.proposal_status_dismissed, day)
            ProposalStatus.STALE -> p.staleReason?.let { uiText(Res.string.proposal_status_stale, day, it) }
                ?: uiText(Res.string.proposal_status_stale_plain, day)
        }
    }

    /** Missing facts grouped by reason, so one reason is said once: (reason, as the server wrote it; names). */
    fun missingByReason(snapshot: AthleteSnapshotDto): List<Pair<String, List<UiText>>> =
        snapshot.missing.groupBy { it.reason }.map { (reason, facts) -> reason to facts.map { name(it.path, snapshot) } }

    private fun quoted(name: String): UiText = uiText(Res.string.proposal_quoted, name)

    private val NAMES: Map<String, StringResource> = mapOf(
        "body.ageYears" to Res.string.fact_age,
        "body.weightKg" to Res.string.fact_weight,
        "body.heightCm" to Res.string.fact_height,
        "heart.maxHr" to Res.string.fact_max_hr,
        "heart.restingHr" to Res.string.fact_resting_hr,
        "heart.zones" to Res.string.fact_hr_zones,
        "heart.zonesSource" to Res.string.fact_hr_zones,
        "heart.lactateThresholdHr" to Res.string.fact_threshold_hr,
        "running.weeksWithRunning" to Res.string.fact_weeks_with_running,
        "running.runsPerWeek" to Res.string.fact_runs_per_week,
        "running.longestRunSeconds" to Res.string.fact_longest_run_time,
        "running.longestRunMeters" to Res.string.fact_longest_run_distance,
        "running.zone2PaceSecondsPerKm" to Res.string.fact_zone2_pace,
        "running.zone2PacePreviousSecondsPerKm" to Res.string.fact_zone2_pace_before,
        "running.vo2maxDevice" to Res.string.fact_vo2max_watch,
        "running.vo2maxEstimate" to Res.string.fact_vo2max_estimate,
        "running.thresholdPaceSecondsPerKm" to Res.string.fact_threshold_pace,
        "load.fitness" to Res.string.fact_fitness,
        "load.fatigue" to Res.string.fact_fatigue,
        "load.form" to Res.string.fact_form,
        "compliance.completedShare" to Res.string.fact_planned_done,
    )

    private val WEEK = Regex("""running\.weeks\[(\d+)]\.(\w+)""")
    private val WEEK_FIELDS: Map<String, StringResource> = mapOf(
        "runs" to Res.string.fact_week_runs,
        "seconds" to Res.string.fact_week_time,
        "meters" to Res.string.fact_week_distance,
        "paceSecondsPerKm" to Res.string.fact_week_pace,
    )
    private val RECORD = Regex("""records\[(\d+)]\.seconds""")
    private val RESULT = Regex("""results\[(\d+)]\.(seconds|distanceMeters)""")
    private val WEEKLY_LOAD = Regex("""load\.weekly\[(\d+)]""")
    private const val POUNDS_PER_KG = 2.20462

    /** One decimal with "." as the point; a negative value keeps its "-". */
    private fun oneDecimal(v: Double): String {
        val tenths = (v * 10).roundToInt()
        val sign = if (tenths < 0) "-" else ""
        val abs = kotlin.math.abs(tenths)
        return "$sign${abs / 10}.${abs % 10}"
    }
}
