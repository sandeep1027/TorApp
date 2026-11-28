package com.torapp.data

import android.content.Context
import com.torapp.engine.TorrentEngine
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Bytes moved: torrent traffic both ways, and direct (debrid) downloads. */
@Serializable
data class Traffic(
    val downloaded: Long = 0,
    val uploaded: Long = 0,
    val direct: Long = 0,
) {
    operator fun plus(other: Traffic) = Traffic(
        downloaded + other.downloaded,
        uploaded + other.uploaded,
        direct + other.direct,
    )

    val isEmpty: Boolean get() = downloaded == 0L && uploaded == 0L && direct == 0L
}

@Serializable
data class Statistics(
    /** The day counting began, as yyyy-mm-dd. */
    val since: String,
    val total: Traffic = Traffic(),
    /** The last [DAYS_KEPT] days that had traffic. */
    val days: Map<String, Traffic> = emptyMap(),
) {
    /** Traffic on the [count] days up to and including [today]. */
    fun recent(count: Long, today: LocalDate = LocalDate.now()): Traffic {
        val first = today.minusDays(count - 1).toString()
        return days.filterKeys { it >= first }.values.fold(Traffic(), Traffic::plus)
    }
}

private const val DAYS_KEPT = 30

/** Counts what has been moved, and remembers it on the device. */
class StatsStore(context: Context, private val engine: TorrentEngine) {
    private val file = File(context.filesDir, "state/statistics.json")
    private val json = Json { ignoreUnknownKeys = true }
    private val _statistics = MutableStateFlow(load())
    val statistics: StateFlow<Statistics> = _statistics.asStateFlow()

    // The session's own counters at the last look.
    private var lastDownload = 0L
    private var lastUpload = 0L
    // Direct bytes not yet added to the totals.
    private var pendingDirect = 0L

    @Synchronized
    fun addDirect(bytes: Long) {
        pendingDirect += bytes
    }

    /** Add what has moved since the last call. */
    @Synchronized
    fun sample() {
        val session = engine.sessionTotals()
        var moved = Traffic(direct = pendingDirect)
        pendingDirect = 0
        if (session != null) {
            val (download, upload) = session
            // A counter that went backwards belongs to a new session.
            moved += Traffic(
                downloaded = if (download >= lastDownload) download - lastDownload else download,
                uploaded = if (upload >= lastUpload) upload - lastUpload else upload,
            )
            lastDownload = download
            lastUpload = upload
        } else {
            lastDownload = 0
            lastUpload = 0
        }
        if (moved.isEmpty) return
        val today = LocalDate.now().toString()
        val current = _statistics.value
        val days = (current.days + (today to ((current.days[today] ?: Traffic()) + moved)))
            .entries.sortedByDescending { it.key }.take(DAYS_KEPT)
            .associate { it.toPair() }
        save(current.copy(total = current.total + moved, days = days))
    }

    @Synchronized
    fun reset() {
        pendingDirect = 0
        engine.sessionTotals()?.let { (download, upload) ->
            lastDownload = download
            lastUpload = upload
        }
        save(Statistics(since = LocalDate.now().toString()))
    }

    private fun save(next: Statistics) {
        _statistics.value = next
        runCatching {
            file.parentFile?.mkdirs()
            val tmp = File(file.parentFile, "${file.name}.tmp")
            tmp.writeText(json.encodeToString(next))
            if (!tmp.renameTo(file)) {
                file.writeText(tmp.readText())
                tmp.delete()
            }
        }
    }

    private fun load(): Statistics = runCatching {
        if (file.exists()) json.decodeFromString<Statistics>(file.readText()) else null
    }.getOrNull() ?: Statistics(since = LocalDate.now().toString()).also {
        // Remember the starting day even if nothing moves today.
        runCatching {
            file.parentFile?.mkdirs()
            file.writeText(json.encodeToString(it))
        }
    }
}
