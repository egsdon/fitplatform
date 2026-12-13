package io.fitplatform.contracts.api

/** Paths shared by the backend controllers and the mobile API client. */
object ApiPaths {
    const val BASE = "/api/v1"

    const val AUTH_REGISTER = "$BASE/auth/register"
    const val AUTH_LOGIN = "$BASE/auth/login"
    const val AUTH_REFRESH = "$BASE/auth/refresh"
    const val AUTH_LOGOUT = "$BASE/auth/logout"

    const val ME_PROFILE = "$BASE/me/profile"
    const val ME_RECORDS = "$BASE/me/records"

    const val ACTIVITIES = "$BASE/activities"
    /** `multipart/form-data` with one part named [IMPORT_FILE_PART]: a `.fit` file or a `.zip` of them. */
    const val ACTIVITIES_IMPORT = "$ACTIVITIES/import"
    const val IMPORT_FILE_PART = "file"
    const val ACTIVITY = "$ACTIVITIES/{id}"
    const val ACTIVITY_STREAMS = "$ACTIVITIES/{id}/streams"

    const val SYNC_CHANGES = "$BASE/sync/changes"

    fun activity(id: String) = "$ACTIVITIES/$id"
    fun activityStreams(id: String) = "$ACTIVITIES/$id/streams"

    const val HEADER_IDEMPOTENCY_KEY = "Idempotency-Key"
    const val HEADER_IF_MATCH = "If-Match"
    const val HEADER_ETAG = "ETag"

    const val PROBLEM_CONTENT_TYPE = "application/problem+json"
}
