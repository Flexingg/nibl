package com.bytelog.app.util

import android.content.Context
import android.os.Build
import android.os.Process
import android.os.SystemClock
import com.bytelog.app.BuildConfig
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.time.Instant

/**
 * Keeps the last crash on the phone, so the next launch can show it (and the user can copy it) instead of the app
 * only closing. Nothing leaves the phone unless the user shares it.
 */
object CrashLog {
    private const val FILE = "last_crash.txt"

    /** Records any uncaught exception, then lets Android close the app as before. Call first in Application.onCreate. */
    fun install(context: Context) {
        val app = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching { File(app.filesDir, FILE).writeText(report(thread, error)) }
            previous?.uncaughtException(thread, error)
        }
    }

    private fun stallFile(context: Context) = File(context.noBackupFilesDir, "last_fab_stall.txt")
    const val STALL_PREFIX = "Add button stalled"

    internal fun recordFabStall(context: Context, main: Thread) {
        runCatching {
            val error = IllegalStateException("Main thread unresponsive for 3 seconds after touching Add")
            error.stackTrace = main.stackTrace
            stallFile(context).writeText(STALL_PREFIX + "\n" + report(main, error))
        }
    }

    /** Prioritize real crashes over a slow or blocked Add interaction. */
    fun pending(context: Context): String? =
        runCatching {
            val crash = File(context.filesDir, FILE)
            val file = if (crash.exists()) crash else stallFile(context)
            file.takeIf { it.exists() }?.readText()?.takeIf { it.isNotBlank() }
        }.getOrNull()

    fun clear(context: Context) {
        runCatching { File(context.filesDir, FILE).delete() }
        runCatching { stallFile(context).delete() }
    }

    fun report(thread: Thread, error: Throwable): String {
        val trace = StringWriter().also { error.printStackTrace(PrintWriter(it)) }.toString()
        val upMs = runCatching { SystemClock.elapsedRealtime() - Process.getStartElapsedRealtime() }.getOrDefault(-1L)
        return buildString {
            appendLine("${BuildConfig.APP_NAME} ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) ${BuildConfig.APPLICATION_ID}")
            appendLine("Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}), ${Build.MANUFACTURER} ${Build.MODEL}")
            appendLine("At ${Instant.now()}, ${upMs / 1000}s after start, thread ${thread.name}")
            appendLine()
            append(trace.take(60_000))
        }
    }
}
