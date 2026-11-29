package com.torapp.engine

import java.io.File
import kotlinx.coroutines.flow.SharedFlow

sealed interface TorrentEvent {
    data class Metadata(
        val id: String,
        val name: String,
        val totalBytes: Long,
        val filePaths: List<String>,
    ) : TorrentEvent

    data class Done(val id: String, val filePaths: List<String>) : TorrentEvent

    data class Error(val id: String, val message: String) : TorrentEvent

    data class State(val id: String, val state: String) : TorrentEvent
}

data class TorrentStats(
    val progress: Float,
    val downloaded: Long,
    val total: Long,
    val speed: Long,
    val uploadSpeed: Long,
    val peers: Int,
    val state: String,
)

/** Total size and the contiguous downloaded prefix of one file in a torrent. */
data class FileAvailability(
    val totalBytes: Long,
    val availableBytes: Long,
)

enum class FilePriority { NORMAL, HIGH, IGNORE }

enum class TrackerState { WORKING, UPDATING, NOT_CONTACTED, NOT_WORKING }

data class TorrentFileEntry(
    val index: Int,
    val name: String,
    val path: String,
    val size: Long,
    val downloaded: Long,
    val priority: FilePriority,
)

data class TorrentTracker(
    val url: String,
    val state: TrackerState,
    val message: String = "",
)

data class TorrentPeer(
    val endpoint: String,
    val client: String,
    val progress: Float,
    val downloadSpeed: Int,
    val uploadSpeed: Int,
    val downloaded: Long,
    val uploaded: Long,
    val isSeed: Boolean,
)

data class TorrentDetail(
    val id: String,
    val name: String,
    val infoHash: String,
    val savePath: String,
    val totalBytes: Long,
    val downloadedBytes: Long,
    val uploadedBytes: Long,
    val progress: Float,
    val downloadSpeed: Long,
    val uploadSpeed: Long,
    val etaSeconds: Long?,
    val seeders: Int,
    val leechers: Int,
    val connectedSeeders: Int,
    val connectedLeechers: Int,
    val shareRatio: Float,
    val availability: Float,
    val piecesDone: Int,
    val piecesTotal: Int,
    val pieceLength: Long,
    val state: String,
    val files: List<TorrentFileEntry>,
    val trackers: List<TorrentTracker>,
    val peers: List<TorrentPeer>,
    val canModify: Boolean,
)

interface TorrentEngine {
    val events: SharedFlow<TorrentEvent>

    fun start()

    fun add(id: String, magnet: String, saveDir: String, sequential: Boolean)

    /**
     * Keep all traffic on these local addresses. Null lifts the restriction; an
     * empty list stops all traffic until addresses are given again.
     */
    fun restrictTo(addresses: List<String>?)

    /**
     * Bytes received and sent since the session started, protocol overhead
     * included. Null while there is no session.
     */
    fun sessionTotals(): Pair<Long, Long>?

    /** Global libtorrent rate limits in bytes/second; 0 means unlimited. */
    fun setRateLimits(downloadBytesPerSecond: Int, uploadBytesPerSecond: Int)

    /** Per-torrent limits in bytes/second; 0 means follow the global limit. */
    fun setTorrentRateLimits(id: String, downloadBytesPerSecond: Int, uploadBytesPerSecond: Int)

    /** Add an imported .torrent file; the id is its info hash. */
    fun addTorrent(id: String, torrentFile: File, saveDir: String, sequential: Boolean)

    fun pause(id: String)

    fun resume(id: String)

    fun remove(id: String)

    /** Delete the saved state of a torrent that is gone for good. */
    fun forget(id: String)

    /** Ask for the state of every torrent that has changed to be saved. */
    fun saveResumeData()

    fun stats(id: String): TorrentStats?

    fun filePaths(id: String): List<String>

    /** Null when the torrent is not attached (e.g. a completed history item). */
    fun fileAvailability(id: String, fileIndex: Int): FileAvailability?

    /** True when every piece covering this byte range is present; null when unattached. */
    fun isRangeAvailable(id: String, fileIndex: Int, start: Long, end: Long): Boolean?
    /** Ask libtorrent to fetch this file's piece range first, for streaming. */
    /** Request the first and last pieces of a file ahead of the rest. */
    fun warmUp(id: String, fileIndex: Int)

    fun prioritizeStream(id: String, fileIndex: Int, byteOffset: Long)

    /** Full snapshot for the details screen. Null when the torrent is not attached. */
    fun details(id: String): TorrentDetail?

    /** Replace priorities for every file; the list must match the torrent's file count. */
    fun setFilePriorities(id: String, priorities: List<FilePriority>): Boolean

    /** Replace the tracker list and announce immediately. */
    fun replaceTrackers(id: String, urls: List<String>): Boolean

    fun reannounce(id: String)

    fun recheck(id: String)

    fun stop()
}
