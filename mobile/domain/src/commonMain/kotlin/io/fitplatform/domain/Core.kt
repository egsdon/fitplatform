package io.fitplatform.domain

/** Result of an operation that can fail in an expected way. */
sealed interface Outcome<out T> {
    data class Success<T>(val value: T) : Outcome<T>
    data class Failure(val error: AppError) : Outcome<Nothing>
}

inline fun <T, R> Outcome<T>.map(f: (T) -> R): Outcome<R> = when (this) {
    is Outcome.Success -> Outcome.Success(f(value))
    is Outcome.Failure -> this
}

/** Failures the UI knows how to explain. */
sealed interface AppError {
    /** No connection, DNS failure, timeout. Cached data is still shown. */
    data object Network : AppError

    /** The session ended (refresh token rejected); the user must sign in again. */
    data object SessionExpired : AppError

    data class InvalidCredentials(val message: String) : AppError

    /** A code was emailed: send the sign-up again with it. */
    data object EmailCodeNeeded : AppError

    /** Field name → message, from shared validation or the server. */
    data class Validation(val fieldErrors: Map<String, String>, val message: String? = null) : AppError

    /** Someone else changed the data first (another device). */
    data class Conflict(val message: String) : AppError

    /** It doesn't exist (any more): deleted, possibly on another device. */
    data object NotFound : AppError

    data class Server(val status: Int, val message: String?) : AppError

    data class Unexpected(val message: String?) : AppError
}

fun AppError.userMessage(): String = when (this) {
    AppError.Network -> "You're offline or the server can't be reached. Try again."
    AppError.SessionExpired -> "Your session expired. Sign in again."
    is AppError.InvalidCredentials -> message
    AppError.EmailCodeNeeded -> "Enter the code we emailed you."
    is AppError.Validation -> message ?: "Check the highlighted fields."
    is AppError.Conflict -> message
    AppError.NotFound -> "This was deleted or isn't available any more."
    is AppError.Server -> message ?: "Something went wrong on our side (error $status). Try again."
    is AppError.Unexpected -> "Something went wrong. Try again."
}
