package io.fitplatform.backend.identity

import io.fitplatform.backend.common.writeProblem
import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.error.ApiProblem
import io.fitplatform.contracts.api.error.ErrorCodes
import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.http.HttpHeaders
import org.springframework.web.filter.OncePerRequestFilter
import java.time.Clock

/**
 * At most [MOST] sign-ins, sign-ups and codes from one address in ten minutes: guessing passwords gets nowhere, and
 * nobody uses this server to flood others with email. The address comes from the proxy in front (Caddy replaces what a
 * caller claims); without a proxy this is someone's own computer, and nothing is counted. In memory: one server.
 */
class AuthLimitFilter(private val clock: Clock) : OncePerRequestFilter() {
    private val counts = HashMap<String, Int>()
    private var window = 0L

    override fun shouldNotFilter(request: HttpServletRequest): Boolean = request.method != "POST" || request.requestURI !in COUNTED

    override fun doFilterInternal(request: HttpServletRequest, response: HttpServletResponse, chain: FilterChain) {
        val from = request.getHeader("X-Forwarded-For")?.substringAfterLast(',')?.trim()?.takeIf { it.isNotEmpty() }
            ?: return chain.doFilter(request, response)
        val seconds = clock.instant().epochSecond
        if (count(from, seconds / WINDOW_S) > MOST) {
            response.setHeader(HttpHeaders.RETRY_AFTER, (WINDOW_S - seconds % WINDOW_S).toString())
            return response.writeProblem(ApiProblem(title = "Too many tries", status = 429, code = ErrorCodes.RATE_LIMITED, detail = "Too many tries. Wait ten minutes."))
        }
        chain.doFilter(request, response)
    }

    @Synchronized
    private fun count(from: String, now: Long): Int {
        if (now != window) {
            counts.clear()
            window = now
        }
        return counts.merge(from, 1, Int::plus)!!
    }

    companion object {
        const val MOST = 40
        private const val WINDOW_S = 600L
        private val COUNTED = setOf(ApiPaths.AUTH_LOGIN, ApiPaths.AUTH_REGISTER, ApiPaths.AUTH_FORGOT_PASSWORD, ApiPaths.AUTH_RESET_PASSWORD)
    }
}
