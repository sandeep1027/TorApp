package com.torapp.engine

import java.io.File
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import org.libtorrent4j.AlertListener
import org.libtorrent4j.AnnounceEntry
import org.libtorrent4j.Priority
import org.libtorrent4j.SessionManager
import org.libtorrent4j.Sha1Hash
import org.libtorrent4j.TorrentFlags
import org.libtorrent4j.TorrentHandle
import org.libtorrent4j.TorrentInfo
import org.libtorrent4j.alerts.Alert
import org.libtorrent4j.alerts.FileErrorAlert
import org.libtorrent4j.alerts.MetadataReceivedAlert
import org.libtorrent4j.alerts.StateChangedAlert
import org.libtorrent4j.alerts.TorrentErrorAlert
import org.libtorrent4j.alerts.TorrentFinishedAlert
import org.libtorrent4j.swig.torrent_flags_t

/**
 * libtorrent4j-backed engine. The session lives for the app process; the
 * repository owns the per-torrent records and decides when to remove a handle.
 */
class LibtorrentEngine : TorrentEngine {
    private val _events = MutableSharedFlow<TorrentEvent>(
        replay = 0,
        extraBufferCapacity = 128,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    override val events: SharedFlow<TorrentEvent> = _events.asSharedFlow()

    private val lock = Any()
    private val accessLock = Any()
    @Volatile
    private var session: SessionManager? = null
    @Volatile
    private var failed: String? = null
    @Volatile
    private var downloadLimit = 0
    @Volatile
    private var uploadLimit = 0

    private val listener = object : AlertListener {
        override fun types(): IntArray? = null

        override fun alert(alert: Alert<*>) {
            runCatching { handleAlert(alert) }
        }
    }

    override fun start() {
        synchronized(lock) {
            if (session != null) return
            val created = SessionManager()
            try {
                created.addListener(listener)
                created.downloadRateLimit(downloadLimit)
                created.uploadRateLimit(uploadLimit)
                created.start()
                session = created
                failed = null
            } catch (t: Throwable) {
                failed = t.message ?: t.javaClass.simpleName
                runCatching { created.stop() }
                throw t
            }
        }
    }

    private fun requireSession(): SessionManager {
        session?.let { return it }
        start()
        return session ?: error("torrent session unavailable: ${failed ?: "unknown error"}")
    }

    override fun add(id: String, magnet: String, saveDir: String, sequential: Boolean) {
        val manager = requireSession()
        val dir = File(saveDir).apply { mkdirs() }
        if (find(manager, id) != null) return
        val flags: torrent_flags_t = if (sequential) {
            TorrentFlags.SEQUENTIAL_DOWNLOAD
        } else {
            torrent_flags_t()
        }
        manager.download(magnet, dir, flags)
    }

    override fun addTorrent(id: String, torrentFile: File, saveDir: String, sequential: Boolean) {
        val manager = requireSession()
        val dir = File(saveDir).apply { mkdirs() }
        if (find(manager, id) != null) return
        val info = TorrentInfo(torrentFile)
        manager.download(info, dir)
        val handle = find(manager, id) ?: return
        if (sequential) {
            handle.setFlags(TorrentFlags.SEQUENTIAL_DOWNLOAD, TorrentFlags.SEQUENTIAL_DOWNLOAD)
        }
    }

    override fun setRateLimits(downloadBytesPerSecond: Int, uploadBytesPerSecond: Int) {
        downloadLimit = downloadBytesPerSecond.coerceAtLeast(0)
        uploadLimit = uploadBytesPerSecond.coerceAtLeast(0)
        session?.let { manager ->
            runCatching {
                manager.downloadRateLimit(downloadLimit)
                manager.uploadRateLimit(uploadLimit)
            }
        }
    }

    override fun setTorrentRateLimits(
        id: String,
        downloadBytesPerSecond: Int,
        uploadBytesPerSecond: Int,
    ) {
        runCatching {
            handle(id)?.let { torrent ->
                torrent.setDownloadLimit(downloadBytesPerSecond.coerceAtLeast(0))
                torrent.setUploadLimit(uploadBytesPerSecond.coerceAtLeast(0))
            }
        }
    }

    override fun pause(id: String) {
        runCatching { handle(id)?.pause() }
    }

    override fun resume(id: String) {
        runCatching { handle(id)?.resume() }
    }

    override fun remove(id: String) {
        val manager = session ?: return
        val handle = find(manager, id) ?: return
        runCatching { manager.remove(handle) }
    }

    override fun stats(id: String): TorrentStats? = synchronized(accessLock) {
        val handle = handle(id) ?: return@synchronized null
        runCatching {
            val status = handle.status()
            val totalWanted = status.totalWanted()
            val total = when {
                totalWanted > 0 -> totalWanted
                status.total() > 0 -> status.total()
                else -> 0
            }
            TorrentStats(
                progress = status.progress().coerceIn(0f, 1f),
                downloaded = status.totalDone(),
                total = total,
                speed = status.downloadPayloadRate().toLong().coerceAtLeast(0),
                uploadSpeed = status.uploadPayloadRate().toLong().coerceAtLeast(0),
                peers = status.numPeers(),
                state = status.state()?.name ?: "unknown",
            )
        }.getOrNull()
    }

    override fun filePaths(id: String): List<String> = synchronized(accessLock) {
        val handle = handle(id) ?: return@synchronized emptyList()
        filePaths(handle)
    }

    override fun fileAvailability(id: String, fileIndex: Int): FileAvailability? =
        synchronized(accessLock) {
            val handle = handle(id) ?: return@synchronized null
            runCatching {
                val info = handle.torrentFile()
                val storage = info.files()
                if (fileIndex !in 0 until storage.numFiles()) return@runCatching null
                val total = storage.fileSize(fileIndex)
                if (total <= 0) return@runCatching null
                val status = handle.status(TorrentHandle.QUERY_PIECES)
                if (status.isFinished() || status.progress() >= 1f) {
                    return@runCatching FileAvailability(total, total)
                }
                val pieces = status.pieces()
                val pieceCount = pieces.size()
                if (pieceCount <= 0) return@runCatching FileAvailability(total, 0)
                val pieceLength = info.pieceLength().coerceAtLeast(1)
                val fileOffset = storage.fileOffset(fileIndex)
                val firstPiece = (fileOffset / pieceLength).toInt()
                    .coerceIn(0, pieceCount - 1)
                val lastPiece = ((fileOffset + total - 1) / pieceLength).toInt()
                    .coerceIn(firstPiece, pieceCount - 1)
                var piece = firstPiece
                while (piece <= lastPiece && pieces.getBit(piece)) piece++
                val available = if (piece > lastPiece) {
                    total
                } else {
                    ((piece.toLong() * pieceLength) - fileOffset).coerceIn(0, total)
                }
                FileAvailability(total, available)
            }.getOrNull()
        }

    override fun prioritizeStream(id: String, fileIndex: Int, byteOffset: Long) {
        synchronized(accessLock) {
            val handle = handle(id) ?: return
            runCatching {
                val info = handle.torrentFile()
                val storage = info.files()
                if (fileIndex !in 0 until storage.numFiles()) return
                val pieceLength = info.pieceLength().coerceAtLeast(1)
                val piece = ((storage.fileOffset(fileIndex) + byteOffset) / pieceLength).toInt()
                // A stream should win over the normal download order: force
                // sequential mode, start at the requested piece, and put the
                // media file at top priority so earlier subtitle files do not
                // hold back playback.
                handle.setFlags(TorrentFlags.SEQUENTIAL_DOWNLOAD, TorrentFlags.SEQUENTIAL_DOWNLOAD)
                handle.setSequentialRange(piece)
                handle.filePriority(fileIndex, Priority.TOP_PRIORITY)
            }
        }
    }

    override fun isRangeAvailable(
        id: String,
        fileIndex: Int,
        start: Long,
        end: Long,
    ): Boolean? = synchronized(accessLock) {
        val handle = handle(id) ?: return@synchronized null
        runCatching {
            if (start < 0 || end < start) return@runCatching false
            val info = handle.torrentFile()
            val storage = info.files()
            if (fileIndex !in 0 until storage.numFiles()) return@runCatching false
            val total = storage.fileSize(fileIndex)
            if (total <= 0 || start >= total) return@runCatching false
            val status = handle.status(TorrentHandle.QUERY_PIECES)
            if (status.isFinished() || status.progress() >= 1f) return@runCatching true
            val pieces = status.pieces()
            val pieceCount = pieces.size()
            if (pieceCount <= 0) return@runCatching false
            val pieceLength = info.pieceLength().coerceAtLeast(1)
            val fileOffset = storage.fileOffset(fileIndex)
            val lastByte = end.coerceAtMost(total - 1)
            val firstPiece = ((fileOffset + start) / pieceLength).toInt()
                .coerceIn(0, pieceCount - 1)
            val lastPiece = ((fileOffset + lastByte) / pieceLength).toInt()
                .coerceIn(firstPiece, pieceCount - 1)
            (firstPiece..lastPiece).all { pieces.getBit(it) }
        }.getOrDefault(false)
    }

    override fun details(id: String): TorrentDetail? = synchronized(accessLock) {
        val handle = handle(id) ?: return@synchronized null
        runCatching {
            val status = handle.status()
            val info = runCatching { handle.torrentFile() }.getOrNull()
            val storage = info?.files()
            val fileCount = storage?.numFiles() ?: 0
            val fileProgress = if (storage != null) {
                runCatching { handle.fileProgress() }.getOrNull()
            } else {
                null
            }
            val filePriorities = if (storage != null) {
                runCatching { handle.filePriorities() }.getOrNull()
            } else {
                null
            }
            val files = if (storage != null) {
                (0 until fileCount).mapNotNull { index ->
                    runCatching {
                        TorrentFileEntry(
                            index = index,
                            name = storage.fileName(index),
                            path = storage.filePath(index),
                            size = storage.fileSize(index),
                            downloaded = fileProgress?.getOrNull(index) ?: 0L,
                            priority = priorityOf(filePriorities?.getOrNull(index)),
                        )
                    }.getOrNull()
                }
            } else {
                emptyList()
            }

            val trackers = runCatching { handle.trackers() }
                .getOrDefault(emptyList())
                .mapNotNull { entry ->
                    runCatching {
                        val endpoint = entry.endpoints().firstOrNull()
                        val hash = endpoint?.infohashV1() ?: endpoint?.infohashV2()
                        val state = when {
                            hash?.updating() == true -> TrackerState.UPDATING
                            hash != null && hash.fails() > 0 -> TrackerState.NOT_WORKING
                            entry.isVerified() -> TrackerState.WORKING
                            else -> TrackerState.NOT_CONTACTED
                        }
                        TorrentTracker(
                            url = entry.url(),
                            state = state,
                            message = hash?.message().orEmpty(),
                        )
                    }.getOrNull()
                }

            val peers = runCatching { handle.peerInfo() }
                .getOrDefault(emptyList())
                .mapNotNull { peer ->
                    runCatching {
                        val progress = peer.progress()
                        TorrentPeer(
                            endpoint = peer.ip().orEmpty(),
                            client = peer.client().orEmpty(),
                            progress = progress,
                            downloadSpeed = peer.downSpeed(),
                            uploadSpeed = peer.upSpeed(),
                            downloaded = peer.totalDownload(),
                            uploaded = peer.totalUpload(),
                            isSeed = progress >= 0.999f,
                        )
                    }.getOrNull()
                }
                .sortedByDescending { it.downloadSpeed }

            val total = status.totalWanted().takeIf { it > 0 }
                ?: info?.totalSize()?.takeIf { it > 0 }
                ?: status.total()
            val downloaded = status.totalDone()
            val uploaded = status.totalPayloadUpload()
            val downSpeed = status.downloadPayloadRate().toLong().coerceAtLeast(0)
            val upSpeed = status.uploadPayloadRate().toLong().coerceAtLeast(0)
            val remaining = (total - downloaded).coerceAtLeast(0)
            val eta = if (downSpeed > 0 && remaining > 0) remaining / downSpeed else null
            val ratio = if (status.totalPayloadDownload() > 0) {
                uploaded.toFloat() / status.totalPayloadDownload()
            } else {
                0f
            }

            TorrentDetail(
                id = id,
                name = info?.name()?.takeIf { it.isNotBlank() }
                    ?: runCatching { status.name() }.getOrNull()
                    ?: id,
                infoHash = runCatching { handle.infoHash().toHex() }.getOrDefault(id),
                savePath = runCatching { handle.savePath() }.getOrDefault(""),
                totalBytes = total,
                downloadedBytes = downloaded,
                uploadedBytes = uploaded,
                progress = status.progress().coerceIn(0f, 1f),
                downloadSpeed = downSpeed,
                uploadSpeed = upSpeed,
                etaSeconds = eta,
                seeders = status.numComplete().coerceAtLeast(0),
                leechers = status.numIncomplete().coerceAtLeast(0),
                connectedSeeders = status.numSeeds().coerceAtLeast(0),
                connectedLeechers = status.numPeers().coerceAtLeast(0),
                shareRatio = ratio,
                availability = runCatching { status.distributedCopies() }
                    .getOrDefault(0f)
                    .coerceAtLeast(0f),
                piecesDone = status.numPieces().coerceAtLeast(0),
                piecesTotal = info?.numPieces()?.coerceAtLeast(0) ?: 0,
                pieceLength = info?.pieceLength()?.toLong()?.coerceAtLeast(0) ?: 0,
                state = runCatching { status.state().name }.getOrDefault("UNKNOWN"),
                files = files,
                trackers = trackers,
                peers = peers,
                canModify = true,
            )
        }.getOrNull()
    }

    override fun setFilePriorities(id: String, priorities: List<FilePriority>): Boolean =
        synchronized(accessLock) {
            val handle = handle(id) ?: return@synchronized false
            runCatching {
                val count = handle.torrentFile().files().numFiles()
                if (priorities.size != count) return@runCatching false
                val array = Array(count) { index ->
                    when (priorities[index]) {
                        FilePriority.IGNORE -> Priority.IGNORE
                        FilePriority.HIGH -> Priority.TOP_PRIORITY
                        FilePriority.NORMAL -> Priority.DEFAULT
                    }
                }
                handle.prioritizeFiles(array)
                true
            }.getOrDefault(false)
        }

    override fun replaceTrackers(id: String, urls: List<String>): Boolean =
        synchronized(accessLock) {
            val handle = handle(id) ?: return@synchronized false
            runCatching {
                val entries = urls.asSequence()
                    .map { it.trim() }
                    .filter { isTrackerUrl(it) }
                    .distinct()
                    .map { AnnounceEntry(it) }
                    .toList()
                handle.replaceTrackers(entries)
                handle.forceReannounce()
                true
            }.getOrDefault(false)
        }

    override fun reannounce(id: String) {
        synchronized(accessLock) {
            runCatching { handle(id)?.forceReannounce() }
        }
    }

    override fun recheck(id: String) {
        synchronized(accessLock) {
            runCatching { handle(id)?.forceRecheck() }
        }
    }

    private fun priorityOf(priority: Priority?): FilePriority = when {
        priority == null || priority == Priority.DEFAULT -> FilePriority.NORMAL
        priority == Priority.IGNORE -> FilePriority.IGNORE
        else -> FilePriority.HIGH
    }

    private fun isTrackerUrl(url: String): Boolean =
        url.startsWith("udp://") ||
            url.startsWith("http://") ||
            url.startsWith("https://") ||
            url.startsWith("ws://") ||
            url.startsWith("wss://")

    override fun stop() {
        synchronized(lock) {
            val manager = session
            session = null
            if (manager != null) {
                runCatching { manager.removeListener(listener) }
                runCatching { manager.stop() }
            }
        }
    }

    private fun handle(id: String): TorrentHandle? {
        val manager = session ?: return null
        return find(manager, id)
    }

    private fun find(manager: SessionManager, id: String): TorrentHandle? =
        runCatching { manager.find(Sha1Hash.parseHex(id)) }.getOrNull()

    private fun handleAlert(alert: Alert<*>) {
        when (alert) {
            is MetadataReceivedAlert -> {
                val handle = alert.handle()
                emitMetadata(handle)
            }
            is TorrentFinishedAlert -> {
                val handle = alert.handle()
                val id = hashOf(handle) ?: return
                _events.tryEmit(TorrentEvent.Done(id, filePaths(handle)))
            }
            is TorrentErrorAlert -> {
                val handle = alert.handle()
                val id = hashOf(handle) ?: return
                _events.tryEmit(TorrentEvent.Error(id, alert.message()))
            }
            is FileErrorAlert -> {
                val handle = alert.handle()
                val id = hashOf(handle) ?: return
                _events.tryEmit(TorrentEvent.Error(id, "file error: ${alert.message()}"))
            }
            is StateChangedAlert -> {
                val handle = alert.handle()
                val id = hashOf(handle) ?: return
                _events.tryEmit(TorrentEvent.State(id, alert.state.name))
            }
        }
    }

    private fun emitMetadata(handle: TorrentHandle) {
        val id = hashOf(handle) ?: return
        val info = runCatching { handle.torrentFile() }.getOrNull() ?: return
        val files = runCatching { info.files() }.getOrNull()
        val paths = if (files != null) {
            (0 until files.numFiles()).mapNotNull { index ->
                runCatching { files.filePath(index) }.getOrNull()
            }
        } else {
            emptyList()
        }
        val name = runCatching { info.name() }.getOrNull()
            ?.takeIf { it.isNotBlank() }
            ?: runCatching { handle.status().name() }.getOrNull()
            ?: id
        val total = runCatching { info.totalSize() }.getOrDefault(0L)
        _events.tryEmit(TorrentEvent.Metadata(id, name, total, paths))
    }

    private fun filePaths(handle: TorrentHandle): List<String> {
        val info = runCatching { handle.torrentFile() }.getOrNull() ?: return emptyList()
        val files = runCatching { info.files() }.getOrNull() ?: return emptyList()
        return (0 until files.numFiles()).mapNotNull { index ->
            runCatching { files.filePath(index) }.getOrNull()
        }
    }

    private fun hashOf(handle: TorrentHandle): String? =
        runCatching { handle.infoHash().toHex() }.getOrNull()
}
