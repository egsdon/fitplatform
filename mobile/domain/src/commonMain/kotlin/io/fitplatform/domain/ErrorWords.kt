package io.fitplatform.domain

import kotlin.concurrent.Volatile

/** What [userMessage] says when the server gave no words. English until the app sets it to the phone's language. */
data class ErrorWords(
    val offline: String = "You're offline or the server can't be reached. Try again.",
    val signedOut: String = "Your session expired. Sign in again.",
    val code: String = "Enter the code we emailed you.",
    val fields: String = "Check the highlighted fields.",
    val gone: String = "This was deleted or isn't available any more.",
    val unknown: String = "Something went wrong. Try again.",
) {
    companion object {
        @Volatile
        var now = ErrorWords()
    }
}
