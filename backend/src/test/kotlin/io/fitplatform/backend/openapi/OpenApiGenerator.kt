package io.fitplatform.backend.openapi

import io.fitplatform.backend.FitPlatformApplication
import io.fitplatform.backend.config.SecurityConfig
import io.fitplatform.backend.idempotency.IdempotencyFilter
import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.ContractsJson
import io.fitplatform.contracts.api.error.ApiProblem
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.descriptors.PolymorphicKind
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.SerialKind
import kotlinx.serialization.descriptors.StructureKind
import kotlinx.serialization.descriptors.nonNullOriginal
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import kotlinx.serialization.serializer
import org.springframework.core.MethodParameter
import org.springframework.core.annotation.AnnotatedElementUtils
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.http.server.PathContainer
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestHeader
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RequestPart
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.ValueConstants
import org.springframework.web.method.HandlerMethod
import org.springframework.web.multipart.MultipartFile
import jakarta.servlet.http.HttpServletResponse
import org.springframework.web.servlet.mvc.method.RequestMappingInfo
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping
import org.springframework.web.util.pattern.PathPatternParser
import java.util.UUID
import kotlin.reflect.KType
import kotlin.reflect.full.valueParameters
import kotlin.reflect.full.withNullability
import kotlin.reflect.jvm.jvmErasure
import kotlin.reflect.jvm.kotlinFunction

/**
 * Builds the OpenAPI 3.1 document of the API from the code itself, so it cannot describe an API that does
 * not exist:
 * - paths, methods, parameters and success statuses from Spring's request mappings;
 * - JSON schemas from kotlinx.serialization, which is what writes and reads the JSON on both sides
 *   (see ContractsJson): field names, which fields are always present, enums, date formats;
 * - which operations need a token from [SecurityConfig.PUBLIC_PATHS], and which take `Idempotency-Key`
 *   from [IdempotencyFilter.appliesTo];
 * - the rest (summaries, parameter meanings and limits) from [operationNotes].
 *
 * Anything it does not know how to describe makes it fail rather than guess.
 */
