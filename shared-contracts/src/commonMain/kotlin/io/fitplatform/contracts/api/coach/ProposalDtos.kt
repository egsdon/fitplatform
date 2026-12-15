package io.fitplatform.contracts.api.coach

import io.fitplatform.contracts.api.IsoInstantSerializer
import io.fitplatform.contracts.api.plan.ScheduledWorkoutDto
import io.fitplatform.contracts.workout.WorkoutDefinition
import io.fitplatform.contracts.workout.WorkoutEstimate
import kotlinx.datetime.LocalDate
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.time.Instant

/**
 * What the coach's model must answer with. The backend reads it strictly (an unknown or missing field is an error),
 * then checks it against the training rules; only an answer that passes both becomes a [CoachProposalDto].
 */
@Serializable
data class CoachAnswer(
    /** For you, in plain words: how the last weeks went and what to change, if anything. */
    val summary: String,
    /** The snapshot facts the answer relies on, by path, e.g. `running.weeksWithRunning`. A missing fact can't be cited. */
    val citations: List<String>,
    /** Missing facts that matter here, by path, said rather than guessed. */
    val unknowns: List<String>,
    /** Empty when nothing should change. */
    val changes: List<ProposedChange>,
)

/** One change to the calendar. Nothing changes until you apply the proposal. */
@Serializable
sealed interface ProposedChange {
    /** Why, in a sentence. */
    val reason: String

    @Serializable
    @SerialName("MOVE")
    data class Move(val workoutId: String, val to: LocalDate, override val reason: String) : ProposedChange

    /** The workout stays on its day as something else, e.g. an easier run. */
    @Serializable
    @SerialName("REPLACE")
    data class Replace(val workoutId: String, val definition: WorkoutDefinition, override val reason: String) : ProposedChange

    @Serializable
    @SerialName("SKIP")
    data class Skip(val workoutId: String, override val reason: String) : ProposedChange

    @Serializable
    @SerialName("ADD")
    data class Add(val on: LocalDate, val definition: WorkoutDefinition, override val reason: String) : ProposedChange
}

@Serializable
enum class ProposalStatus {
    /** Waiting for you to apply or dismiss it. */
    PENDING,
    APPLIED,
    DISMISSED,

    /** The calendar changed since, or a newer review replaced it; it can no longer be applied. */
    STALE,

    /** The review proposed no changes: there is nothing to apply. */
    NOTE,
}

@Serializable
data class ProposalChangeDto(
    val change: ProposedChange,
    /** The workout as it was when proposed; null for an added one. Applying checks it hasn't changed since. */
    val before: ScheduledWorkoutDto? = null,
    /** For a new definition (replace, add): calculated from it, an estimate. */
    val estimate: WorkoutEstimate? = null,
)

/** A fact the proposal relies on, as it was in the snapshot. */
@Serializable
data class CitedFactDto(val path: String, val fact: SnapshotFact)

@Serializable
data class CoachProposalDto(
    val id: String,
    val status: ProposalStatus,
    val summary: String,
    val changes: List<ProposalChangeDto>,
    val citations: List<CitedFactDto>,
    val unknowns: List<MissingFactDto>,
    /** The day of the snapshot it was made from. */
    val basedOn: LocalDate,
    /** The model that wrote it and the version of the instructions it was given. */
    val model: String,
    val promptVersion: String,
    @Serializable(with = IsoInstantSerializer::class)
    val createdAt: Instant,
    @Serializable(with = IsoInstantSerializer::class)
    val decidedAt: Instant? = null,
    /** Why it can no longer be applied, when [status] is STALE. */
    val staleReason: String? = null,
)

@Serializable
data class CoachProposalListDto(
    val items: List<CoachProposalDto>,
    /** Whether the coach's language model is set up on the server: without it there are no reviews. */
    val modelConnected: Boolean,
)
