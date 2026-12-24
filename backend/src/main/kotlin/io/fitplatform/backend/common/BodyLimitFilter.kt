package io.fitplatform.backend.common

import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.error.ApiProblem
import io.fitplatform.contracts.api.error.ErrorCodes
import jakarta.servlet.FilterChain
import jakarta.servlet.ReadListener
import jakarta.servlet.ServletInputStream
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletRequestWrapper
import jakarta.servlet.http.HttpServletResponse
import org.springframework.core.Ordered
import org.springframework.core.annotation.Order
import org.springframework.stereotype.Component
import org.springframework.web.filter.OncePerRequestFilter
import java.io.BufferedReader
import java.io.IOException

/**
 * No request but an upload is larger than [MOST]: it is read into memory, also from someone who isn't signed in, and one
 * huge one could take the server down. Uploads have their own limit (`spring.servlet.multipart`).
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
class BodyLimitFilter : OncePerRequestFilter() {
    override fun shouldNotFilter(request: HttpServletRequest): Boolean =
        request.contentType?.startsWith("multipart/", ignoreCase = true) == true && (request.requestURI in UPLOADS || PHOTOS.matches(request.requestURI))

    override fun doFilterInternal(request: HttpServletRequest, response: HttpServletResponse, chain: FilterChain) {
        if (request.contentLengthLong > MOST) return refuse(response)
        try {
            // A body that doesn't say its length up front is counted as it comes in.
            chain.doFilter(if (request.contentLengthLong < 0) Counted(request) else request, response)
        } catch (e: BodyTooLarge) {
            if (response.isCommitted) throw e
            refuse(response)
        }
    }

    private fun refuse(response: HttpServletResponse) =
        response.writeProblem(ApiProblem(title = "Request too large", status = 413, code = ErrorCodes.FILE_TOO_LARGE, detail = "Send at most ${MOST / 1024} KB."))

    private class BodyTooLarge : IOException("The request is larger than $MOST bytes")

    private class Counted(request: HttpServletRequest) : HttpServletRequestWrapper(request) {
        private val counted by lazy { CountedStream(request.inputStream) }

        override fun getInputStream(): ServletInputStream = counted
        override fun getReader(): BufferedReader = counted.bufferedReader(charset(characterEncoding ?: "UTF-8"))
    }

    private class CountedStream(private val source: ServletInputStream) : ServletInputStream() {
        private var read = 0L

        private fun count(n: Int) {
            read += n
            if (read > MOST) throw BodyTooLarge()
        }

        override fun read(): Int = source.read().also { if (it >= 0) count(1) }
        override fun read(b: ByteArray, off: Int, len: Int): Int = source.read(b, off, len).also { if (it > 0) count(it) }
        override fun isFinished(): Boolean = source.isFinished
        override fun isReady(): Boolean = source.isReady
        override fun setReadListener(listener: ReadListener?) = source.setReadListener(listener)
    }

    companion object {
        const val MOST = 1024L * 1024

        /** Only for those signed in: anyone else is turned away before the file is read. */
        private val UPLOADS = setOf(ApiPaths.ACTIVITIES_IMPORT, ApiPaths.ME_PHOTO)
        private val PHOTOS = Regex(ApiPaths.activityPhotos("[^/]+"))
    }
}
