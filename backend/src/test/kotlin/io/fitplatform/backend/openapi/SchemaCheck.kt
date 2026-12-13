package io.fitplatform.backend.openapi

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

/**
 * Checks JSON against a schema of the generated document, more strictly than JSON Schema does: it also
 * rejects fields the schema does not declare, so a renamed or undocumented field fails the test. (The document
 * itself allows unknown fields, because clients ignore them.) Understands what [OpenApiGenerator] writes.
 */
class SchemaCheck(private val document: JsonObject) {

    fun errors(value: JsonElement, schema: JsonObject, at: String = "$"): List<String> =
        mutableListOf<String>().also { check(value, schema, at, it) }

    private fun check(value: JsonElement, schema: JsonObject, at: String, errors: MutableList<String>) {
        schema["\$ref"]?.let { return check(value, resolve(it.jsonPrimitive.content), at, errors) }
        schema["anyOf"]?.let { options ->
            if (options.jsonArray.none { errors(value, it.jsonObject, at).isEmpty() }) errors += "$at: matches no anyOf option: $value"
            return
        }
        schema["oneOf"]?.let { options ->
            // With a discriminator the field names the option; it must exist and match.
            val discriminator = schema["discriminator"]?.jsonObject
            if (discriminator != null) {
                val field = discriminator.getValue("propertyName").jsonPrimitive.content
                val tag = (value as? JsonObject)?.get(field)?.jsonPrimitive?.content
                    ?: return run { errors += "$at: no $field field to choose the variant: $value" }
                val ref = discriminator["mapping"]?.jsonObject?.get(tag)?.jsonPrimitive?.content
                    ?: return run { errors += "$at: $field $tag is not one of the documented variants" }
                return check(value, resolve(ref), at, errors)
            }
            val matching = options.jsonArray.count { errors(value, it.jsonObject, at).isEmpty() }
            if (matching != 1) errors += "$at: matches $matching oneOf options instead of one: $value"
            return
        }
        schema["const"]?.let { expected -> if (value != expected) errors += "$at: expected $expected, got $value" }
        schema["type"]?.let { type ->
            val types = if (type is JsonArray) type.map { it.jsonPrimitive.content } else listOf(type.jsonPrimitive.content)
            if (types.none { hasType(value, it) }) return run { errors += "$at: expected ${types.joinToString(" or ")}, got $value" }
        }
        if (value is JsonNull) return
        schema["enum"]?.let { values -> if (value !in values.jsonArray) errors += "$at: $value is not one of $values" }
        schema["format"]?.let { format -> formatError(value, format.jsonPrimitive.content)?.let { errors += "$at: $it" } }
        when (value) {
            is JsonObject -> {
                val properties = schema["properties"]?.jsonObject
                val others = schema["additionalProperties"]?.jsonObject
                val names = schema["propertyNames"]?.jsonObject
                schema["required"]?.jsonArray?.map { it.jsonPrimitive.content }?.forEach {
                    if (it !in value) errors += "$at: required field $it is missing"
                }
                value.forEach { (name, field) ->
                    names?.let { errors += errors(JsonPrimitive(name), it, "$at.$name (name)") }
                    val fieldSchema = properties?.get(name)?.jsonObject ?: others
                    if (fieldSchema == null) errors += "$at: field $name is not in the document" else check(field, fieldSchema, "$at.$name", errors)
                }
            }
            is JsonArray -> schema["items"]?.jsonObject?.let { items ->
                value.forEachIndexed { i, item -> check(item, items, "$at[$i]", errors) }
            }
            else -> Unit
        }
    }

    private fun hasType(value: JsonElement, type: String): Boolean = when (type) {
        "null" -> value is JsonNull
        "object" -> value is JsonObject
        "array" -> value is JsonArray
        else -> value is JsonPrimitive && value !is JsonNull && when (type) {
            "string" -> value.isString
            "boolean" -> !value.isString && value.booleanOrNull != null
            "integer" -> !value.isString && value.content.toLongOrNull() != null
            "number" -> !value.isString && value.doubleOrNull != null
            else -> error("Unknown type $type")
        }
    }

    private fun formatError(value: JsonElement, format: String): String? {
        val text = (value as? JsonPrimitive)?.content ?: return "format $format on a non-scalar"
        val ok = when (format) {
            "date-time" -> runCatching { Instant.parse(text) }.isSuccess
            "date" -> runCatching { LocalDate.parse(text) }.isSuccess
            "uuid" -> runCatching { UUID.fromString(text) }.isSuccess
            "int32" -> text.toLongOrNull()?.let { it in Int.MIN_VALUE..Int.MAX_VALUE } == true
            "int64", "double", "float" -> true
            else -> error("Unknown format $format")
        }
        return if (ok) null else "$value is not a valid $format"
    }

    private fun resolve(ref: String): JsonObject {
        require(ref.startsWith("#/")) { "Only local references: $ref" }
        return ref.removePrefix("#/").split('/').fold(document as JsonElement) { node, key ->
            node.jsonObject[key] ?: error("Unresolved reference $ref")
        }.jsonObject
    }
}
