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

        /** Puts a sentence the server or the shared checks wrote in English into the phone's language. */
        @Volatile
        var said: (String) -> String = { it }
    }
}

/** This sentence of the server's or the shared checks', in the phone's language. */
fun String.inYourLanguage(): String = ErrorWords.said(this)
