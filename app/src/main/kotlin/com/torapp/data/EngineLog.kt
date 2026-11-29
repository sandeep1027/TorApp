package com.torapp.data

import android.content.Context
import com.torapp.core.report.redactReport
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

private const val MAX_BYTES = 64 * 1024
private const val TAIL_CHARS = 8_000

/**
 * A short record on the device of what the torrent engine has been doing, so
 * that a fault can be understood afterwards. It names no downloads: torrents
 * appear by the first characters of their hash, and it is cleaned like a crash
 * report before it is stored.
 */
object EngineLog {
    private val writer = Executors.newSingleThreadExecutor { task ->
        Thread(task, "engine-log").apply { isDaemon = true }
    }

    @Volatile
    private var file: File? = null

    fun install(context: Context) {
        file = File(context.filesDir, "crash/engine.log")
    }

    /** A short name for a torrent that does not reveal what it is. */
    fun tag(id: String): String = id.take(6)

    fun add(event: String) {
        val target = file ?: return
        val now = Date()
        // Off the caller's thread, which may be the library's own.
        writer.execute {
            runCatching {
                target.parentFile?.mkdirs()
                if (target.length() > MAX_BYTES) {
                    val kept = target.readText().takeLast(MAX_BYTES / 2)
                    target.writeText(kept.substringAfter('\n'))
                }
                val time = SimpleDateFormat("MM-dd HH:mm:ss", Locale.US).format(now)
                target.appendText("$time ${redactReport(event.take(300))}\n")
            }
        }
    }

    /** The newest lines, or null when there are none. */
    fun tail(): String? = runCatching {
        file?.takeIf { it.isFile }?.readText()?.takeLast(TAIL_CHARS)?.substringAfter('\n')
            ?.takeIf { it.isNotBlank() }
    }.getOrNull()
}
