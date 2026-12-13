package io.fitplatform.contracts.api

/** Paths shared by the backend controllers and the mobile API client. */
object ApiPaths {
    const val BASE = "/api/v1"

    const val AUTH_REGISTER = "$BASE/auth/register"
    const val AUTH_LOGIN = "$BASE/auth/login"
    const val AUTH_REFRESH = "$BASE/auth/refresh"
    const val AUTH_LOGOUT = "$BASE/auth/logout"

    const val ME_PROFILE = "$BASE/me/profile"

    const val HEADER_IDEMPOTENCY_KEY = "Idempotency-Key"
    const val HEADER_IF_MATCH = "If-Match"
    const val HEADER_ETAG = "ETag"

    const val PROBLEM_CONTENT_TYPE = "application/problem+json"
}
