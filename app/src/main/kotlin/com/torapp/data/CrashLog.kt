package com.torapp.data

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import com.torapp.BuildConfig
import com.torapp.core.report.redactReport
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val MAX_TRACE = 20_000

/**
 * Keeps a report of the last crash on the device. Nothing is sent anywhere; the
 * user can read the report and share it.
 */
object CrashLog {
    private fun directory(context: Context) = File(context.filesDir, "crash")

    private fun reportFile(context: Context) = File(directory(context), "last.txt")

    // Present until the user has been told about the report.
    private fun newMarker(context: Context) = File(directory(context), "new")

    private fun exitMarker(context: Context) = File(directory(context), "exit-seen")

    fun install(context: Context) {
        val app = context.applicationContext
        EngineLog.install(app)
        // What the engine did before this start, read before anything is added.
        val before = EngineLog.tail()
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching {
                write(
                    app,
                    "Crash on thread ${thread.name}",
                    error.stackTraceToString(),
                    engineLog = EngineLog.tail(),
                )
                // This exit is now reported; do not report it a second time.
                exitMarker(app).writeText(System.currentTimeMillis().toString())
            }
            previous?.uncaughtException(thread, error)
        }
        Thread { runCatching { recordSystemExit(app, before) } }.start()
    }

    fun read(context: Context): String? =
        reportFile(context).takeIf { it.isFile }?.let { runCatching { it.readText() }.getOrNull() }

    fun hasNew(context: Context): Boolean = newMarker(context).exists()

    fun markSeen(context: Context) {
        newMarker(context).delete()
    }

    fun delete(context: Context) {
        reportFile(context).delete()
        newMarker(context).delete()
    }

    private fun write(
        context: Context,
        what: String,
        trace: String,
        atMillis: Long = System.currentTimeMillis(),
        engineLog: String? = null,
    ) {
        directory(context).mkdirs()
        val time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss Z", Locale.US).format(Date(atMillis))
        val header = listOf(
            "TorPlayer ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}, ${BuildConfig.GIT_COMMIT})",
            "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
            "Device ${Build.MANUFACTURER} ${Build.MODEL}",
            "Time $time",
            what,
        ).joinToString("\n")
        // The engine log was cleaned as it was written.
        val engine = engineLog?.let { "\n--- engine log ---\n$it" }.orEmpty()
        reportFile(context).writeText("$header\n\n${redactReport(trace.take(MAX_TRACE))}\n$engine")
        newMarker(context).writeText("")
    }

    /**
     * A fault in native code, or a freeze, ends the app without reaching the
     * handler above. Android 11 and later remember why the app last ended.
     */
    private fun recordSystemExit(context: Context, engineLog: String?) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        val manager = context.getSystemService(ActivityManager::class.java) ?: return
        val marker = exitMarker(context)
        val seen = marker.takeIf { it.isFile }?.readText()?.toLongOrNull()
        val exit = manager.getHistoricalProcessExitReasons(context.packageName, 0, 10)
            .firstOrNull {
                it.processName == context.packageName &&
                    (
                        it.reason == ApplicationExitInfo.REASON_CRASH_NATIVE ||
                            it.reason == ApplicationExitInfo.REASON_ANR
                        )
            }
        directory(context).mkdirs()
        // On the first run, old exits belong to earlier versions of the app.
        if (seen != null && exit != null && exit.timestamp > seen) {
            val what = if (exit.reason == ApplicationExitInfo.REASON_ANR) {
                "The app stopped responding"
            } else {
                "Crash in native code"
            }
            // Only a freeze comes with a readable (text) trace.
            val trace = if (exit.reason == ApplicationExitInfo.REASON_ANR) {
                runCatching {
                    exit.traceInputStream?.bufferedReader()?.use { reader ->
                        val buffer = CharArray(MAX_TRACE)
                        val length = reader.read(buffer)
                        String(buffer, 0, length.coerceAtLeast(0))
                    }
                }.getOrNull()
            } else {
                null
            }
            write(
                context,
                what,
                listOfNotNull(exit.description, trace).joinToString("\n"),
                exit.timestamp,
                engineLog,
            )
        }
        val latest = maxOf(seen ?: 0L, exit?.timestamp ?: 0L)
        marker.writeText((if (seen == null) System.currentTimeMillis() else latest).toString())
    }
}
