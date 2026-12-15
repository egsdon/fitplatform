package io.fitplatform.backend.coach.model

import io.fitplatform.backend.coach.proposal.GuardInput
import io.fitplatform.backend.coach.proposal.ProposalGuard
import io.fitplatform.backend.coach.proposal.WeekLimits
import io.fitplatform.contracts.api.ContractsJson
import io.fitplatform.contracts.api.coach.AthleteSnapshotDto
import io.fitplatform.contracts.api.coach.CoachAnswer
import io.fitplatform.contracts.workout.WorkoutDefinition
import io.fitplatform.contracts.workout.WorkoutEstimate
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/**
 * The coach's instructions and what it is given. Instructions are versioned files under `coach/prompts`: a change in
 * wording is a new file and version, and every call logs the version it used.
 */
object CoachPrompts {
    const val WEEKLY_REVIEW = "weekly-review-1"
    const val PURPOSE_WEEKLY_REVIEW = "WEEKLY_REVIEW"

    /** The shape of an answer, from [CoachAnswer] itself. */
    val ANSWER_SCHEMA: JsonObject by lazy { JsonSchemas.of(CoachAnswer.serializer().descriptor) }

    /** Reads answers strictly, unlike the API: an unknown field is an error, not something to skip. */
    val strict = Json {
        ignoreUnknownKeys = false
        explicitNulls = false
    }

    fun system(version: String): String =
        CoachPrompts::class.java.getResource("/coach/prompts/$version.md")?.readText() ?: error("No coach prompt $version")

    /** The data for a weekly review, as JSON: the snapshot, the calendar around it, and the limits of each week. */
    fun weeklyReview(input: GuardInput): String = ContractsJson.encodeToString(
        JsonObject.serializer(),
        buildJsonObject {
            put("today", input.today.toString())
            put("lastDay", ProposalGuard.windowEnd(input.today).toString())
            put("snapshot", ContractsJson.encodeToJsonElement(AthleteSnapshotDto.serializer(), input.snapshot))
            putJsonArray("calendar") {
                input.workouts.sortedWith(compareBy({ it.scheduledOn }, { it.id })).forEach { w ->
                    add(
                        buildJsonObject {
                            put("id", w.id)
                            put("on", w.scheduledOn.toString())
                            put("kind", w.kind.name)
                            w.role?.let { put("role", it.name) }
                            put("status", w.status.name)
                            put("inPlan", w.planId != null)
                            put("estimate", ContractsJson.encodeToJsonElement(WorkoutEstimate.serializer(), w.estimate))
                            put("definition", ContractsJson.encodeToJsonElement(WorkoutDefinition.serializer(), w.definition))
                        },
                    )
                }
            }
            putJsonArray("weeks") { ProposalGuard.limits(input).forEach { add(ContractsJson.encodeToJsonElement(WeekLimits.serializer(), it)) } }
        },
    )

    /** Asks again after an answer that can't be used, saying why. */
    fun retry(problems: List<String>): String =
        "That answer can't be used:\n" + problems.joinToString("\n") { "- $it" } +
            "\nAnswer again with the whole corrected JSON object, and nothing else."
}
