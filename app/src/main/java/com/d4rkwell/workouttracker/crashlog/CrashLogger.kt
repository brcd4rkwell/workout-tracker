package com.d4rkwell.workouttracker.crashlog

import android.content.Context
import android.os.Build
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Catches any crash (uncaught exception) anywhere in the app and writes
 * the full details — what broke, where, and basic device info — to a
 * plain text file in the app's own storage, before letting the crash
 * continue normally. Without this, a crash just closes the app with no
 * record anywhere the person can get to; with it, there's always a file
 * to open and share afterward (see CrashLogScreen) so the real cause can
 * be found instead of guessed at.
 *
 * Install this once, as early as possible — see WorkoutApplication.
 */
object CrashLogger {

    private const val LOG_FILE_NAME = "crash_log.txt"
    private const val MAX_LOG_FILE_BYTES = 500_000L // keep the file from growing without bound

    fun install(context: Context) {
        val appContext = context.applicationContext
        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()

        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                writeCrashReport(appContext, thread, throwable)
            } catch (_: Exception) {
                // If writing the crash report itself fails, there's nothing
                // more we can safely do — fall through to the previous
                // handler (or default OS behavior) regardless.
            }
            // Always hand off to whatever handler would normally run (the
            // system default, which shows the "app keeps stopping" dialog
            // and closes the process) — this logger only ever adds a
            // record, never changes how the crash itself is handled.
            previousHandler?.uncaughtException(thread, throwable)
                ?: run {
                    android.os.Process.killProcess(android.os.Process.myPid())
                    kotlin.system.exitProcess(10)
                }
        }
    }

    private fun writeCrashReport(context: Context, thread: Thread, throwable: Throwable) {
        val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
        val stackTraceWriter = StringWriter()
        throwable.printStackTrace(PrintWriter(stackTraceWriter))

        val report = buildString {
            appendLine("===== Crash report: ${sdf.format(Date())} =====")
            appendLine("Thread: ${thread.name}")
            appendLine("Android version: ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
            appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL}")
            appendLine()
            appendLine(stackTraceWriter.toString())
            appendLine()
        }

        val file = getLogFile(context)
        // Prepend so the newest crash is always at the top — the person
        // (or whoever reads this file) shouldn't have to scroll through
        // old crashes to find the one that just happened.
        val existing = if (file.exists() && file.length() < MAX_LOG_FILE_BYTES) file.readText() else ""
        file.writeText(report + existing)
    }

    fun getLogFile(context: Context): File =
        File(context.applicationContext.filesDir, LOG_FILE_NAME)

    fun hasLog(context: Context): Boolean = getLogFile(context).exists() && getLogFile(context).length() > 0

    fun readLog(context: Context): String =
        if (hasLog(context)) getLogFile(context).readText() else ""

    fun clearLog(context: Context) {
        val file = getLogFile(context)
        if (file.exists()) file.delete()
    }
}
