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
import io.fitplatform.contracts.workout.WorkoutText
import io.fitplatform.shared.activities.ActivityFormat
import io.fitplatform.shared.calendar.TrainingFormat
import kotlin.math.roundToInt

/** What a fact's number is, for showing it. */
enum class FactKind { BPM, PACE, SECONDS, METERS, COUNT, DECIMAL, LOAD, SHARE, KG, CM, YEARS }

/** The athlete snapshot as text: values in your units, where each came from, and what is missing. */
object CoachFormat {
    fun source(p: Provenance): String = when (p) {
        Provenance.MEASURED -> "Measured"
        Provenance.CALCULATED -> "Calculated"
        Provenance.USER_ENTERED -> "Entered"
        Provenance.MISSING -> "Missing"
    }

    fun sourceMeaning(p: Provenance): String = when (p) {
        Provenance.MEASURED -> "recorded by your watch"
        Provenance.CALCULATED -> "worked out here from what was recorded"
        Provenance.USER_ENTERED -> "typed in by you"
        Provenance.MISSING -> "not known, and not guessed"
    }

    /** The value in your units, or null for a missing fact. */
    fun value(fact: SnapshotFact, kind: FactKind, units: UnitSystem): String? {
        val v = fact.value ?: return null
        return when (kind) {
            FactKind.BPM -> "${v.roundToInt()} bpm"
            FactKind.PACE -> if (v > 0) ActivityFormat.pace(1000.0 / v, units) else null
            FactKind.SECONDS -> ActivityFormat.duration(v)
            FactKind.METERS -> ActivityFormat.distance(v, units)
            FactKind.COUNT -> v.roundToInt().toString()
            FactKind.DECIMAL -> oneDecimal(v)
            FactKind.LOAD -> v.roundToInt().toString()
            FactKind.SHARE -> "${(v * 100).roundToInt()} %"
            FactKind.KG -> if (units == UnitSystem.IMPERIAL) "${(v * POUNDS_PER_KG).roundToInt()} lb" else "${oneDecimal(v)} kg"
            FactKind.CM -> "${v.roundToInt()} cm"
            FactKind.YEARS -> "${v.roundToInt()}"
        }
    }

    fun sex(sex: Sex): String? = when (sex) {
        Sex.FEMALE -> "Female"
        Sex.MALE -> "Male"
        Sex.OTHER -> "Other"
        Sex.UNSPECIFIED -> null
    }

    /** "3 runs · 1:50:00 · 18.00 km · 5:00 /km"; "No runs". A line breaks only between parts. */
    fun weekLine(week: RunningWeekSnapshotDto, units: UnitSystem): String {
        val runs = week.runs.value?.roundToInt() ?: 0
        if (runs == 0) return "No runs"
        return listOfNotNull(
            if (runs == 1) "1 run" else "$runs runs",
            value(week.seconds, FactKind.SECONDS, units),
            value(week.meters, FactKind.METERS, units),
            value(week.paceSecondsPerKm, FactKind.PACE, units),
        ).joinToString(" · ") { it.replace(' ', NBSP) }
    }