@OptIn(ExperimentalSerializationApi::class)
class OpenApiGenerator(
    private val mappings: RequestMappingHandlerMapping,
    private val notes: Map<String, OperationNotes> = operationNotes,
) {
    private val schemas = SchemaRegistry()
    private val publicPaths = SecurityConfig.PUBLIC_PATHS.map(PathPatternParser.defaultInstance::parse)

    fun generate(): JsonObject {
        val operations = mappings.handlerMethods.filter { (_, handler) -> isAppCode(handler.beanType) }.flatMap { (info, handler) ->
            info.patternValues.filter { it.startsWith(ApiPaths.BASE) }.flatMap { path ->
                info.methodsCondition.methods.map { operation(path, it.name.lowercase(), info, handler) }
            }
        }
        val ids = operations.map { it.id }
        ids.groupBy { it }.filterValues { it.size > 1 }.keys.let { require(it.isEmpty()) { "Duplicate operationIds: $it" } }
        (notes.keys - ids.toSet()).let { require(it.isEmpty()) { "OperationNotes for operations that do not exist: $it" } }

        val problem = schemas.schemaFor(ApiProblem.serializer().descriptor, Direction.RESPONSE)
        return buildJsonObject {
            put("openapi", "3.1.0")
            putJsonObject("info") {
                put("title", "FitPlatform API")
                put("version", "v1")
                put(
                    "description",
                    "Generated from the backend's code by OpenApiDocumentTest: do not edit by hand, run " +
                        "`./gradlew :backend:updateOpenApi`. Conventions (errors, idempotency, versions, units) " +
                        "are in docs/03-api-contracts.md.",
                )
            }
            putJsonArray("servers") { addJsonObject { put("url", "/") } }
            putJsonArray("security") { addJsonObject { putJsonArray(BEARER) {} } }
            putJsonArray("tags") {
                operations.map { it.tag }.distinct().sorted().forEach { tag ->
                    addJsonObject {
                        put("name", tag)
                        put("description", TAG_DESCRIPTIONS[tag] ?: error("Add a description for the tag $tag"))
                    }
                }
            }
            putJsonObject("paths") {
                operations.groupBy { it.path }.toSortedMap().forEach { (path, ops) ->
                    putJsonObject(path) {
                        ops.sortedBy { METHOD_ORDER.indexOf(it.method) }.forEach { put(it.method, it.json) }
                    }
                }
            }
            putJsonObject("components") {
                put("schemas", schemas.components())
                putJsonObject("responses") {
                    putJsonObject(PROBLEM) {
                        put("description", "An error: RFC 9457 problem details with a stable `code`.")
                        putJsonObject("content") { putJsonObject(ApiPaths.PROBLEM_CONTENT_TYPE) { put("schema", problem) } }
                    }
                    putJsonObject(BAD_REQUEST) {
                        put(
                            "description",
                            "The request is invalid: `VALIDATION_FAILED` with `fieldErrors` naming each bad field, " +
                                "or `MALFORMED_REQUEST` when it cannot be read.",
                        )
                        putJsonObject("content") { putJsonObject(ApiPaths.PROBLEM_CONTENT_TYPE) { put("schema", problem) } }
                    }
                    putJsonObject(UNAUTHENTICATED) {
                        put("description", "No access token, or an invalid or expired one (`code`: `UNAUTHENTICATED`).")
                        putJsonObject("content") { putJsonObject(ApiPaths.PROBLEM_CONTENT_TYPE) { put("schema", problem) } }
                    }
                }
                putJsonObject("parameters") {
                    putJsonObject(IDEMPOTENCY_KEY) {
                        put("name", ApiPaths.HEADER_IDEMPOTENCY_KEY)
                        put("in", "header")
                        put("required", false)
                        put(
                            "description",
                            "A UUID that makes this write safe to retry: repeating it with the same key and body " +
                                "replays the first response (`Idempotent-Replayed: true`) instead of running it again. " +
                                "Kept for 24 hours.",
                        )
                        putJsonObject("schema") { put("type", "string"); put("maxLength", 100) }
                    }
                }
                putJsonObject("securitySchemes") {
                    putJsonObject(BEARER) {
                        put("type", "http")
                        put("scheme", "bearer")
                        put("bearerFormat", "JWT")
                        put("description", "The `accessToken` from sign-in or refresh.")
                    }
                }
            }
        }
    }

    /** The application's own controllers, not ones that tests add (they share the test application context). */
    private fun isAppCode(type: Class<*>): Boolean =
        type.protectionDomain.codeSource?.location == FitPlatformApplication::class.java.protectionDomain.codeSource?.location

    private class Operation(val path: String, val method: String, val id: String, val tag: String, val json: JsonObject)

    private fun operation(path: String, method: String, info: RequestMappingInfo, handler: HandlerMethod): Operation {
        val tag = handler.beanType.simpleName.removeSuffix("Controller")
        val id = tag.replaceFirstChar(Char::lowercase) + handler.method.name.replaceFirstChar(Char::uppercase)
        val note = notes[id] ?: error("Add OperationNotes for $id ($method $path)")
        val function = handler.method.kotlinFunction ?: error("$id is not a Kotlin function")
        val secured = publicPaths.none { it.matches(PathContainer.parsePath(path)) }

        val parameters = mutableListOf<JsonObject>()
        var body: JsonObject? = null
        var bodyContentType: String? = null
        val described = mutableSetOf<String>()
        handler.methodParameters.zip(function.valueParameters).forEach { (javaParam, param) ->
            fun named(name: String, value: String) = name.ifEmpty { value }.ifEmpty { param.name!! }.also { described += it }
            when {
                javaParam.has<AuthenticationPrincipal>() -> Unit
                param.type.jvmErasure == HttpServletResponse::class -> require(note.fileResponse != null) {
                    "$id writes the response itself: say what it is in OperationNotes.fileResponse"
                }
                javaParam.has<PathVariable>() -> javaParam.get<PathVariable>().let {
                    parameters += parameter(named(it.name, it.value), "path", true, param.type, null, note)
                }
                javaParam.has<RequestParam>() -> javaParam.get<RequestParam>().let {
                    parameters += parameter(named(it.name, it.value), "query", it.required, param.type, it.defaultValue, note)
                }
                javaParam.has<RequestHeader>() -> javaParam.get<RequestHeader>().let {
                    parameters += parameter(named(it.name, it.value), "header", it.required, param.type, it.defaultValue, note)
                }
                javaParam.has<RequestBody>() -> {
                    val contentType = "application/json"
                    bodyContentType = contentType
                    body = buildJsonObject {
                        put("required", javaParam.get<RequestBody>().required && !param.type.isMarkedNullable)
                        putJsonObject("content") {
                            putJsonObject(contentType) {
                                put("schema", schemas.schemaFor(serializer(param.type).descriptor, Direction.REQUEST))
                            }
                        }
                    }
                }
                javaParam.has<RequestPart>() -> {
                    require(param.type.jvmErasure == MultipartFile::class) { "$id: only file parts are supported" }
                    val part = javaParam.get<RequestPart>().let { named(it.name, it.value) }
                    val contentType = "multipart/form-data"
                    bodyContentType = contentType
                    body = buildJsonObject {
                        put("required", true)
                        putJsonObject("content") {
                            putJsonObject(contentType) {
                                putJsonObject("schema") {
                                    put("type", "object")
                                    putJsonArray("required") { add(part) }
                                    putJsonObject("properties") {
                                        putJsonObject(part) {
                                            put("type", "string")
                                            put("contentMediaType", "application/octet-stream")
                                            note.params[part]?.let { put("description", it.description) }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                else -> error("$id: parameter ${param.name} is bound in a way OpenApiGenerator does not know yet")
            }
        }
        (note.params.keys - described).let { require(it.isEmpty()) { "$id: OperationNotes for unknown parameters $it" } }
        bodyContentType = info.consumesCondition.consumableMediaTypes.firstOrNull()?.toString() ?: bodyContentType

        val status = AnnotatedElementUtils.findMergedAnnotation(handler.method, ResponseStatus::class.java)?.code
        val returned = function.returnType.let {
            if (it.jvmErasure == ResponseEntity::class) it.arguments.single().type!! else it
        }.takeUnless { it.jvmErasure == Unit::class || it.jvmErasure == Void::class || note.fileResponse != null }
        val code = status?.value() ?: if (returned == null && note.fileResponse == null) 204 else 200

        val json = buildJsonObject {
            putJsonArray("tags") { add(tag) }
            put("summary", note.summary)
            note.description?.let { put("description", it) }
            put("operationId", id)
            if (!secured) putJsonArray("security") {} // overrides the document-wide token requirement
            if (secured && IdempotencyFilter.appliesTo(method.uppercase(), path, bodyContentType)) {
                parameters += buildJsonObject { put("\$ref", "#/components/parameters/$IDEMPOTENCY_KEY") }
            }
            if (parameters.isNotEmpty()) put("parameters", JsonArray(parameters))
            body?.let { put("requestBody", it) }
            putJsonObject("responses") {
                putJsonObject(code.toString()) {
                    put("description", HttpStatus.valueOf(code).reasonPhrase)
                    if (note.responseHeaders.isNotEmpty()) {
                        putJsonObject("headers") {
                            note.responseHeaders.forEach { (name, text) ->
                                putJsonObject(name) { put("description", text); putJsonObject("schema") { put("type", "string") } }
                            }
                        }
                    }
                    returned?.let {
                        putJsonObject("content") {
                            putJsonObject("application/json") {
                                put("schema", schemas.schemaFor(serializer(it).descriptor, Direction.RESPONSE))
                            }
                        }
                    }
                    note.fileResponse?.let { type ->
                        putJsonObject("content") {
                            putJsonObject(type) {
                                putJsonObject("schema") { put("type", "string"); put("contentMediaType", type) }
                            }
                        }
                    }
                }
                note.redirect?.let { putJsonObject("302") { put("description", it) } }
                if (parameters.isNotEmpty() || body != null) putJsonObject("400") { put("\$ref", "#/components/responses/$BAD_REQUEST") }
                if (secured) putJsonObject("401") { put("\$ref", "#/components/responses/$UNAUTHENTICATED") }
                putJsonObject("default") { put("\$ref", "#/components/responses/$PROBLEM") }
            }
        }
        return Operation(path, method, id, tag, json)
    }

    private fun parameter(
        name: String,
        location: String,
        required: Boolean,
        type: KType,
        springDefault: String?,
        note: OperationNotes,
    ): JsonObject {
        val paramNote = note.params[name]
        val hasDefault = springDefault != null && springDefault != ValueConstants.DEFAULT_NONE
        return buildJsonObject {
            put("name", name)
            put("in", location)
            put("required", paramNote?.required == true || (required && !hasDefault && !type.isMarkedNullable))
            paramNote?.let { put("description", it.description) }
            putJsonObject("schema") {
                scalarSchema(type.withNullability(false)).forEach { (key, value) -> put(key, value) }
                paramNote?.format?.let { put("format", it) }
                paramNote?.minimum?.let { put("minimum", it) }
                paramNote?.maximum?.let { put("maximum", it) }
                when {
                    hasDefault -> put("default", typed(type, springDefault!!))
                    paramNote?.default != null -> put("default", paramNote.default)
                }
            }
        }
    }

    /** Path, query and header values: Spring converts these from text, so enums use their Kotlin names. */
    private fun scalarSchema(type: KType): JsonObject {
        val kclass = type.jvmErasure
        return when {
            kclass == String::class -> buildJsonObject { put("type", "string") }
            kclass == Int::class -> buildJsonObject { put("type", "integer"); put("format", "int32") }
            kclass == Long::class -> buildJsonObject { put("type", "integer"); put("format", "int64") }
            kclass == Boolean::class -> buildJsonObject { put("type", "boolean") }
            kclass == Double::class -> buildJsonObject { put("type", "number"); put("format", "double") }
            kclass == UUID::class -> buildJsonObject { put("type", "string"); put("format", "uuid") }
            kclass.java.isEnum -> {
                val descriptor = serializer(type).descriptor
                val names = kclass.java.enumConstants.map { (it as Enum<*>).name }
                require(names == List(descriptor.elementsCount, descriptor::getElementName)) {
                    "${kclass.simpleName}: JSON names differ from Kotlin names, so the query value and the JSON value differ"
                }
                schemas.schemaFor(descriptor, Direction.REQUEST)
            }
            else -> error("No OpenAPI schema known for parameters of type $type")
        }
    }

    private fun typed(type: KType, value: String): JsonElement = when (type.jvmErasure) {
        Int::class, Long::class -> JsonPrimitive(value.toLong())
        Boolean::class -> JsonPrimitive(value.toBooleanStrict())
        else -> JsonPrimitive(value)
    }

    private inline fun <reified A : Annotation> MethodParameter.has() = hasParameterAnnotation(A::class.java)
    private inline fun <reified A : Annotation> MethodParameter.get(): A = getParameterAnnotation(A::class.java)!!

    private companion object {
        const val BEARER = "bearerAuth"
        const val PROBLEM = "Problem"
        const val BAD_REQUEST = "BadRequest"
        const val UNAUTHENTICATED = "Unauthenticated"
        const val IDEMPOTENCY_KEY = "IdempotencyKey"
        val METHOD_ORDER = listOf("get", "put", "post", "delete", "patch")
        val TAG_DESCRIPTIONS = mapOf(
            "Auth" to "Accounts, sign-in and tokens.",
            "Profile" to "Your profile: body measurements, heart rate, units and preferences.",
            "Activity" to "Imported activities: list, detail, time series, records.",
            "Sync" to "Changes for the app's offline copy.",
            "Plan" to "Running plans: generate a draft, approve it, pause, resume or abandon it.",
            "PlanAdvice" to "What the plan suggests changing, and days off from it.",
            "Calendar" to "Planned workouts, rest days and activities by day, with weekly volume.",
            "ScheduledWorkout" to "Workouts on the calendar: add, move, change, skip or delete them.",
            "Coach" to "What the AI coach knows about you, each number with where it came from.",
            "Progress" to "Your running over weeks: volume, consistency, load, the VO2max estimate, predictions and records.",
            "Journey" to "Running to a real city: the road there and the towns along it.",
            "PlanLetter" to "A letter to yourself, closed until race day.",
            "Weather" to "The forecast, worked out by this server.",
            "Gym" to "What you lifted in your strength activities, beside the sets your watch counted.",
            "Streets" to "Your town, street by street: which of its streets you ran.",
            "Friends" to "Your friends by points, and the one-time codes that make friends.",
            "People" to "Who follows whom, their pages, finding someone by name, and who sees your runs.",
            "Crash" to "What the apps say when they stopped by themselves.",
            "TownPlay" to "Games in your town: segments and the treasure run.",
            "Plus" to "FitPlatform Plus, the subscription.",
            "News" to "What everyone is told on Home.",
            "TownRank" to "The ranking of the runners in your town.",
            "Safety" to "Reporting and blocking people.",
            "SafetyLink" to "A page for someone at home: that you are out running, and that you finished.",
            "PhoneHealth" to "What the phone's health app has: nights, steps, weight and activities from other watches.",
            "Admin" to "What the admin panel at /admin uses. For admins only: anyone else gets `403`.",
            "Map" to "The map the apps draw, open to anyone.",
            "Shoe" to "Running shoes: how far each has run, and the shoe each run was done in.",
            "Account" to "Your account: phone number, password, export everything stored about you, or delete it all.",
            "Photo" to "Your profile picture.",
            "Integration" to "Connections to other services: Garmin. With the owner's Personal API key, activities arrive by themselves.",
            "Intervals" to "intervals.icu, the free way to put planned workouts on a Garmin watch without a cable.",
            "PushDevice" to "Phones that receive silent pushes, which make the app refresh.",
        )
    }
}

enum class Direction { REQUEST, RESPONSE }

/**
 * JSON schemas from kotlinx.serialization descriptors, with the wire rules of ContractsJson:
 * `encodeDefaults = true` (every non-null field is sent) and `explicitNulls = false` (null fields are left out).
 * So in responses a field is always present unless it is nullable, and in requests a field may be left out
 * when it has a default or is nullable. A type used in both directions lists only the fields required in both.
 */
@OptIn(ExperimentalSerializationApi::class)
private class SchemaRegistry {
    private val types = sortedMapOf<String, SerialDescriptor>()
    private val directions = mutableMapOf<String, MutableSet<Direction>>()

    fun schemaFor(descriptor: SerialDescriptor, direction: Direction): JsonObject {
        val schema = nonNullSchema(descriptor, direction)
        if (!descriptor.isNullable) return schema
        val type = schema["type"]
        return if (type is JsonPrimitive) {
            JsonObject(schema + ("type" to JsonArray(listOf(type, JsonPrimitive("null")))))
        } else {
            buildJsonObject { putJsonArray("anyOf") { add(schema); addJsonObject { put("type", "null") } } }
        }
    }

    private fun nonNullSchema(d: SerialDescriptor, direction: Direction): JsonObject {
        if (d.isInline) return schemaFor(d.getElementDescriptor(0), direction)
        return when (d.kind) {
            PrimitiveKind.STRING -> stringSchema(d.serialName.removeSuffix("?"))
            PrimitiveKind.BOOLEAN -> buildJsonObject { put("type", "boolean") }
            PrimitiveKind.BYTE, PrimitiveKind.SHORT, PrimitiveKind.INT ->
                buildJsonObject { put("type", "integer"); put("format", "int32") }
            PrimitiveKind.LONG -> buildJsonObject { put("type", "integer"); put("format", "int64") }
            PrimitiveKind.FLOAT -> buildJsonObject { put("type", "number"); put("format", "float") }
            PrimitiveKind.DOUBLE -> buildJsonObject { put("type", "number"); put("format", "double") }
            PrimitiveKind.CHAR -> buildJsonObject { put("type", "string"); put("minLength", 1); put("maxLength", 1) }
            SerialKind.ENUM, StructureKind.CLASS, StructureKind.OBJECT, PolymorphicKind.SEALED -> ref(d, direction)
            StructureKind.LIST -> buildJsonObject {
                put("type", "array")
                put("items", schemaFor(d.getElementDescriptor(0), direction))
            }
            StructureKind.MAP -> buildJsonObject {
                put("type", "object")
                val key = d.getElementDescriptor(0)
                if (key.kind == SerialKind.ENUM) put("propertyNames", schemaFor(key, direction))
                put("additionalProperties", schemaFor(d.getElementDescriptor(1), direction))
            }
            else -> error("${d.serialName}: ${d.kind} is not supported by the OpenAPI generator yet")
        }
    }

    private fun stringSchema(serialName: String): JsonObject = when {
        serialName == "kotlin.String" -> buildJsonObject { put("type", "string") }
        serialName == "io.fitplatform.IsoInstant" -> buildJsonObject { put("type", "string"); put("format", "date-time") }
        serialName.startsWith("kotlinx.datetime.LocalDate") -> buildJsonObject { put("type", "string"); put("format", "date") }
        else -> error("No OpenAPI format known for the string type $serialName: add it to SchemaRegistry")
    }

    /** A sealed type's variants, by descriptor: their component name and the value of the discriminator. */
    private val variants = mutableMapOf<SerialDescriptor, Pair<String, String>>()

    private fun ref(d: SerialDescriptor, direction: Direction): JsonObject {
        val type = d.nonNullOriginal
        val name = variants[type]?.first ?: type.serialName.substringAfterLast('.')
        types[name]?.let { require(it.serialName == type.serialName) { "Two types are called $name: ${it.serialName}, ${type.serialName}" } }
        types[name] = type
        if (directions.getOrPut(name) { mutableSetOf() }.add(direction)) {
            when (type.kind) {
                StructureKind.CLASS -> for (i in 0 until type.elementsCount) schemaFor(type.getElementDescriptor(i), direction)
                // A variant is named after its sealed type and its discriminator value: StepTarget + HEART_RATE_ZONE
                // is StepTargetHeartRateZone.
                PolymorphicKind.SEALED -> variantsOf(type).forEach { (value, variant) ->
                    variants[variant] = name + value.lowercase().split('_').joinToString("") { it.replaceFirstChar(Char::uppercase) } to value
                    ref(variant, direction)
                }
                else -> Unit
            }
        }
        return buildJsonObject { put("\$ref", "#/components/schemas/$name") }
    }

    private fun variantsOf(sealed: SerialDescriptor): List<Pair<String, SerialDescriptor>> {
        val all = sealed.getElementDescriptor(1)
        return (0 until all.elementsCount).map { all.getElementName(it) to all.getElementDescriptor(it) }
    }

    fun components(): JsonObject {
        val snapshot = types.toMap()
        val result = buildJsonObject {
            snapshot.forEach { (name, d) -> put(name, componentSchema(d, directions.getValue(name))) }
        }
        check(types.size == snapshot.size) { "Types were discovered while writing the components" }
        return result
    }

    private fun componentSchema(d: SerialDescriptor, used: Set<Direction>): JsonObject {
        val discriminator = variants[d]?.second
        return when (d.kind) {
            SerialKind.ENUM -> buildJsonObject {
                put("type", "string")
                putJsonArray("enum") { for (i in 0 until d.elementsCount) add(d.getElementName(i)) }
            }
            // One of the variants, told apart by the discriminator field ("type"), as ContractsJson writes them.
            PolymorphicKind.SEALED -> buildJsonObject {
                val refs = variantsOf(d).map { (value, variant) -> value to "#/components/schemas/${variants.getValue(variant).first}" }
                putJsonArray("oneOf") { refs.forEach { (_, ref) -> addJsonObject { put("\$ref", ref) } } }
                putJsonObject("discriminator") {
                    put("propertyName", DISCRIMINATOR)
                    putJsonObject("mapping") { refs.forEach { (value, ref) -> put(value, ref) } }
                }
            }
            StructureKind.OBJECT -> buildJsonObject {
                put("type", "object")
                if (discriminator != null) {
                    putJsonArray("required") { add(DISCRIMINATOR) }
                    putJsonObject("properties") { putJsonObject(DISCRIMINATOR) { put("type", "string"); put("const", discriminator) } }
                }
            }
            else -> buildJsonObject {
                put("type", "object")
                val required = (0 until d.elementsCount).filter { i ->
                    !d.getElementDescriptor(i).isNullable && (Direction.REQUEST !in used || !d.isElementOptional(i))
                }.map(d::getElementName)
                val all = listOfNotNull(DISCRIMINATOR.takeIf { discriminator != null }) + required
                if (all.isNotEmpty()) putJsonArray("required") { all.forEach { add(it) } }
                putJsonObject("properties") {
                    discriminator?.let { putJsonObject(DISCRIMINATOR) { put("type", "string"); put("const", it) } }
                    for (i in 0 until d.elementsCount) put(d.getElementName(i), schemaFor(d.getElementDescriptor(i), used.first()))
                }
            }
        }
    }

    private companion object {
        val DISCRIMINATOR = ContractsJson.configuration.classDiscriminator
    }
}
