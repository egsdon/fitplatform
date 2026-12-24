package io.fitplatform.contracts.api.error

import kotlinx.serialization.Serializable

/**
 * RFC 9457 problem details, extended with a stable machine-readable [code] and
 * per-field validation errors. Returned with content type `application/problem+json`.
 */
@Serializable
data class ApiProblem(
    val type: String = "about:blank",
    val title: String,
    val status: Int,
    /** One of [ErrorCodes]; kept as a string so older clients survive new codes. */
    val code: String,
    val detail: String? = null,
    val instance: String? = null,
    val fieldErrors: List<FieldError> = emptyList(),
)

@Serializable
data class FieldError(
    val field: String,
    val code: String,
    val message: String,
)

object ErrorCodes {
    const val VALIDATION_FAILED = "VALIDATION_FAILED"
    const val MALFORMED_REQUEST = "MALFORMED_REQUEST"
    const val UNAUTHENTICATED = "UNAUTHENTICATED"
    const val FORBIDDEN = "FORBIDDEN"
    const val NOT_FOUND = "NOT_FOUND"
    const val INVALID_CREDENTIALS = "INVALID_CREDENTIALS"
    const val EMAIL_TAKEN = "EMAIL_TAKEN"
    const val USERNAME_TAKEN = "USERNAME_TAKEN"

    /** A code went to the email: send the sign-up again with it. */
    const val EMAIL_CODE_NEEDED = "EMAIL_CODE_NEEDED"

    /** This server can't send email. */
    const val EMAIL_NOT_CONFIGURED = "EMAIL_NOT_CONFIGURED"

    /** The mail server didn't take the email. Try again later. */
    const val EMAIL_NOT_SENT = "EMAIL_NOT_SENT"
    const val INVALID_REFRESH_TOKEN = "INVALID_REFRESH_TOKEN"
    const val VERSION_CONFLICT = "VERSION_CONFLICT"
    const val PRECONDITION_REQUIRED = "PRECONDITION_REQUIRED"
    const val IDEMPOTENCY_KEY_REUSED = "IDEMPOTENCY_KEY_REUSED"
    const val IDEMPOTENCY_IN_PROGRESS = "IDEMPOTENCY_IN_PROGRESS"
    const val UNSUPPORTED_FILE = "UNSUPPORTED_FILE"
    const val FILE_TOO_LARGE = "FILE_TOO_LARGE"

    /** The action does not fit the thing's current state, e.g. approving a plan that is not a draft. */
    const val INVALID_STATE = "INVALID_STATE"

    /** Another plan is active or paused: abandon it first. */
    const val PLAN_ALREADY_ACTIVE = "PLAN_ALREADY_ACTIVE"

    /** The activity already completes another workout: unmatch it there first. */
    const val ALREADY_MATCHED = "ALREADY_MATCHED"

    /** This server doesn't have Garmin's keys yet, so connecting to Garmin isn't possible. */
    const val GARMIN_NOT_CONFIGURED = "GARMIN_NOT_CONFIGURED"

    /** Garmin didn't accept the Personal API key. */
    const val GARMIN_KEY_REFUSED = "GARMIN_KEY_REFUSED"

    /** Garmin couldn't be reached, or asked to wait. */
    const val GARMIN_UNAVAILABLE = "GARMIN_UNAVAILABLE"

    /** This server can't keep an intervals.icu key: its token encryption key isn't set. */
    const val INTERVALS_NOT_CONFIGURED = "INTERVALS_NOT_CONFIGURED"

    /** intervals.icu didn't accept the key. */
    const val INTERVALS_KEY_REFUSED = "INTERVALS_KEY_REFUSED"

    /** intervals.icu couldn't be reached, or asked to wait. */
    const val INTERVALS_UNAVAILABLE = "INTERVALS_UNAVAILABLE"

    /** The coach's language model isn't set up on this server. */
    const val ROADS_UNAVAILABLE = "ROADS_UNAVAILABLE"
    const val MAP_UNAVAILABLE = "MAP_UNAVAILABLE"

    /** This server has no forecast yet, or keeps none. */
    const val WEATHER_UNAVAILABLE = "WEATHER_UNAVAILABLE"
    const val COACH_NOT_CONNECTED = "COACH_NOT_CONNECTED"

    /** The coach's model failed, or its answers broke the training rules: nothing was proposed. Try again later. */
    const val COACH_UNAVAILABLE = "COACH_UNAVAILABLE"

    /** This server takes new accounts only for the emails its owner listed (`ALLOWED_EMAILS`), or with the owner's invite code. */
    const val REGISTRATION_CLOSED = "REGISTRATION_CLOSED"

    /** Too many requests of this kind for now; `Retry-After` says when to try again. */
    const val RATE_LIMITED = "RATE_LIMITED"

    /** Part of FitPlatform Plus. */
    const val PLUS_NEEDED = "PLUS_NEEDED"

    /** The store doesn't know this purchase, or it was made for another account. */
    const val PURCHASE_REFUSED = "PURCHASE_REFUSED"

    /** The store couldn't be asked, or isn't set up here. */
    const val STORE_UNAVAILABLE = "STORE_UNAVAILABLE"
    const val INTERNAL_ERROR = "INTERNAL_ERROR"
}
