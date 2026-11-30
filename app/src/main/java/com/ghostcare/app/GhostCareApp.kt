package com.ghostcare.app

import android.app.Application
import android.content.Context
import android.os.Build
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.util.Date

/**
 * Installs a crash logger so a force-close on a phone leaves a readable trace
 * behind. Sideloaded builds have no Play Console crash reporting, so without
 * this a "it just closes" report is undiagnosable.
 *
 * The log is written to both the app-private dir and the app's external files
 * dir, and the onboarding screen offers to show it on the next launch.
 */
class GhostCareApp : Application() {

    override fun onCreate() {
        super.onCreate()
        installCrashLogger()
    }

    private fun installCrashLogger() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                writeCrashLog(this, thread, throwable)
            } catch (ignored: Exception) {
                // Logging must never make the crash worse.
            }
            previous?.uncaughtException(thread, throwable)
        }
    }

    private fun writeCrashLog(context: Context, thread: Thread, t: Throwable) {
        val sw = StringWriter()
        t.printStackTrace(PrintWriter(sw))

        val version = try {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            "${info.versionName} (${info.longVersionCode})"
        } catch (e: Exception) {
            "unknown"
        }

        val text = buildString {
            appendLine("Ghost Care $version crashed")
            appendLine("When: ${Date()}")
            appendLine(
                "Device: ${Build.MANUFACTURER} ${Build.MODEL} · " +
                    "Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})"
            )
            appendLine("Thread: ${thread.name}")
            appendLine()
            append(sw.toString())
        }

        runCatching { File(context.filesDir, LOG_FILE).writeText(text) }
        runCatching {
            context.getExternalFilesDir(null)?.let { File(it, LOG_FILE).writeText(text) }
        }
    }

    companion object {
        private const val LOG_FILE = "crash-log.txt"

        /** The last crash trace, or null if the app has not crashed. */
        fun lastCrashLog(context: Context): String? =
            runCatching {
                val f = File(context.filesDir, LOG_FILE)
                if (f.exists()) f.readText() else null
            }.getOrNull()

        fun clearCrashLog(context: Context) {
            runCatching { File(context.filesDir, LOG_FILE).delete() }
            runCatching {
                context.getExternalFilesDir(null)?.let { File(it, LOG_FILE).delete() }
            }
        }
    }
}
