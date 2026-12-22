package io.fitplatform.backend.idempotency

import io.fitplatform.backend.common.currentUserIdOrNull
import io.fitplatform.backend.common.sha256
import io.fitplatform.backend.common.writeProblem
import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.error.ApiProblem
import io.fitplatform.contracts.api.error.ErrorCodes
import jakarta.servlet.FilterChain
import jakarta.servlet.ReadListener
import jakarta.servlet.ServletInputStream
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletRequestWrapper
import jakarta.servlet.http.HttpServletResponse
import org.springframework.web.filter.OncePerRequestFilter
import org.springframework.web.util.ContentCachingResponseWrapper
import java.io.BufferedReader
import java.io.ByteArrayInputStream
import java.io.InputStreamReader
import java.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.toKotlinInstant

/**
 * Makes authenticated writes safe to retry. A request carrying `Idempotency-Key` runs once;
 * repeating it with the same key and the same body replays the stored response instead of
 * running it again. Responses with status 5xx are not stored, so the client can retry.
 *
 * [appliesTo] says which requests it covers.
 */
class IdempotencyFilter(
    private val repo: IdempotencyRepository,
    private val clock: Clock,
) : OncePerRequestFilter() {

    private val ttl = 24.hours

    override fun shouldNotFilter(request: HttpServletRequest): Boolean =
        request.getHeader(ApiPaths.HEADER_IDEMPOTENCY_KEY) == null ||
            !appliesTo(request.method, request.requestURI, request.contentType)

    override fun doFilterInternal(request: HttpServletRequest, response: HttpServletResponse, chain: FilterChain) {
        val userId = currentUserIdOrNull()
            ?: return chain.doFilter(request, response) // unauthenticated: the security chain rejects it
        val key = request.getHeader(ApiPaths.HEADER_IDEMPOTENCY_KEY).trim()
        if (key.isEmpty() || key.length > 100) {
            return response.writeProblem(
                ApiProblem(
                    title = "Invalid Idempotency-Key",
                    status = 400,
                    code = ErrorCodes.MALFORMED_REQUEST,
                    detail = "Use a UUID (at most 100 characters).",
                ),
            )
        }

        val body = request.inputStream.readAllBytes()
        val fingerprint = sha256(
            "${request.method} ${request.requestURI}?${request.queryString.orEmpty()}\n".toByteArray() + body,
        )
        val now = clock.instant().toKotlinInstant()

        if (!repo.tryClaim(userId, key, fingerprint, now, ttl)) {
            val existing = repo.find(userId, key)
            when {
                existing == null -> response.writeProblem(inProgress()) // released in between; client retries
                !existing.requestHash.contentEquals(fingerprint) -> response.writeProblem(
                    ApiProblem(
                        title = "Idempotency-Key reused",
                        status = 422,
                        code = ErrorCodes.IDEMPOTENCY_KEY_REUSED,
                        detail = "This key was already used for a different request.",
                    ),
                )
                existing.responseStatus == null -> response.writeProblem(inProgress())
                else -> {
                    response.status = existing.responseStatus
                    existing.contentType?.let { response.contentType = it }
                    response.setHeader("Idempotent-Replayed", "true")
                    existing.body?.let { response.outputStream.write(it) }
                }
            }
            return
        }

        val wrapped = ContentCachingResponseWrapper(response)
        var stored = false
        try {
            chain.doFilter(CachedBodyRequest(request, body), wrapped)
            if (wrapped.status < 500) {
                repo.complete(userId, key, wrapped.status, wrapped.contentType, wrapped.contentAsByteArray)
                stored = true
            }
        } finally {
            if (!stored) repo.release(userId, key)
            wrapped.copyBodyToResponse()
        }
    }

    private fun inProgress() = ApiProblem(
        title = "Request in progress",
        status = 409,
        code = ErrorCodes.IDEMPOTENCY_IN_PROGRESS,
        detail = "A request with this Idempotency-Key is still being processed. Retry shortly.",
    )

    companion object {
        /**
         * Which requests honour `Idempotency-Key` (when the caller is signed in). The OpenAPI document reads this too.
         * Auth responses carry fresh tokens that must not be replayed. Uploads are deduplicated by content
         * instead, and caching a multipart body would break part parsing. Deleting the account and changing
         * the password send passwords, and a fingerprint of those must not be stored.
         */
        fun appliesTo(method: String, path: String, contentType: String?): Boolean =
            method in setOf("POST", "PUT", "PATCH", "DELETE") &&
                !path.startsWith("${ApiPaths.BASE}/auth/") &&
                path != ApiPaths.ME_DELETE &&
                path != ApiPaths.ME_PASSWORD &&
                contentType?.startsWith("multipart/", ignoreCase = true) != true
    }
}

/** Lets the body be read again after the filter consumed it for fingerprinting. */
private class CachedBodyRequest(request: HttpServletRequest, private val body: ByteArray) :
    HttpServletRequestWrapper(request) {

    override fun getInputStream(): ServletInputStream {
        val source = ByteArrayInputStream(body)
        return object : ServletInputStream() {
            override fun read(): Int = source.read()
            override fun read(b: ByteArray, off: Int, len: Int): Int = source.read(b, off, len)
            override fun isFinished(): Boolean = source.available() == 0
            override fun isReady(): Boolean = true
            override fun setReadListener(listener: ReadListener?) = throw UnsupportedOperationException()
        }
    }

    override fun getReader(): BufferedReader =
        BufferedReader(InputStreamReader(ByteArrayInputStream(body), characterEncoding ?: "UTF-8"))

    override fun getContentLength(): Int = body.size

    override fun getContentLengthLong(): Long = body.size.toLong()
}
