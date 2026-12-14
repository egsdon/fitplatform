package io.fitplatform.backend.coach

import io.fitplatform.contracts.api.ContractsJson
import io.fitplatform.contracts.api.coach.AthleteSnapshotDto
import io.fitplatform.contracts.api.coach.SnapshotFact
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/**
 * Every fact in a snapshot by its path, e.g. `heart.maxHr`, `running.weeks[7].seconds`, `load.weekly[3]`: the paths
 * the coach cites. Read from the snapshot's JSON, so a new fact gets a path without a change here.
 */
object SnapshotFacts {
    /** Not facts about you: the plan has its own summary, and missing lists what's missing. */
    private val SKIPPED = setOf("plan", "missing")

    fun of(snapshot: AthleteSnapshotDto): Map<String, SnapshotFact> = buildMap {
        walk(ContractsJson.encodeToJsonElement(AthleteSnapshotDto.serializer(), snapshot), "") { path, fact -> put(path, fact) }
    }

    private fun walk(element: JsonElement, path: String, found: (String, SnapshotFact) -> Unit) {
        when (element) {
            is JsonObject ->
                if ("provenance" in element) {
                    found(path, ContractsJson.decodeFromJsonElement(SnapshotFact.serializer(), element))
                } else {
                    element.forEach { (key, value) -> if (path.isNotEmpty() || key !in SKIPPED) walk(value, if (path.isEmpty()) key else "$path.$key", found) }
                }
            is JsonArray -> element.forEachIndexed { i, value -> walk(value, "$path[$i]", found) }
            else -> Unit
        }
    }
}
