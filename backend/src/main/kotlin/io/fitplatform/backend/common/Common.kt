package io.fitplatform.backend.common

import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.ContractsJson
import io.fitplatform.contracts.api.error.ApiProblem
import io.fitplatform.contracts.api.error.ErrorCodes
import io.fitplatform.contracts.api.error.FieldError
import jakarta.servlet.http.HttpServletResponse
import org.springframework.http.HttpStatus
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.security.oauth2.jwt.Jwt
import java.security.MessageDigest
import java.security.SecureRandom
import java.sql.ResultSet
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.UUID
import kotlin.time.Instant
import kotlin.time.toJavaInstant
import kotlin.time.toKotlinInstant

/** Thrown by services; turned into problem+json by [ApiExceptionHandler]. */
open class ApiException(
    val status: HttpStatus,
    val code: String,
    val title: String,
    val detail: String? = null,
    val fieldErrors: List<FieldError> = emptyList(),
    /** Sent as `Retry-After`, in seconds. */
    val retryAfterSeconds: Long? = null,
) : RuntimeException("$code: ${detail ?: title}") {
    fun toProblem(instance: String? = null) = ApiProblem(
        title = title,
        status = status.value(),
        code = code,
        detail = detail,
        instance = instance,
        fieldErrors = fieldErrors,
    )

    companion object {
        fun validation(errors: List<FieldError>) = ApiException(
            HttpStatus.BAD_REQUEST,
            ErrorCodes.VALIDATION_FAILED,
            "Validation failed",
            "One or more fields are invalid.",
            errors,
        )
    }
}

/** Writes a problem+json body outside Spring MVC (security entry points, filters). */
fun HttpServletResponse.writeProblem(problem: ApiProblem) {
    status = problem.status
    contentType = ApiPaths.PROBLEM_CONTENT_TYPE
    characterEncoding = "UTF-8"
    writer.write(ContractsJson.encodeToString(ApiProblem.serializer(), problem))
    writer.flush()
}

/**
 * The version in an `If-Match` header: accepts `"3"`, `W/"3"` or a bare `3`. Missing is `428 PRECONDITION_REQUIRED`,
 * so a client cannot overwrite another device's change by accident. [what] names the thing, e.g. "profile".
 */
fun parseIfMatch(ifMatch: String?, what: String): Long {
    if (ifMatch.isNullOrBlank()) {
        throw ApiException(
            HttpStatus.PRECONDITION_REQUIRED,
            ErrorCodes.PRECONDITION_REQUIRED,
            "If-Match header required",
            "Send the $what version you edited in the If-Match header.",
        )
    }
    return ifMatch.trim().removePrefix("W/").trim('"').toLongOrNull()
        ?: throw ApiException(HttpStatus.BAD_REQUEST, ErrorCodes.MALFORMED_REQUEST, "Invalid If-Match header")
}

/** The authenticated user's id, from the JWT subject. */
fun Jwt.userId(): UUID = UUID.fromString(subject)

fun currentUserIdOrNull(): UUID? =
    (SecurityContextHolder.getContext().authentication?.principal as? Jwt)?.userId()

/** Time-ordered UUIDv7 (RFC 9562): sortable by creation time, safe to generate anywhere. */
object Uuid7 {
    private val random = SecureRandom()

    fun next(nowMillis: Long = System.currentTimeMillis()): UUID {
        val rand = ByteArray(10).also(random::nextBytes)
        val msb = (nowMillis shl 16) or 0x7000L or ((rand[0].toLong() and 0x0F) shl 8) or (rand[1].toLong() and 0xFF)
        var lsb = 0L
        for (i in 2 until 10) lsb = (lsb shl 8) or (rand[i].toLong() and 0xFF)
        lsb = (lsb and 0x3FFFFFFFFFFFFFFFL) or Long.MIN_VALUE // variant 10
        return UUID(msb, lsb)
    }
}

fun sha256(bytes: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(bytes)

fun Instant.toOffsetDateTime(): OffsetDateTime = OffsetDateTime.ofInstant(toJavaInstant(), ZoneOffset.UTC)

fun ResultSet.instant(column: String): Instant =
    getObject(column, OffsetDateTime::class.java).toInstant().toKotlinInstant()

fun ResultSet.instantOrNull(column: String): Instant? =
    getObject(column, OffsetDateTime::class.java)?.toInstant()?.toKotlinInstant()

fun ResultSet.uuid(column: String): UUID = getObject(column, UUID::class.java)
