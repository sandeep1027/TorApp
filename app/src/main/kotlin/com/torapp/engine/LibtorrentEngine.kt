package com.torapp.engine

import org.libtorrent4j.swig.libtorrent
import org.libtorrent4j.swig.error_code
import org.libtorrent4j.alerts.SaveResumeDataFailedAlert
import org.libtorrent4j.alerts.SaveResumeDataAlert
import org.libtorrent4j.Vectors
import org.libtorrent4j.AddTorrentParams
import java.util.concurrent.ConcurrentHashMap
import com.torapp.core.magnet.trackersOf
import android.util.Log
import com.torapp.core.net.ANY_INTERFACE
import com.torapp.core.net.InterfaceSettings
import com.torapp.core.net.interfaceSettings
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
import org.libtorrent4j.SessionParams
import org.libtorrent4j.SettingsPack
import org.libtorrent4j.swig.settings_pack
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
class LibtorrentEngine(
    private val resume: ResumeFiles,
    private val log: (String) -> Unit,
) : TorrentEngine {
    // Torrents currently in the session, for saving their state.
    private val attached = ConcurrentHashMap.newKeySet<String>()
    private val _events = MutableSharedFlow<TorrentEvent>(
        replay = 0,
        extraBufferCapacity = 128,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    override val events: SharedFlow<TorrentEvent> = _events.asSharedFlow()

    private val lock = Any()
    private val accessLock = Any()
    private val pieces = PieceTracker()
    @Volatile
    private var session: SessionManager? = null
    @Volatile
    private var failed: String? = null
    @Volatile
    private var downloadLimit = 0
    @Volatile
    private var uploadLimit = 0
    // Addresses traffic must stay on; null means no restriction.
    @Volatile
    private var restriction: List<String>? = null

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
                val allowed = restriction
                val params = if (allowed == null) {
                    SessionParams()
                } else {
                    // Restricted from the first packet, not just after starting.
                    SessionParams(networkSettings(interfaceSettings(allowed), restricted = true))
                }
                // The library's encryption code is built without thread safety,
                // and hashing pieces on disk threads while the network thread
                // does handshakes ends the app (libtorrent4j issues 286, 316).
                // This disk back-end has no threads: all of it runs on one.
                params.setPosixDiskIO()
                created.start(params)
                if (allowed != null && allowed.isEmpty()) created.pause()
                session = created
                failed = null
                log("session started" + if (allowed != null) " (restricted)" else "")
            } catch (t: Throwable) {
                failed = t.message ?: t.javaClass.simpleName
                log("session failed: $failed")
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
        resume.wanted(id)
        attached.add(id)
        if (find(manager, id) != null) return
        val restored = restore(manager, id, dir, sequential)
        if (restored != null) {
            // Trackers added since the state was saved.
            trackersOf(magnet).forEach { url ->
                runCatching { restored.addTracker(AnnounceEntry(url)) }
            }
            return
        }
        val flags: torrent_flags_t = if (sequential) {
            TorrentFlags.SEQUENTIAL_DOWNLOAD
        } else {
            torrent_flags_t()
        }
        log("${tag(id)} add magnet")
        manager.download(magnet, dir, flags)
    }

    /** Add a torrent from its saved state; null when there is none to use. */
    private fun restore(
        manager: SessionManager,
        id: String,
        dir: File,
        sequential: Boolean,
    ): TorrentHandle? {
        val saved = resume.read(id) ?: return null
        val handle = runCatching {
            val error = error_code()
            val params = libtorrent.read_resume_data_ex(Vectors.bytes2byte_vector(saved), error)
            check(error.value() == 0) { error.message() }
            // The folder may have moved, as when an SD card is chosen.
            params.setSave_path(dir.absolutePath)
            val added = manager.swig().add_torrent(params, error)
            check(error.value() == 0 && added.is_valid) { error.message() }
            TorrentHandle(added)
        }.onFailure {
            log("${tag(id)} saved state unusable: ${it.message}")
            resume.discard(id)
        }.getOrNull() ?: return null
        // Never trust a state that turns out to be another torrent's.
        if (!hashOf(handle).equals(id, ignoreCase = true)) {
            log("${tag(id)} saved state belongs to another torrent")
            runCatching { manager.remove(handle) }
            resume.discard(id)
            return null
        }
        runCatching {
            if (sequential) {
                handle.setFlags(
                    TorrentFlags.SEQUENTIAL_DOWNLOAD,
                    TorrentFlags.SEQUENTIAL_DOWNLOAD,
                )
            }
        }
        log("${tag(id)} add from saved state")
        // No metadata alert follows, so report the file list from here.
        emitMetadata(handle)
        return handle
    }

    override fun addTorrent(id: String, torrentFile: File, saveDir: String, sequential: Boolean) {
        val manager = requireSession()
        val dir = File(saveDir).apply { mkdirs() }
        resume.wanted(id)
        attached.add(id)
        if (find(manager, id) != null) return
        if (restore(manager, id, dir, sequential) != null) return
        log("${tag(id)} add torrent file")
        val info = TorrentInfo(torrentFile)
        manager.download(info, dir)
        val handle = find(manager, id) ?: return
        if (sequential) {
            handle.setFlags(TorrentFlags.SEQUENTIAL_DOWNLOAD, TorrentFlags.SEQUENTIAL_DOWNLOAD)
        }
        // The library announces metadata only when it fetches it for a magnet;
        // a .torrent file brings its own, so report the file list from here.
        emitMetadata(handle)
    }

    override fun restrictTo(addresses: List<String>?) {
        synchronized(lock) {
            if (restriction == addresses) return
            restriction = addresses
            val manager = session ?: return
            runCatching {
                // Pause before narrowing, and resume only after widening.
                if (addresses != null && addresses.isEmpty()) manager.pause()
                manager.applySettings(
                    networkSettings(
                        addresses?.let(::interfaceSettings) ?: ANY_INTERFACE,
                        restricted = addresses != null,
                    ),
                )
                if (addresses == null || addresses.isNotEmpty()) manager.resume()
            }.onFailure { error ->
                // Never carry on unrestricted when the restriction cannot be set.
                Log.w("TorAppEngine", "could not change the network restriction", error)
                if (addresses != null) runCatching { manager.pause() }
            }
        }
    }

    private fun networkSettings(wanted: InterfaceSettings, restricted: Boolean): SettingsPack =
        SettingsPack()
            .setString(settings_pack.string_types.listen_interfaces.swigValue(), wanted.listen)
            .setString(settings_pack.string_types.outgoing_interfaces.swigValue(), wanted.outgoing)
            // These talk to the local network, outside any VPN.
            .setBoolean(settings_pack.bool_types.enable_lsd.swigValue(), !restricted)
            .setBoolean(settings_pack.bool_types.enable_upnp.swigValue(), !restricted)
            .setBoolean(settings_pack.bool_types.enable_natpmp.swigValue(), !restricted)

    override fun sessionTotals(): Pair<Long, Long>? {
        val manager = session ?: return null
        return runCatching { manager.totalDownload() to manager.totalUpload() }.getOrNull()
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
        runCatching {
            handle(id)?.let {
                it.pause()
                save(it)
            }
        }
    }

    override fun resume(id: String) {
        runCatching { handle(id)?.resume() }
    }

    override fun forget(id: String) {
        resume.drop(id)
    }

    override fun saveResumeData() {
        attached.forEach { id ->
            runCatching {
                handle(id)?.takeIf { it.isValid && it.needSaveResumeData() }?.let(::save)
            }
        }
    }

    // The answer arrives as an alert. The file list is saved with it.
    private fun save(handle: TorrentHandle) {
        runCatching { handle.saveResumeData(TorrentHandle.SAVE_INFO_DICT) }
    }

    override fun remove(id: String) {
        attached.remove(id)
        log("${tag(id)} remove")
        pieces.remove(id)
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
        pieces.availability(id, fileIndex) { handle(id) }

    override fun prioritizeStream(id: String, fileIndex: Int, byteOffset: Long) {
        runCatching { pieces.prioritize(id, fileIndex, byteOffset) { handle(id) } }
    }

    override fun warmUp(id: String, fileIndex: Int) {
        runCatching { pieces.warmUp(id, fileIndex) { handle(id) } }
    }

    override fun isRangeAvailable(
        id: String,
        fileIndex: Int,
        start: Long,
        end: Long,
    ): Boolean? = pieces.isRangeAvailable(id, fileIndex, start, end) { handle(id) }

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
        // A recheck can invalidate pieces that were cached as present.
        pieces.remove(id)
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
            pieces.clear()
            attached.clear()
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
                hashOf(handle)?.let { log("${tag(it)} file list received") }
                emitMetadata(handle)
                save(handle)
            }
            is SaveResumeDataAlert -> {
                val id = hashOf(alert.handle()) ?: return
                if (!resume.write(id, AddTorrentParams.writeResumeDataBuf(alert.params()))) {
                    log("${tag(id)} state not saved")
                }
            }
            is SaveResumeDataFailedAlert -> {
                val id = hashOf(alert.handle()) ?: return
                log("${tag(id)} state save failed: ${alert.error().message}")
            }
            is TorrentFinishedAlert -> {
                val handle = alert.handle()
                val id = hashOf(handle) ?: return
                log("${tag(id)} finished")
                save(handle)
                _events.tryEmit(TorrentEvent.Done(id, filePaths(handle)))
            }
            is TorrentErrorAlert -> {
                val handle = alert.handle()
                val id = hashOf(handle) ?: return
                log("${tag(id)} error: ${alert.message()}")
                _events.tryEmit(TorrentEvent.Error(id, alert.message()))
            }
            is FileErrorAlert -> {
                val handle = alert.handle()
                val id = hashOf(handle) ?: return
                log("${tag(id)} file error: ${alert.message()}")
                _events.tryEmit(TorrentEvent.Error(id, "file error: ${alert.message()}"))
            }
            is StateChangedAlert -> {
                val handle = alert.handle()
                val id = hashOf(handle) ?: return
                log("${tag(id)} state ${alert.state.name}")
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

    // The short name used in the engine log.
    private fun tag(id: String) = id.take(6)

    private fun hashOf(handle: TorrentHandle): String? =
        runCatching { handle.infoHash().toHex() }.getOrNull()
}
