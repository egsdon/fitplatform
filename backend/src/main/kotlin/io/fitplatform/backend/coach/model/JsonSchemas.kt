package io.fitplatform.backend.coach.model

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.descriptors.PolymorphicKind
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.SerialKind
import kotlinx.serialization.descriptors.StructureKind
import kotlinx.serialization.descriptors.elementDescriptors
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/**
 * A JSON Schema (2020-12) made from a serializable class's descriptor, so the schema the model is given is always the
 * shape the backend reads. Classes and sealed types go in `$defs` (workout steps nest); a sealed type is a `oneOf` of
 * its subclasses, told apart by `type`. Unknown properties are not allowed.
 */
@OptIn(ExperimentalSerializationApi::class)
object JsonSchemas {
    private const val TYPE = "type"
    private val DATES = setOf("kotlinx.datetime.LocalDate", "LocalDate")

    fun of(descriptor: SerialDescriptor): JsonObject {
        val defs = linkedMapOf<String, JsonObject?>()
        // The root inline: providers want an object at the top, not a reference.
        val root = if (descriptor.kind == StructureKind.CLASS) obj(descriptor, defs, discriminator = null) else schema(descriptor, defs)
        return buildJsonObject {
            put("\$schema", "https://json-schema.org/draft/2020-12/schema")
            root.forEach { (k, v) -> put(k, v) }
            putJsonObject("\$defs") { defs.forEach { (name, def) -> put(name, def!!) } }
        }
    }

    private fun schema(d: SerialDescriptor, defs: MutableMap<String, JsonObject?>): JsonObject {
        val plain = when (d.kind) {
            is PrimitiveKind -> primitive(d)
            SerialKind.ENUM -> buildJsonObject {
                put(TYPE, "string")
                putJsonArray("enum") { (0 until d.elementsCount).forEach { add(d.getElementName(it)) } }
            }
            StructureKind.LIST -> buildJsonObject {
                put(TYPE, "array")
                put("items", schema(d.getElementDescriptor(0), defs))
            }
            StructureKind.MAP -> buildJsonObject {
                put(TYPE, "object")
                put("additionalProperties", schema(d.getElementDescriptor(1), defs))
            }
            StructureKind.CLASS, StructureKind.OBJECT, PolymorphicKind.SEALED -> ref(d, defs)
            else -> buildJsonObject {} // contextual or open polymorphism: anything
        }
        return if (d.isNullable) buildJsonObject { putJsonArray("anyOf") { add(plain); add(buildJsonObject { put(TYPE, "null") }) } } else plain
    }

    private fun primitive(d: SerialDescriptor) = buildJsonObject {
        when (d.kind) {
            PrimitiveKind.STRING -> {
                put(TYPE, "string")
                if (d.serialName.removeSuffix("?") in DATES) put("format", "date")
            }
            PrimitiveKind.BOOLEAN -> put(TYPE, "boolean")
            PrimitiveKind.FLOAT, PrimitiveKind.DOUBLE -> put(TYPE, "number")
            else -> put(TYPE, "integer")
        }
    }

    private fun ref(d: SerialDescriptor, defs: MutableMap<String, JsonObject?>): JsonObject {
        val name = d.serialName.removeSuffix("?").substringAfterLast('.').replace(Regex("[^A-Za-z0-9_]"), "_")
        if (name !in defs) {
            defs[name] = null // being made: a nested use refers to it
            defs[name] = if (d.kind == PolymorphicKind.SEALED) sealed(d, defs) else obj(d, defs, discriminator = null)
        }
        return buildJsonObject { put("\$ref", "#/\$defs/$name") }
    }

    private fun sealed(d: SerialDescriptor, defs: MutableMap<String, JsonObject?>) = buildJsonObject {
        putJsonArray("oneOf") {
            d.getElementDescriptor(1).elementDescriptors.forEach { sub -> add(obj(sub, defs, discriminator = sub.serialName)) }
        }
    }

    private fun obj(d: SerialDescriptor, defs: MutableMap<String, JsonObject?>, discriminator: String?) = buildJsonObject {
        put(TYPE, "object")
        putJsonObject("properties") {
            discriminator?.let { putJsonObject(TYPE) { put("const", it) } }
            (0 until d.elementsCount).forEach { i -> put(d.getElementName(i), schema(d.getElementDescriptor(i), defs)) }
        }
        putJsonArray("required") {
            discriminator?.let { add(TYPE) }
            (0 until d.elementsCount).filterNot { d.isElementOptional(it) }.forEach { add(d.getElementName(it)) }
        }
        put("additionalProperties", false)
    }
}
