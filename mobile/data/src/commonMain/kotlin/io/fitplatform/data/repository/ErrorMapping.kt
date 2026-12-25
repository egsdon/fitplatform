package io.fitplatform.data.repository

import io.fitplatform.contracts.api.error.ErrorCodes
import io.fitplatform.data.api.ApiCallException
import io.fitplatform.domain.AppError
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.inYourLanguage
import io.ktor.client.plugins.HttpRequestTimeoutException
import kotlinx.coroutines.CancellationException
import kotlinx.io.IOException
import kotlinx.serialization.SerializationException

/** Runs an API call and turns every expected failure into an [AppError]. */
internal suspend fun <T> apiCall(block: suspend () -> T): Outcome<T> = try {
    Outcome.Success(block())
} catch (e: CancellationException) {
    throw e
} catch (e: ApiCallException) {
    Outcome.Failure(e.toAppError())
} catch (_: HttpRequestTimeoutException) {
    Outcome.Failure(AppError.Network)
} catch (_: IOException) {
    Outcome.Failure(AppError.Network)
} catch (e: SerializationException) {
    Outcome.Failure(AppError.Unexpected(e.message))
}

/** What it says is in the phone's language from here on. */
internal fun ApiCallException.toAppError(): AppError = when (val e = inEnglish()) {
    is AppError.InvalidCredentials -> AppError.InvalidCredentials(e.message.inYourLanguage())
    is AppError.Validation -> AppError.Validation(e.fieldErrors.mapValues { it.value.inYourLanguage() }, e.message?.inYourLanguage())
    is AppError.Conflict -> AppError.Conflict(e.message.inYourLanguage())
    is AppError.Server -> AppError.Server(e.status, e.message?.inYourLanguage())
    else -> e
}

private fun ApiCallException.inEnglish(): AppError {
    val p = problem
    return when {
        p?.code == ErrorCodes.INVALID_CREDENTIALS -> AppError.InvalidCredentials(p.title)
        p?.code == ErrorCodes.VALIDATION_FAILED || p?.code == ErrorCodes.EMAIL_TAKEN || p?.code == ErrorCodes.USERNAME_TAKEN || p?.code == ErrorCodes.REGISTRATION_CLOSED ->
            AppError.Validation(p.fieldErrors.associate { it.field to it.message }, p.title)
        p?.code == ErrorCodes.VERSION_CONFLICT -> AppError.Conflict(
            "This was changed on another device. We loaded the latest version; make your edit again.",
        )
        // The server's text names the other plan's id, which means nothing to a person.
        p?.code == ErrorCodes.PLAN_ALREADY_ACTIVE -> AppError.Server(
            status,
            "You already have a plan in progress. Stop it from its page before approving this one.",
        )
        p?.code == ErrorCodes.GARMIN_NOT_CONFIGURED -> AppError.Server(status, "Garmin isn't set up on this server yet.")
        p?.code == ErrorCodes.GARMIN_KEY_REFUSED -> AppError.Server(status, "Garmin didn't accept this key. Copy all of it and try again.")
        p?.code == ErrorCodes.GARMIN_UNAVAILABLE -> AppError.Server(status, "Garmin can't be reached. Try again in a few minutes.")
        p?.code == ErrorCodes.INTERVALS_KEY_REFUSED -> AppError.Server(status, "intervals.icu didn't accept this key. Copy it again.")
        p?.code == ErrorCodes.INTERVALS_UNAVAILABLE -> AppError.Server(status, "intervals.icu can't be reached. Try again in a minute.")
        p?.code == ErrorCodes.INTERVALS_NOT_CONFIGURED -> AppError.Server(status, "intervals.icu isn't set up on this server yet.")
        p?.code == ErrorCodes.EMAIL_CODE_NEEDED -> AppError.EmailCodeNeeded
        p?.code == ErrorCodes.EMAIL_NOT_SENT -> AppError.Server(status, "The email couldn't be sent. Try again in a minute.")
        p?.code == ErrorCodes.EMAIL_NOT_CONFIGURED -> AppError.Server(status, "This server can't send emails yet.")
        p?.code == ErrorCodes.STORE_UNAVAILABLE -> AppError.Server(status, "The store can't be reached. Try again in a minute.")
        p?.code == ErrorCodes.RATE_LIMITED -> AppError.Server(status, p.detail ?: p.title)
        status == 401 -> AppError.SessionExpired
        status == 404 -> AppError.NotFound
        status >= 500 -> AppError.Server(status, null)
        else -> AppError.Server(status, p?.detail ?: p?.title)
    }
}
