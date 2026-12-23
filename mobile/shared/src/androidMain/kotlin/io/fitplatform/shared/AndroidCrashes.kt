package io.fitplatform.shared

import android.content.Context
import android.os.Build
import java.io.File

/** Writes down what stops the app, then lets Android stop it as always. */
class AndroidCrashes(context: Context, private val version: String) : CrashFile {
    private val file = File(context.filesDir, "crash.json")

    fun watch() {
        val before = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching {
                write(CrashReports.words(error, "ANDROID", version, "Android ${Build.VERSION.RELEASE}", "${Build.MANUFACTURER} ${Build.MODEL}") { t -> t.stackTrace.map { "$it" } })
            }
            before?.uncaughtException(thread, error)
        }
    }

    override fun read(): String? = runCatching { file.readText() }.getOrNull()
    override fun write(text: String) = file.writeText(text)
    override fun delete() { file.delete() }
}
