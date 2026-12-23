package io.fitplatform.backend.identity

import io.fitplatform.backend.common.currentUserIdOrNull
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

/** The address a request came from, as the proxy in front says (Caddy replaces what a caller claims); null without one: that is someone's own computer. */
private fun HttpServletRequest.behindProxy(): String? = getHeader("X-Forwarded-For")?.substringAfterLast(',')?.trim()?.takeIf { it.isNotEmpty() }

private fun HttpServletResponse.tooMany(tally: Tally, detail: String) {
    setHeader(HttpHeaders.RETRY_AFTER, tally.secondsLeft.toString())
    writeProblem(ApiProblem(title = "Too many tries", status = 429, code = ErrorCodes.RATE_LIMITED, detail = detail))
}

/**
 * At most [MOST] sign-ins, sign-ups and codes from one address in ten minutes: guessing passwords gets nowhere, and
 * nobody uses this server to flood others with email. Without a proxy nothing is counted.
 */
class AuthLimitFilter(clock: Clock) : OncePerRequestFilter() {
    private val tally = Tally(clock, 600)

    override fun shouldNotFilter(request: HttpServletRequest): Boolean = request.method != "POST" || request.requestURI !in COUNTED

    override fun doFilterInternal(request: HttpServletRequest, response: HttpServletResponse, chain: FilterChain) {
        val from = request.behindProxy() ?: return chain.doFilter(request, response)
        if (tally.add(from) > MOST) return response.tooMany(tally, "Too many tries. Wait ten minutes.")
        chain.doFilter(request, response)
    }

    companion object {
        const val MOST = 40
        private val COUNTED = setOf(ApiPaths.AUTH_LOGIN, ApiPaths.AUTH_REGISTER, ApiPaths.AUTH_FORGOT_PASSWORD, ApiPaths.AUTH_RESET_PASSWORD)
    }
}

/**
 * At most [A_MINUTE] requests a minute from one account, far more than the app makes, and [EXPORTS] exports in ten
 * minutes, each of which reads everything there is: one account can't keep the server from the others.
 */
class AccountLimitFilter(clock: Clock) : OncePerRequestFilter() {
    private val all = Tally(clock, 60)
    private val exports = Tally(clock, 600)

    override fun doFilterInternal(request: HttpServletRequest, response: HttpServletResponse, chain: FilterChain) {
        val who = currentUserIdOrNull()?.toString()
        if (who == null || request.behindProxy() == null) return chain.doFilter(request, response)
        if (all.add(who) > A_MINUTE) return response.tooMany(all, "Too many requests. Wait a minute.")
        if (request.requestURI == ApiPaths.ME_EXPORT && exports.add(who) > EXPORTS) return response.tooMany(exports, "Enough exports for now. Wait ten minutes.")
        chain.doFilter(request, response)
    }

    companion object {
        const val A_MINUTE = 600
        const val EXPORTS = 5
    }
}