    /** What a snapshot path is called on screen, e.g. `heart.maxHr` is "Max heart rate". */
    fun name(path: String, snapshot: AthleteSnapshotDto): String {
        WEEK.matchEntire(path)?.let { m ->
            val week = snapshot.running.weeks.getOrNull(m.groupValues[1].toInt())
            val what = WEEK_FIELDS[m.groupValues[2]] ?: m.groupValues[2]
            return "$what, week of ${week?.startsOn?.let { "${it.day} ${month(it.month.ordinal)}" } ?: "?"}"
        }
        RECORD.matchEntire(path)?.let { m ->
            snapshot.records.getOrNull(m.groupValues[1].toInt())?.let { return "Fastest ${ActivityFormat.effortLabel(it.type).lowercase()}" }
        }
        RESULT.matchEntire(path)?.let { m ->
            snapshot.results.getOrNull(m.groupValues[1].toInt())?.let { r ->
                return "Race ${if (m.groupValues[2] == "seconds") "time" else "distance"}, ${TrainingFormat.date(r.on, snapshot.asOf.year)}"
            }
        }
        WEEKLY_LOAD.matchEntire(path)?.let { m ->
            return when (val back = 3 - m.groupValues[1].toInt()) {
                0 -> "Load this week"
                1 -> "Load last week"
                else -> "Load $back weeks ago"
            }
        }
        return NAMES[path] ?: path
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
    fun change(c: ProposalChangeDto, thisYear: Int): String {
        val name = c.before?.let { "“${it.definition.name}”" } ?: "a workout"
        val on = c.before?.let { TrainingFormat.date(it.scheduledOn, thisYear) }
        val length = c.estimate?.durationSeconds?.let { ", ${WorkoutText.time(it)}" }.orEmpty()
        return when (val ch = c.change) {
            is ProposedChange.Move -> "Move $name${on?.let { " from $it" }.orEmpty()} to ${TrainingFormat.date(ch.to, thisYear)}"
            is ProposedChange.Skip -> "Skip $name${on?.let { " on $it" }.orEmpty()}"
            is ProposedChange.Replace -> "Change $name${on?.let { " on $it" }.orEmpty()} to “${ch.definition.name}”$length"
            is ProposedChange.Add -> "Add “${ch.definition.name}”$length, on ${TrainingFormat.date(ch.on, thisYear)}"
        }
    }

    /** What a proposal's state means for you. */
    fun status(p: CoachProposalDto, thisYear: Int): String {
        val day = TrainingFormat.date(p.basedOn, thisYear)
        return when (p.status) {
            ProposalStatus.PENDING -> "Proposed $day: nothing changes until you apply it."
            ProposalStatus.NOTE -> "Review of $day: no changes proposed."
            ProposalStatus.APPLIED -> "Proposed $day, and applied."
            ProposalStatus.DISMISSED -> "Proposed $day, and dismissed."
            ProposalStatus.STALE -> "Proposed $day; out of date${p.staleReason?.let { ": $it" } ?: "."}"
        }
    }

    /** Missing facts grouped by reason, so one reason is said once: (reason, names). */
    fun missingByReason(snapshot: AthleteSnapshotDto): List<Pair<String, List<String>>> =
        snapshot.missing.groupBy { it.reason }.map { (reason, facts) -> reason to facts.map { name(it.path, snapshot) } }

    private const val NBSP = ' '

    private val NAMES = mapOf(
        "body.ageYears" to "Age",
        "body.weightKg" to "Weight",
        "body.heightCm" to "Height",
        "heart.maxHr" to "Max heart rate",
        "heart.restingHr" to "Resting heart rate",
        "heart.zones" to "Heart-rate zones",
        "heart.zonesSource" to "Heart-rate zones",
        "heart.lactateThresholdHr" to "Lactate threshold heart rate",
        "running.weeksWithRunning" to "Weeks with running",
        "running.runsPerWeek" to "Runs a week",
        "running.longestRunSeconds" to "Longest run (time)",
        "running.longestRunMeters" to "Longest run (distance)",
        "running.zone2PaceSecondsPerKm" to "Zone 2 pace (last 4 weeks)",
        "running.zone2PacePreviousSecondsPerKm" to "Zone 2 pace (4 weeks before)",
        "running.vo2maxDevice" to "VO2max from a watch",
        "running.vo2maxEstimate" to "VO2max estimate",
        "running.thresholdPaceSecondsPerKm" to "Threshold pace",
        "load.fitness" to "Fitness",
        "load.fatigue" to "Fatigue",
        "load.form" to "Form",
        "compliance.completedShare" to "Planned workouts done",
    )

    private val WEEK = Regex("""running\.weeks\[(\d+)]\.(\w+)""")
    private val WEEK_FIELDS = mapOf("runs" to "Runs", "seconds" to "Running time", "meters" to "Distance", "paceSecondsPerKm" to "Pace")
    private val RECORD = Regex("""records\[(\d+)]\.seconds""")
    private val RESULT = Regex("""results\[(\d+)]\.(seconds|distanceMeters)""")
    private val WEEKLY_LOAD = Regex("""load\.weekly\[(\d+)]""")
    private const val POUNDS_PER_KG = 2.20462

    private fun month(ordinal: Int) = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")[ordinal]

    private fun oneDecimal(v: Double): String {
        val tenths = (v * 10).roundToInt()
        val sign = if (tenths < 0) "-" else ""
        val abs = kotlin.math.abs(tenths)
        return "$sign${abs / 10}.${abs % 10}"
    }
}
