package io.fitplatform.contracts.api.coach

import io.fitplatform.contracts.api.IsoInstantSerializer
import io.fitplatform.contracts.api.activity.EffortType
import io.fitplatform.contracts.api.plan.PlanSummaryDto
import io.fitplatform.contracts.api.profile.Sex
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable
import kotlin.time.Instant

/**
 * Where a number in the athlete snapshot came from.
 *
 * - `MEASURED`: recorded by a device (the watch's time, distance and heart rate), or a sum or count of such records.
 * - `CALCULATED`: worked out here from recorded data, by the method the fact names.
 * - `USER_ENTERED`: typed in by you.
 * - `MISSING`: not known. The fact says why; nothing is filled in.
 */
@Serializable
enum class Provenance { MEASURED, CALCULATED, USER_ENTERED, MISSING }

/**
 * One number the coach may use, with where it came from. The unit is in the field's name. A `MISSING` fact has no
 * [value] and its [note] says why; any other fact has a value. [method] names how a `CALCULATED` fact was worked
 * out. [note] may also qualify a value (how much data it rests on). [activityIds] are the activities it comes from,
 * when it comes from a few.
 */
@Serializable
data class SnapshotFact(
    val value: Double? = null,
    val provenance: Provenance,
    val method: String? = null,
    val note: String? = null,
    val activityIds: List<String> = emptyList(),
)

/**
 * `GET /coach/snapshot`: what the coach knows about you, built by fixed rules from your profile, activities, plans
 * and workouts. The coach is given this and nothing else about you, and must not use a number that is not in it.
 * Only activities uploaded here count: a run that is not here is not known.
 */
@Serializable
data class AthleteSnapshotDto(
    /** Your today, in your time zone. Weeks run Monday to Sunday. */
    val asOf: LocalDate,
    @Serializable(with = IsoInstantSerializer::class)
    val generatedAt: Instant,
    val body: BodySnapshotDto,
    val heart: HeartSnapshotDto,
    val running: RunningSnapshotDto,
    val load: LoadSnapshotDto,
    /** Your fastest time for each distance, from all your runs. */
    val records: List<RecordSnapshotDto>,
    /** Race results: races on your calendar done with a run, and results you entered for a plan. Newest first. */
    val results: List<ResultSnapshotDto>,
    val compliance: ComplianceSnapshotDto,
    /** The active or paused plan; null without one. */
    val plan: PlanSummaryDto? = null,
    /** Every missing fact, by its path in this snapshot (e.g. `heart.maxHr`), and why it is missing. */
    val missing: List<MissingFactDto>,
    /** Some of these facts come from activities recorded on Garmin devices, which the screen says (Garmin's terms). */
    val garminSourced: Boolean = false,
)

@Serializable
data class BodySnapshotDto(
    val ageYears: SnapshotFact,
    val weightKg: SnapshotFact,
    val heightCm: SnapshotFact,
    /** As you entered it; `UNSPECIFIED` when not given. */
    val sex: Sex,
)

@Serializable
data class HeartSnapshotDto(
    val maxHr: SnapshotFact,
    val restingHr: SnapshotFact,
    /** Heart-rate zones 1 to 5 from your max heart rate; empty without one. */
    val zones: List<HeartRateZoneDto>,
    /** How [zones] were worked out, or why there are none. */
    val zonesSource: SnapshotFact,
    val lactateThresholdHr: SnapshotFact,
)

@Serializable
data class HeartRateZoneDto(val zone: Int, val minBpm: Int, val maxBpm: Int)

@Serializable
data class RunningSnapshotDto(
    /** The last [weeks].size weeks of running, oldest first; the last is this week so far. */
    val weeks: List<RunningWeekSnapshotDto>,
    /** Weeks with at least one run, of the full weeks before this one. */
    val weeksWithRunning: SnapshotFact,
    /** Runs a week on average, over the full weeks before this one. */
    val runsPerWeek: SnapshotFact,
    /** The longest run in the last 4 weeks. */
    val longestRunSeconds: SnapshotFact,
    val longestRunMeters: SnapshotFact,
    /** Average pace of your runs in heart-rate zone 2, the last 4 weeks and the 4 before: a trend in aerobic fitness. */
    val zone2PaceSecondsPerKm: SnapshotFact,
    val zone2PacePreviousSecondsPerKm: SnapshotFact,
    /** VO2max as a Garmin watch measures it. */
    val vo2maxDevice: SnapshotFact,
    /** VO2max implied by your fastest recent efforts: an estimate, lower when those runs weren't all-out. */
    val vo2maxEstimate: SnapshotFact,
    /** Pace you could hold for about an hour, from the same efforts. */
    val thresholdPaceSecondsPerKm: SnapshotFact,
)

/** One week of running. Time is timer time (elapsed time for a file without it). */
@Serializable
data class RunningWeekSnapshotDto(
    val startsOn: LocalDate,
    val runs: SnapshotFact,
    val seconds: SnapshotFact,
    val meters: SnapshotFact,
    val paceSecondsPerKm: SnapshotFact,
)

/**
 * Training load from every sport: fitness (the 42-day average of daily load), fatigue (the 7-day average) and form
 * (fitness minus fatigue). Each activity's load is its Edwards load from heart rate.
 */
@Serializable
data class LoadSnapshotDto(
    val fitness: SnapshotFact,
    val fatigue: SnapshotFact,
    val form: SnapshotFact,
    /** Load this week so far, and in each of the 3 weeks before, oldest first. */
    val weekly: List<SnapshotFact>,
)

@Serializable
data class RecordSnapshotDto(
    val type: EffortType,
    val seconds: SnapshotFact,
    val achievedOn: LocalDate,
)

@Serializable
data class ResultSnapshotDto(
    val on: LocalDate,
    val distanceMeters: SnapshotFact,
    val seconds: SnapshotFact,
)

/** Planned workouts in the 4 weeks up to yesterday, and what became of them. */
@Serializable
data class ComplianceSnapshotDto(
    val from: LocalDate,
    val to: LocalDate,
    val planned: Int,
    val completed: Int,
    val skipped: Int,
    /** Still planned, its day gone by. */
    val missed: Int,
    /** Completed out of planned. */
    val completedShare: SnapshotFact,
)

@Serializable
data class MissingFactDto(val path: String, val reason: String)
