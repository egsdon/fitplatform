package io.fitplatform.backend.openapi

import io.fitplatform.backend.activity.ActivityService
import io.fitplatform.backend.sync.SyncController

/**
 * What the code cannot say about an operation: a summary, what parameters mean and their limits,
 * response headers. Keyed by operationId. [OpenApiGenerator] fails when an operation has no notes,
 * or when a note names an operation or parameter that does not exist, so these cannot go stale silently.
 * Error codes and conventions (idempotency, versions) are in docs/03-api-contracts.md.
 */
data class OperationNotes(
    val summary: String,
    val description: String? = null,
    val params: Map<String, ParamNote> = emptyMap(),
    val responseHeaders: Map<String, String> = emptyMap(),
)

data class ParamNote(
    val description: String,
    /** The handler requires it although Spring binds it as optional (to answer with a specific error code). */
    val required: Boolean = false,
    val format: String? = null,
    val minimum: Long? = null,
    val maximum: Long? = null,
    /** A default the handler applies (Spring's own `defaultValue` is read from the code). */
    val default: Long? = null,
)

private const val ETAG_FORMAT = "The profile's version, e.g. `\"3\"`."

val operationNotes: Map<String, OperationNotes> = mapOf(
    "authRegister" to OperationNotes(
        summary = "Create an account",
        description = "Returns tokens, so the new account is signed in. `409 EMAIL_TAKEN` when the email already has " +
            "an account; `400 VALIDATION_FAILED` with `fieldErrors` for invalid fields.",
    ),
    "authLogin" to OperationNotes(
        summary = "Sign in",
        description = "`401 INVALID_CREDENTIALS` for an unknown email or a wrong password.",
    ),
    "authRefresh" to OperationNotes(
        summary = "Get new tokens with a refresh token",
        description = "A refresh token works once: the response carries a new one. Reusing an old one signs that " +
            "device out (`401 INVALID_REFRESH_TOKEN`), which protects against a stolen token.",
    ),
    "authLogout" to OperationNotes(
        summary = "Sign out this device",
        description = "Revokes this device's refresh token. Other devices stay signed in.",
    ),
    "profileGet" to OperationNotes(
        summary = "Read your profile",
        responseHeaders = mapOf("ETag" to "$ETAG_FORMAT Send it back in `If-Match` when saving."),
    ),
    "profileUpdate" to OperationNotes(
        summary = "Save your profile",
        description = "Replaces the whole profile. `428 PRECONDITION_REQUIRED` without `If-Match`; " +
            "`412 VERSION_CONFLICT` when another device saved first (read the profile again, then retry).",
        params = mapOf(
            "If-Match" to ParamNote("The `ETag` of the version you edited: `\"3\"`, `W/\"3\"` or `3`.", required = true),
        ),
        responseHeaders = mapOf("ETag" to "The new version. $ETAG_FORMAT"),
    ),
    "activityImport" to OperationNotes(
        summary = "Import activity files",
        description = "A `.fit` file or a `.zip` of them, processed before the response. Each file gets its own " +
            "result; a file you already imported is reported as `DUPLICATE`, not stored twice.",
        params = mapOf("file" to ParamNote("The `.fit` or `.zip` file.")),
    ),
    "activityList" to OperationNotes(
        summary = "List your activities",
        description = "Newest first, in pages: pass a page's `nextCursor` to get the next one.",
        params = mapOf(
            "sport" to ParamNote("Only activities of this sport."),
            "from" to ParamNote(
                "Only activities that start at or after this ISO-8601 instant, e.g. `2026-12-01T00:00:00Z`.",
                format = "date-time",
            ),
            "to" to ParamNote("Only activities that start before this ISO-8601 instant.", format = "date-time"),
            "cursor" to ParamNote("The `nextCursor` of the previous page."),
            "limit" to ParamNote(
                "Activities per page.",
                minimum = 1,
                maximum = ActivityService.MAX_PAGE.toLong(),
                default = ActivityService.DEFAULT_PAGE.toLong(),
            ),
        ),
    ),
    "activityDetail" to OperationNotes(
        summary = "Read one activity",
        description = "The full activity: summary, laps, splits and best efforts. `404 NOT_FOUND` for an unknown " +
            "or deleted activity.",
        params = mapOf("id" to ParamNote("The activity's id.")),
    ),
    "activityStreams" to OperationNotes(
        summary = "Read an activity's time series",
        description = "For charts and maps, downsampled so each series keeps its shape. A missing sample is `null`.",
        params = mapOf(
            "id" to ParamNote("The activity's id."),
            "metrics" to ParamNote("Comma-separated metrics, e.g. `HR,SPEED`, in any case. All of them when omitted."),
            "maxPoints" to ParamNote(
                "The most points per series.",
                minimum = ActivityService.MIN_POINTS.toLong(),
                maximum = ActivityService.MAX_POINTS.toLong(),
                default = ActivityService.DEFAULT_POINTS.toLong(),
            ),
        ),
    ),
    "activityDelete" to OperationNotes(
        summary = "Delete an activity",
        description = "It disappears from lists, and other devices learn about it from `/sync/changes`. " +
            "`404 NOT_FOUND` when it does not exist or is already deleted.",
        params = mapOf("id" to ParamNote("The activity's id.")),
    ),
    "activityRecords" to OperationNotes(
        summary = "Read your personal records",
        description = "Your fastest times over standard distances, and your longest run.",
    ),
    "syncChanges" to OperationNotes(
        summary = "Changes since your last sync",
        description = "For the app's offline copy: what changed after `since`, oldest first. Keep `nextSince` and " +
            "send it next time; when `hasMore` is true, ask again straight away.",
        params = mapOf(
            "since" to ParamNote("The `nextSince` of your previous call; 0 for everything.", minimum = 0),
            "limit" to ParamNote("The most changes per response.", minimum = 1, maximum = SyncController.MAX_LIMIT.toLong()),
        ),
    ),
)
