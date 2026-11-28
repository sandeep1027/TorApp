package com.torapp.data

import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
enum class DownloadStatus { DOWNLOADING, QUEUED, PAUSED, FAILED, SELECTING, SEEDING }

@Serializable
enum class DownloadKind { TORRENT, DEBRID }

@Serializable
data class DownloadRecord(
    val id: String,
    val name: String,
    val magnet: String,
    /** Absolute path to an imported .torrent file, or null for a magnet. */
    val torrentFile: String? = null,
    val source: String? = null,
    val dir: String,
    val status: DownloadStatus = DownloadStatus.DOWNLOADING,
    val progress: Int = 0,
    val totalBytes: Long = 0,
    val downloadedBytes: Long = 0,
    val speed: Long = 0,
    val peers: Int = 0,
    val etaSeconds: Long? = null,
    val error: String? = null,
    /** Epoch millis for a scheduled start; null means start now. */
    val scheduledAt: Long? = null,
    val addedAt: Long = System.currentTimeMillis(),
    val filePaths: List<String> = emptyList(),
    /** User-edited tracker URLs; empty means the magnet/settings trackers are used. */
    val trackers: List<String> = emptyList(),
    /** FilePriority ordinals (NORMAL, HIGH, IGNORE), in torrent file order. */
    val filePriorities: List<Int> = emptyList(),
    val kind: DownloadKind = DownloadKind.TORRENT,
    /** Per-torrent limits in KB/s; 0 means use the global limit. */
    val downloadLimitKbps: Int = 0,
    val uploadLimitKbps: Int = 0,
    /** Signed direct URL for a debrid download. */
    val directUrl: String = "",
    /** Human-readable provider label (TorBox / Real-Debrid). */
    val provider: String? = null,
    /** Debrid retry identity; null for torrents and legacy records. */
    val debridProviderKey: String? = null,
    val debridTorrentId: String? = null,
    val debridFileId: String? = null,
    val debridFileName: String? = null,
    /** Started by streaming, to be removed once it has been watched. */
    val deleteAfterWatching: Boolean = false,
)

@Serializable
data class HistoryRecord(
    val id: String,
    val name: String,
    val magnet: String,
    val source: String? = null,
    val dir: String,
    val sizeBytes: Long = 0,
    val completedAt: Long = System.currentTimeMillis(),
    val filePaths: List<String> = emptyList(),
    val provider: String? = null,
    val deleteAfterWatching: Boolean = false,
)

class StateStore(root: File) {
    private val directory = File(root, "state").apply { mkdirs() }
    private val queueFile = File(directory, "queue.json")
    private val historyFile = File(directory, "history.json")
    private val json = Json {
        prettyPrint = true
        encodeDefaults = true
        ignoreUnknownKeys = true
    }

    suspend fun loadDownloads(): List<DownloadRecord> = withContext(Dispatchers.IO) {
        read(queueFile) { json.decodeFromString<List<DownloadRecord>>(it) } ?: emptyList()
    }

    suspend fun saveDownloads(items: List<DownloadRecord>) = withContext(Dispatchers.IO) {
        write(queueFile, json.encodeToString(items))
    }

    suspend fun loadHistory(): List<HistoryRecord> = withContext(Dispatchers.IO) {
        read(historyFile) { json.decodeFromString<List<HistoryRecord>>(it) } ?: emptyList()
    }

    suspend fun saveHistory(items: List<HistoryRecord>) = withContext(Dispatchers.IO) {
        write(historyFile, json.encodeToString(items))
    }

    private fun <T> read(file: File, decode: (String) -> T): T? = runCatching {
        if (file.exists()) decode(file.readText()) else null
    }.getOrNull()

    private fun write(file: File, text: String) {
        runCatching {
            file.parentFile?.mkdirs()
            val tmp = File(file.parentFile, "${file.name}.tmp")
            tmp.writeText(text)
            if (!tmp.renameTo(file)) {
                file.writeText(text)
                tmp.delete()
            }
        }
    }
}
