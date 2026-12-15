package io.fitplatform.backend.coach

import io.fitplatform.backend.coach.model.CoachPrompts
import io.fitplatform.contracts.api.ContractsJson
import io.fitplatform.contracts.api.coach.CoachAnswer
import io.fitplatform.contracts.api.coach.ProposedChange
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.workout.StepDuration
import io.fitplatform.contracts.workout.StepIntent
import io.fitplatform.contracts.workout.WorkoutDefinition
import io.fitplatform.contracts.workout.WorkoutStep
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class CoachPromptsTest {
    private val schema = CoachPrompts.ANSWER_SCHEMA
    private fun JsonObject.obj(vararg path: String): JsonObject = path.fold(this) { o, key -> o.getValue(key).jsonObject }
    private fun JsonArray.strings() = map { it.jsonPrimitive.content }

    @Test
    fun `the answer schema is the answer class, closed, with each kind of change`() {
        assertEquals(listOf("summary", "citations", "unknowns", "changes"), schema.getValue("required").jsonArray.strings())
        assertEquals("false", schema.getValue("additionalProperties").jsonPrimitive.content)

        val changes = schema.obj("\$defs", "ProposedChange").getValue("oneOf").jsonArray.map { it.jsonObject }
        val kinds = changes.map { it.obj("properties", "type").getValue("const").jsonPrimitive.content }
        assertEquals(listOf("ADD", "MOVE", "REPLACE", "SKIP"), kinds)
        val move = changes[kinds.indexOf("MOVE")]
        assertEquals(listOf("type", "workoutId", "to", "reason"), move.getValue("required").jsonArray.strings())
        assertEquals("date", move.obj("properties", "to").getValue("format").jsonPrimitive.content)

        // Steps nest: a repeat's steps refer back to the step type.
        val repeat = schema.obj("\$defs", "WorkoutStep").getValue("oneOf").jsonArray.map { it.jsonObject }.single { it.obj("properties", "type")["const"]!!.jsonPrimitive.content == "REPEAT" }
        assertEquals("#/\$defs/WorkoutStep", repeat.obj("properties", "steps", "items").getValue("\$ref").jsonPrimitive.content)
        // A field with a default may be left out.
        assertTrue("schemaVersion" !in schema.obj("\$defs", "WorkoutDefinition").getValue("required").jsonArray.strings())
    }

    @Test
    fun `answers are read strictly, and what is written can be read back`() {
        val answer = CoachAnswer(
            "Rest.", listOf("load.form"), emptyList(),
            listOf(ProposedChange.Add(LocalDate(2026, 12, 18), WorkoutDefinition(sport = Sport.RUNNING, name = "Easy", steps = listOf(WorkoutStep.Single(StepIntent.ACTIVE, StepDuration.Time(1200)))), "Easy.")),
        )
        assertEquals(answer, CoachPrompts.strict.decodeFromString(CoachAnswer.serializer(), ContractsJson.encodeToString(CoachAnswer.serializer(), answer)))
        assertFailsWith<IllegalArgumentException> {
            CoachPrompts.strict.decodeFromString(CoachAnswer.serializer(), """{"summary":"x","citations":[],"unknowns":[],"changes":[],"extra":1}""")
        }
        assertFailsWith<IllegalArgumentException> { CoachPrompts.strict.decodeFromString(CoachAnswer.serializer(), """{"summary":"x"}""") }
    }

    @Test
    fun `the instructions are versioned files that say not to guess`() {
        val text = CoachPrompts.system(CoachPrompts.WEEKLY_REVIEW)
        assertTrue("Never estimate, guess or make up a metric" in text)
        assertTrue("MISSING" in text && "maxSeconds" in text)
        assertFailsWith<IllegalStateException> { CoachPrompts.system("weekly-review-0") }
    }
}
