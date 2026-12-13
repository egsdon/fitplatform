package io.fitplatform.contracts.workout

import io.fitplatform.contracts.api.ContractsJson
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class WorkoutSerializationTest {
    @Test
    fun theDocumentedExampleReadsAndWritesExactly() {
        assertEquals(WorkoutSamples.intervals, ContractsJson.decodeFromString(WorkoutDefinition.serializer(), WorkoutSamples.intervalsJson))
        val written = ContractsJson.encodeToString(WorkoutDefinition.serializer(), WorkoutSamples.intervals)
        assertEquals(Json.parseToJsonElement(WorkoutSamples.intervalsJson), Json.parseToJsonElement(written), written)
    }

    @Test
    fun aMissingTargetIsOpenAndUnknownFieldsAreIgnored() {
        val json = """{"sport":"RUNNING","name":"Easy","futureField":1,"steps":[
            {"type":"STEP","intent":"ACTIVE","duration":{"type":"TIME","seconds":1800},"color":"blue"}]}"""
        val definition = ContractsJson.decodeFromString(WorkoutDefinition.serializer(), json)
        assertEquals(WorkoutStep.Single(StepIntent.ACTIVE, StepDuration.Time(1800), StepTarget.Open), definition.steps.single())
        assertEquals(WorkoutDefinition.CURRENT_SCHEMA_VERSION, definition.schemaVersion)
    }

    @Test
    fun everyDurationAndTargetRoundTrips() {
        val steps = listOf(
            StepDuration.LapButton to StepTarget.Speed(8.3, 8.9),
            StepDuration.HeartRateBelow(130) to StepTarget.HeartRate(140, 150),
            StepDuration.HeartRateAbove(160) to StepTarget.Cadence(170, 180),
            StepDuration.Reps(12) to StepTarget.Power(250, 270),
        ).map { (d, t) -> WorkoutStep.Single(StepIntent.OTHER, d, t, notes = "n") }
        val definition = WorkoutSamples.running(*steps.toTypedArray())
        val json = ContractsJson.encodeToString(WorkoutDefinition.serializer(), definition)
        assertEquals(definition, ContractsJson.decodeFromString(WorkoutDefinition.serializer(), json))
        listOf("LAP_BUTTON", "HR_BELOW", "HR_ABOVE", "REPS", "SPEED", "HEART_RATE", "CADENCE", "POWER").forEach {
            kotlin.test.assertTrue("\"type\":\"$it\"" in json, "$it in $json")
        }
    }

    @Test
    fun anUnknownStepTypeIsRejected() {
        val json = """{"sport":"RUNNING","name":"X","steps":[{"type":"TELEPORT"}]}"""
        assertFailsWith<SerializationException> { ContractsJson.decodeFromString(WorkoutDefinition.serializer(), json) }
    }
}
