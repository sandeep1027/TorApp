package com.torapp.data

import com.torapp.core.format.formatBytes
import com.torapp.core.transfer.spaceShortfall
import java.util.Collections
import com.torapp.core.transfer.StallWatch
import com.torapp.core.transfer.Sample
import com.torapp.core.transfer.Health
import android.os.SystemClock
import com.torapp.R
import com.torapp.i18n.str
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import androidx.annotation.RequiresApi
import androidx.documentfile.provider.DocumentFile
import com.torapp.engine.FilePriority
import com.torapp.engine.TorrentDetail
import com.torapp.engine.TorrentEngine
import com.torapp.engine.TorrentEvent
import com.torapp.engine.TorrentFileEntry
import com.torapp.engine.TorrentTracker
import com.torapp.engine.TrackerState
import com.torapp.service.BackgroundWork
import com.torapp.service.DownloadService
import com.torapp.service.NotificationHelper
import com.torapp.core.debrid.DebridProvider
import com.torapp.core.debrid.DebridResolution
import com.torapp.core.magnet.parseInput
import com.torapp.core.net.percentEncode
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Request
import org.libtorrent4j.TorrentInfo

class DownloadRepository(
    private val context: Context,
    private val settings: SettingsStore,
    private val engine: TorrentEngine,
    private val debrid: DebridRepository? = null,
    private val stateStore: StateStore = StateStore(context.filesDir),
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val torrentDir = File(context.filesDir, "state/torrents").apply { mkdirs() }
    private val _downloads = MutableStateFlow<List<DownloadRecord>>(emptyList())
    val downloads: StateFlow<List<DownloadRecord>> = _downloads.asStateFlow()

    private val _history = MutableStateFlow<List<HistoryRecord>>(emptyList())
    val history: StateFlow<List<HistoryRecord>> = _history.asStateFlow()

    private val _notices = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val notices: SharedFlow<String> = _notices.asSharedFlow()

    private val stallWatch = StallWatch()
    private var lastSaveAt = 0L
    private var lastStatusAt = 0L
    private val _health = MutableStateFlow<Map<String, Health>>(emptyMap())
    /** Why each downloading torrent is not getting anywhere, where one is not. */
    val health: StateFlow<Map<String, Health>> = _health.asStateFlow()

    /** Told about every piece of a direct download, for the statistics. */
    var onDirectBytes: (Long) -> Unit = {}

    private var ticker: Job? = null
    @Volatile
    private var restored = false
    private var persistJob: Job? = null
    @Volatile
    private var appForeground = false

    private val directJobs = ConcurrentHashMap<String, Job>()
    private val seedJobs = ConcurrentHashMap<String, Job>()
    private var policyJob: Job? = null
    private var schedulerJob: Job? = null
    private val directClient = OkHttpClient.Builder()
        .dns(AppDns)
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    fun onAppForeground() {
        appForeground = true
        ensureService()
    }

    fun onAppBackground() {
        appForeground = false
    }

    fun start() {
        scope.launch {
            engine.events.collect { onEngineEvent(it) }
        }
        ensurePolicyMonitor()
        ensureScheduler()
        // The native session is opened lazily: restore() or the first add()
        // starts it only when something can transfer, so a history-only launch
        // does not pay libtorrent's native init and class-loading cost.
        scope.launch(Dispatchers.IO) { restore() }
    }

    private fun ensurePolicyMonitor() {
        if (policyJob?.isActive == true) return
        policyJob = scope.launch {
            while (isActive) {
                delay(15_000)
                enforcePolicy()
            }
        }
    }

    private fun ensureScheduler() {
        if (schedulerJob?.isActive == true) return
        schedulerJob = scope.launch {
            while (isActive) {
                delay(30_000)
                promote()
            }
        }
    }

    fun schedule(id: String, atMillis: Long?) {
        val record = _downloads.value.firstOrNull { it.id == id } ?: return
        if (record.status == DownloadStatus.SEEDING ||
            record.status == DownloadStatus.SELECTING ||
            record.status == DownloadStatus.FAILED
        ) {
            return
        }
        if (record.kind == DownloadKind.TORRENT) {
            if (record.status == DownloadStatus.DOWNLOADING) engine.pause(id)
        } else {
            directJobs.remove(id)?.cancel()
        }
        updateRecord(id) {
            it.copy(
                status = DownloadStatus.QUEUED,
                scheduledAt = atMillis,
                error = null,
                speed = 0,
            )
        }
        if (atMillis != null && atMillis > System.currentTimeMillis()) {
            BackgroundWork.schedule(context, id, atMillis)
        } else {
            BackgroundWork.cancel(context, id)
        }
        ensureScheduler()
        ensureService()
        schedulePersist()
        if (atMillis == null || atMillis <= System.currentTimeMillis()) promote()
        _notices.tryEmit(
            if (atMillis == null) str(R.string.starting, record.name) else str(R.string.scheduled, record.name),
        )
    }

    fun move(id: String, delta: Int) {
        if (delta == 0) return
        var changed = false
        _downloads.update { list ->
            val index = list.indexOfFirst { it.id == id }
            if (index < 0) return@update list
            val target = (index + delta).coerceIn(0, list.lastIndex)
            if (target == index) return@update list
            changed = true
            list.toMutableList().apply { add(target, removeAt(index)) }
        }
        if (changed) {
            schedulePersist()
            promote()
        }
    }

    fun stopSeeding(id: String) {
        val record = _downloads.value.firstOrNull { it.id == id } ?: return
        seedJobs.remove(id)?.cancel()
        engine.forget(id)
        engine.remove(id)
        _downloads.update { list -> list.filterNot { it.id == id } }
        ensureService()
        schedulePersist()
        _notices.tryEmit(str(R.string.stopped_seeding, record.name))
    }

    fun pauseAll() {
        // Queued items go first: pausing an active one frees a slot and would
        // otherwise start the next in line. Future-scheduled items are left.
        val now = System.currentTimeMillis()
        val queued = _downloads.value.filter {
            it.status == DownloadStatus.QUEUED && (it.scheduledAt ?: 0L) <= now
        }
        val active = _downloads.value.filter { it.status == DownloadStatus.DOWNLOADING }
        (queued + active).forEach { pause(it.id) }
    }

    fun resumeAll() {
        _downloads.value
            .filter { it.status == DownloadStatus.PAUSED }
            .forEach { resume(it.id) }
    }

    /** Background maintenance: restore state, apply retention, start due schedules. */
    suspend fun runBackgroundMaintenance() {
        restore()
        val days = settings.current.cleanupAfterDays
        if (days > 0) cleanupOldHistory(days)
        promote()
        if (_downloads.value.any { it.status == DownloadStatus.DOWNLOADING }) {
            DownloadService.startForeground(context)
        }
    }

    /** WorkManager entry point for a scheduled download whose time has arrived. */
    suspend fun activateScheduled(id: String) {
        restore()
        updateRecord(id) {
            it.copy(status = DownloadStatus.QUEUED, scheduledAt = null)
        }
        promote()
        if (_downloads.value.any { it.status == DownloadStatus.DOWNLOADING }) {
            DownloadService.startForeground(context)
        }
    }

    /** Why nothing may transfer right now, or null when it may. */
    private fun denyReason(): String? = TransferPolicy.denyReason(
        context = context,
        wifiOnly = settings.current.wifiOnly,
        chargingOnly = settings.current.chargingOnly,
        vpnOnly = settings.current.vpnOnly,
    )

    /** Pause or restart transfers to match the network and charging rules. */
    @Synchronized
    fun enforcePolicy() {
        // Changing and saving the queue before it is loaded would lose it.
        if (!restored) return
        val reason = denyReason()
        if (reason != null) {
            val affected = _downloads.value.filter { it.status == DownloadStatus.DOWNLOADING }
            affected.forEach { record ->
                if (record.kind == DownloadKind.TORRENT) {
                    engine.pause(record.id)
                } else {
                    directJobs[record.id]?.cancel()
                }
            }
            var changed = false
            _downloads.update { list ->
                changed = false
                list.map { record ->
                    // Anything about to run says why it is waiting.
                    val held = record.status == DownloadStatus.DOWNLOADING ||
                        (record.status == DownloadStatus.QUEUED && record.scheduledAt == null)
                    if (held && (record.status != DownloadStatus.QUEUED || record.error != reason)) {
                        changed = true
                        record.copy(status = DownloadStatus.QUEUED, error = reason, speed = 0)
                    } else {
                        record
                    }
                }
            }
            if (changed) {
                ensureService()
                schedulePersist()
            }
            if (affected.isNotEmpty()) _notices.tryEmit(TransferPolicy.display(reason))
            return
        }

        val waitingDirect = _downloads.value.filter {
            it.kind == DownloadKind.DEBRID &&
                it.status == DownloadStatus.QUEUED &&
                it.error?.startsWith("Waiting for") == true
        }
        waitingDirect.forEach { record ->
            updateRecord(record.id) { it.copy(status = DownloadStatus.DOWNLOADING, error = null) }
            startDirect(record, targetFor(record))
        }
        _downloads.update { list ->
            list.map { record ->
                if (record.status == DownloadStatus.QUEUED &&
                    record.error?.startsWith("Waiting for") == true
                ) {
                    record.copy(error = null)
                } else {
                    record
                }
            }
        }
        promote()
    }

    suspend fun restore() {
        val storedHistory = stateStore.loadHistory()
        _history.update { current ->
            (current + storedHistory).distinctBy { it.id }.take(HISTORY_MAX)
        }
        // A magnet handed in by the launch intent can arrive before this IO
        // restore lands. Merge instead of overwriting so it is never lost.
        val stored = stateStore.loadDownloads().distinctBy { it.id }
        val merged = (_downloads.value + stored).distinctBy { it.id }
        val max = settings.current.maxDownloads
        var active = 0
        val loaded = merged.map { record ->
            val normalized = record.copy(speed = 0, peers = 0, etaSeconds = null)
            val clearedSchedule = if (normalized.scheduledAt != null &&
                normalized.scheduledAt <= System.currentTimeMillis()
            ) {
                normalized.copy(scheduledAt = null)
            } else {
                normalized
            }
            when (clearedSchedule.status) {
                DownloadStatus.DOWNLOADING -> {
                    if (max <= 0 || active < max) {
                        active++
                        clearedSchedule
                    } else {
                        clearedSchedule.copy(status = DownloadStatus.QUEUED)
                    }
                }
                else -> clearedSchedule
            }
        }
        _downloads.value = loaded
        restored = true
        for (record in loaded.filter {
            it.status == DownloadStatus.DOWNLOADING ||
                it.status == DownloadStatus.SELECTING ||
                it.status == DownloadStatus.SEEDING
        }) {
            if (record.kind == DownloadKind.DEBRID) {
                startDirect(record, targetFor(record))
            } else {
                startEngine(record)
            }
            if (record.status == DownloadStatus.SEEDING) {
                startSeedLimitMonitor(record.id, record.totalBytes)
            }
        }
        ensureService()
        ensureTicker()
        schedulePersist()
    }

    fun addMagnet(input: String): Boolean {
        val parsed = parseInput(input) ?: return false
        add(parsed.infoHash, parsed.name, parsed.magnet, source = null)
        return true
    }

    /** Queue a magnet but withhold all files until the user chooses them. */
    fun addForSelection(input: String): Boolean {
        val parsed = parseInput(input) ?: return false
        add(
            id = parsed.infoHash,
            name = parsed.name,
            magnet = parsed.magnet,
            source = null,
            selecting = true,
        )
        return true
    }

    /**
     * Make sure a torrent is transferring so that it can be watched now, adding
     * it if needed. Unlike a plain download it does not wait for a free slot;
     * the network and charging rules still apply.
     */
    fun startForStreaming(
        id: String,
        name: String,
        magnet: String,
        source: String?,
        sizeBytes: Long,
    ) {
        val existing = _downloads.value.firstOrNull { it.id == id }
        if (existing == null) {
            // Already in the library: there is nothing to fetch.
            if (_history.value.any { it.id == id }) return
            // Marks left from an earlier copy must not count for this one.
            context.getSharedPreferences("torapp_resume", Context.MODE_PRIVATE)
                .edit().remove("watched:$id:pending").apply()
            add(
                id,
                name,
                magnet,
                source,
                sizeBytes,
                startNow = true,
                deleteAfterWatching = settings.current.deleteStreamed,
            )
            return
        }
        if (existing.status != DownloadStatus.PAUSED &&
            existing.status != DownloadStatus.QUEUED &&
            existing.status != DownloadStatus.FAILED
        ) {
            return
        }
        BackgroundWork.cancel(context, id)
        val updated = updateRecord(id) {
            it.copy(status = DownloadStatus.DOWNLOADING, scheduledAt = null, error = null)
        } ?: return
        startEngine(updated)
        ensureTicker()
        ensureService()
    }

    /** Apply the chosen file set and start transferring. */
    fun startSelected(id: String, selectedIndices: Set<Int>): Boolean {
        val record = _downloads.value.firstOrNull { it.id == id } ?: return false
        val detail = engine.details(id) ?: return false
        if (selectedIndices.isEmpty()) return false
        val priorities = detail.files.map { file ->
            if (file.index in selectedIndices) FilePriority.NORMAL else FilePriority.IGNORE
        }
        if (!engine.setFilePriorities(id, priorities)) return false
        engine.resume(id)
        updateRecord(id) {
            it.copy(
                status = DownloadStatus.DOWNLOADING,
                filePriorities = priorities.map { priority -> priority.ordinal },
                totalBytes = detail.files
                    .filter { file -> file.index in selectedIndices }
                    .sumOf { file -> file.size },
                error = null,
            )
        }
        ensureService()
        ensureTicker()
        schedulePersist()
        _notices.tryEmit(str(R.string.downloading_selected_file_s, selectedIndices.size))
        return true
    }

    /**
     * Read a .torrent content URI, persist it under files/state/torrents, and
     * queue it. The record keeps the file path so it resumes after a restart.
     */
    suspend fun importTorrent(uri: Uri, displayName: String? = null): Boolean =
        withContext(Dispatchers.IO) { readTorrentBytes(uri) }
            ?.let { importTorrentBytes(it, displayName) } != null

    /** Add the contents of a .torrent file; returns its id, or null if unreadable. */
    suspend fun importTorrentBytes(
        bytes: ByteArray,
        displayName: String? = null,
        forStreaming: Boolean = false,
    ): String? = withContext(Dispatchers.IO) {
        val temp = File(torrentDir, "incoming-${System.nanoTime()}.torrent")
        runCatching {
            temp.writeBytes(bytes)
            val info = TorrentInfo(temp)
            val id = info.infoHash().toHex()
            val stored = File(torrentDir, "$id.torrent")
            if (stored.exists()) {
                temp.delete()
            } else if (!temp.renameTo(stored)) {
                temp.copyTo(stored, overwrite = true)
                temp.delete()
            }
            val name = displayName
                ?.substringAfterLast('/')
                ?.removeSuffix(".torrent")
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?: info.name()
            add(
                id = id,
                name = name,
                magnet = "torrent:${stored.name}",
                source = null,
                torrentFile = stored.absolutePath,
                startNow = forStreaming,
                deleteAfterWatching = forStreaming && settings.current.deleteStreamed &&
                    _history.value.none { it.id == id },
            )
            // An item already waiting starts now when it is to be watched.
            if (forStreaming) startForStreaming(id, name, "torrent:${stored.name}", null, 0)
            id
        }.getOrElse {
            temp.delete()
            _notices.tryEmit(str(R.string.could_not_read_torrent_file))
            null
        }
    }

    /**
     * Start a direct HTTP download after a manual debrid resolution. The
     * record uses the same Downloads/Library surfaces as a torrent.
     */
    fun addDebridDownload(
        provider: DebridProvider,
        magnet: String,
        resolution: DebridResolution,
    ) {
        val id = "debrid-${provider.name.lowercase()}-${resolution.torrentId}-${resolution.file.id}"
        if (_downloads.value.any { it.id == id } || _history.value.any { it.id == id }) {
            _notices.tryEmit(str(R.string.already_added, resolution.file.name))
            return
        }
        val dir = settings.ensureDownloadDir()
        val target = uniqueFile(dir, resolution.file.name)
        val record = DownloadRecord(
            id = id,
            name = resolution.file.name,
            magnet = magnet,
            dir = dir.absolutePath,
            status = DownloadStatus.DOWNLOADING,
            totalBytes = resolution.file.bytes,
            filePaths = listOf(target.name),
            kind = DownloadKind.DEBRID,
            directUrl = resolution.directUrl,
            provider = provider.label(),
            debridProviderKey = provider.name,
            debridTorrentId = resolution.torrentId,
            debridFileId = resolution.file.id,
            debridFileName = resolution.file.name,
        )
        _downloads.update { it + record }
        startDirect(record, target)
        ensureService()
        schedulePersist()
        _notices.tryEmit(str(R.string.debrid_download, record.name))
    }

    fun add(
        id: String,
        name: String,
        magnet: String,
        source: String?,
        sizeBytes: Long = 0,
        torrentFile: String? = null,
        selecting: Boolean = false,
        startNow: Boolean = false,
        deleteAfterWatching: Boolean = false,
    ) {
        // Asking to download something that was being streamed keeps it.
        if (!startNow) keep(id)
        val existing = _downloads.value.firstOrNull { it.id == id }
        if (existing != null) {
            if (existing.status == DownloadStatus.FAILED) retry(id)
            else _notices.tryEmit(str(R.string.already_in_downloads))
            return
        }
        val dir = settings.ensureDownloadDir().absolutePath
        val max = settings.current.maxDownloads
        val start = selecting || startNow || max <= 0 || activeCount() < max
        val record = DownloadRecord(
            id = id,
            name = name,
            magnet = magnet,
            torrentFile = torrentFile,
            source = source,
            dir = dir,
            status = when {
                selecting -> DownloadStatus.SELECTING
                start -> DownloadStatus.DOWNLOADING
                else -> DownloadStatus.QUEUED
            },
            totalBytes = sizeBytes,
            addedAt = System.currentTimeMillis(),
            deleteAfterWatching = deleteAfterWatching,
        )
        _downloads.update { it + record }
        if (start) startEngine(record)
        schedulePersist()
        ensureService()
        ensureTicker()
        if (selecting) {
            _notices.tryEmit(str(R.string.fetching_metadata, name))
        } else {
            _notices.tryEmit(str(R.string.added, name))
        }
    }

    /** Stop an item from being removed once it has been watched. */
    fun keep(id: String) {
        val download = _downloads.value.firstOrNull { it.id == id && it.deleteAfterWatching }
        val finished = _history.value.firstOrNull { it.id == id && it.deleteAfterWatching }
        val name = download?.name ?: finished?.name ?: return
        if (download != null) updateRecord(id) { it.copy(deleteAfterWatching = false) }
        if (finished != null) {
            _history.update { list ->
                list.map { if (it.id == id) it.copy(deleteAfterWatching = false) else it }
            }
            scope.launch { stateStore.saveHistory(_history.value) }
        }
        _notices.tryEmit(str(R.string.will_be_kept, name))
    }

    fun pause(id: String) {
        val record = _downloads.value.firstOrNull { it.id == id } ?: return
        if (record.status != DownloadStatus.DOWNLOADING && record.status != DownloadStatus.QUEUED) return
        if (record.kind == DownloadKind.DEBRID) {
            directJobs[id]?.cancel()
            updateRecord(id) {
                it.copy(status = DownloadStatus.PAUSED, speed = 0, etaSeconds = null)
            }
            ensureService()
            return
        }
        if (record.status == DownloadStatus.DOWNLOADING) engine.pause(id)
        updateRecord(id) {
            it.copy(
                status = DownloadStatus.PAUSED,
                speed = 0,
                peers = 0,
                etaSeconds = null,
            )
        }
        promote()
    }

    fun resume(id: String) {
        val record = _downloads.value.firstOrNull { it.id == id } ?: return
        if (record.status != DownloadStatus.PAUSED) return
        if (record.kind == DownloadKind.DEBRID) {
            val updated = updateRecord(id) {
                it.copy(status = DownloadStatus.DOWNLOADING, error = null)
            }
            if (updated != null) startDirect(updated, targetFor(updated))
            ensureService()
            return
        }
        val max = settings.current.maxDownloads
        val start = max <= 0 || activeCount() < max
        val updated = updateRecord(id) {
            it.copy(status = if (start) DownloadStatus.DOWNLOADING else DownloadStatus.QUEUED, error = null)
        }
        if (start && updated != null) {
            startEngine(updated)
            ensureTicker()
        }
        ensureService()
    }

    /**
     * Remove a queue entry. [deleteFiles] null keeps the default: partial
     * direct downloads are deleted, torrent data stays on disk.
     */
    fun cancel(id: String, deleteFiles: Boolean? = null) {
        val record = _downloads.value.firstOrNull { it.id == id } ?: return
        if (record.status == DownloadStatus.SEEDING) {
            // A seeding row is also a library item; deleting its files removes both.
            if (deleteFiles == true) removeHistory(id, true) else stopSeeding(id)
            return
        }
        if (record.kind == DownloadKind.DEBRID) {
            directJobs[id]?.cancel()
            if (deleteFiles != false) runCatching { targetFor(record).delete() }
            _downloads.update { list -> list.filterNot { it.id == id } }
            schedulePersist()
            ensureService()
            return
        }
        if (_downloads.value.none { it.id == id }) return
        engine.forget(id)
        engine.remove(id)
        _downloads.update { list -> list.filterNot { it.id == id } }
        // Files shared with a finished copy in the library are left alone.
        if (deleteFiles == true && _history.value.none { it.id == id }) {
            scope.launch(Dispatchers.IO) {
                // Removal is asynchronous; let libtorrent close the files first.
                delay(1_500)
                deleteFileList(record.dir, record.filePaths)
            }
        }
        schedulePersist()
        promote()
    }

    /** Delete torrent files inside [dir], then any folders that leaves empty. */
    private fun deleteFileList(dir: String, paths: List<String>) {
        val root = runCatching { File(dir).canonicalFile }.getOrNull() ?: return
        paths.forEach { path ->
            val file = runCatching { File(root, path).canonicalFile }.getOrNull()
                ?: return@forEach
            if (!file.path.startsWith(root.path + File.separator)) return@forEach
            file.delete()
            var parent = file.parentFile
            while (parent != null && parent != root && parent.delete()) {
                parent = parent.parentFile
            }
        }
    }

    fun retry(id: String) {
        val record = _downloads.value.firstOrNull { it.id == id } ?: return
        if (record.status != DownloadStatus.FAILED) return
        if (record.kind == DownloadKind.DEBRID) {
            val resolver = debrid
            val provider = resolver?.providerByName(record.debridProviderKey ?: record.provider)
            if (resolver != null && provider != null && record.magnet.isNotBlank()) {
                updateRecord(id) {
                    it.copy(status = DownloadStatus.DOWNLOADING, error = null, speed = 0, etaSeconds = null)
                }
                _notices.tryEmit(str(R.string.refreshing_debrid_link))
                ensureService()
                scope.launch(Dispatchers.IO) {
                    val resolution = runCatching {
                        resolver.resolveMatching(
                            provider = provider,
                            magnet = record.magnet,
                            fileId = record.debridFileId,
                            fileName = record.debridFileName ?: record.name,
                        )
                    }.getOrNull()
                    if (resolution == null) {
                        updateRecord(id) {
                            it.copy(
                                status = DownloadStatus.FAILED,
                                error = str(R.string.could_not_refresh_the_debrid_link),
                                speed = 0,
                            )
                        }
                        ensureService()
                        return@launch
                    }
                    val target = targetFor(record)
                    val updated = updateRecord(id) {
                        it.copy(
                            directUrl = resolution.directUrl,
                            totalBytes = resolution.file.bytes,
                            filePaths = listOf(target.name),
                            status = DownloadStatus.DOWNLOADING,
                            error = null,
                            debridTorrentId = resolution.torrentId,
                            debridFileId = resolution.file.id,
                            debridFileName = resolution.file.name,
                        )
                    }
                    if (updated != null) startDirect(updated, target)
                    ensureService()
                }
                return
            }
            val updated = updateRecord(id) {
                it.copy(status = DownloadStatus.DOWNLOADING, error = null, speed = 0, etaSeconds = null)
            }
            if (updated != null) startDirect(updated, targetFor(updated))
            ensureService()
            return
        }
        val max = settings.current.maxDownloads
        val start = max <= 0 || activeCount() < max
        val updated = updateRecord(id) {
            it.copy(
                status = if (start) DownloadStatus.DOWNLOADING else DownloadStatus.QUEUED,
                error = null,
                speed = 0,
                peers = 0,
                etaSeconds = null,
            )
        }
        if (start && updated != null) {
            startEngine(updated)
            ensureTicker()
        }
        ensureService()
    }

    fun removeHistory(id: String, deleteFiles: Boolean) {
        val record = _history.value.firstOrNull { it.id == id } ?: return
        val released = releaseFinished(id)
        _history.update { list -> list.filterNot { it.id == id } }
        scope.launch { stateStore.saveHistory(_history.value) }
        // A re-download of the same item is still using these files.
        if (deleteFiles && released) {
            if (record.provider != null) {
                record.filePaths.forEach { path ->
                    runCatching { File(record.dir, path).delete() }
                }
            } else {
                scope.launch(Dispatchers.IO) { deleteData(record.dir, record.name) }
            }
        }
    }

    fun clearHistory(deleteFiles: Boolean) {
        val records = _history.value
        val released = records.filter { releaseFinished(it.id) }
        _history.value = emptyList()
        scope.launch { stateStore.saveHistory(emptyList()) }
        if (deleteFiles) {
            scope.launch(Dispatchers.IO) {
                released.forEach { deleteData(it.dir, it.name) }
            }
        }
    }

    /**
     * Stop seeding a library item and drop its Seeding row. Returns false when
     * the same id is downloading again, which must be left alone.
     */
    private fun releaseFinished(id: String): Boolean {
        if (_downloads.value.any { it.id == id && it.status != DownloadStatus.SEEDING }) {
            return false
        }
        seedJobs.remove(id)?.cancel()
        engine.forget(id)
        engine.remove(id)
        _downloads.update { list -> list.filterNot { it.id == id } }
        schedulePersist()
        return true
    }

    /** Downloads already compared with the free space, so each is mentioned once. */
    private val spaceChecked = Collections.synchronizedSet(HashSet<String>())

    private fun freeBytes(dir: File): Long? =
        runCatching { StatFs(dir.absolutePath).availableBytes }.getOrNull()

    /**
     * Whether starting something of [sizeBytes] would not fit beside what is
     * still to come for the other downloads. Null when it fits or is unknown.
     */
    fun spaceWarning(id: String, sizeBytes: Long): SpaceWarning? {
        // Already queued or finished: nothing new will be written for it.
        if (_downloads.value.any { it.id == id } || _history.value.any { it.id == id }) {
            return null
        }
        val free = freeBytes(settings.ensureDownloadDir()) ?: return null
        val coming = _downloads.value
            .filter { it.status != DownloadStatus.SEEDING }
            .sumOf { (it.totalBytes - it.downloadedBytes).coerceAtLeast(0) }
        val available = (free - coming).coerceAtLeast(0)
        if (spaceShortfall(sizeBytes, available) <= 0) return null
        return SpaceWarning(sizeBytes, available)
    }

    /** The person has been warned about this one and goes ahead. */
    fun acceptSpaceWarning(id: String) {
        spaceChecked.add(id)
    }

    private fun checkSpace(record: DownloadRecord, total: Long, remaining: Long) {
        if (total <= 0 || !spaceChecked.add(record.id)) return
        val free = freeBytes(File(record.dir)) ?: return
        if (spaceShortfall(remaining, free) <= 0) return
        _notices.tryEmit(
            str(
                R.string.low_space_notice,
                record.name,
                formatBytes(remaining),
                formatBytes(free),
            ),
        )
    }

    suspend fun storageUsage(): StorageUsage = withContext(Dispatchers.IO) {
        val dir = File(settings.current.downloadDir)
        val used = if (dir.exists()) {
            dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        } else {
            0L
        }
        val free = runCatching {
            StatFs(dir.absolutePath).availableBytes
        }.getOrElse {
            runCatching { StatFs(context.filesDir.absolutePath).availableBytes }.getOrDefault(0L)
        }
        StorageUsage(usedBytes = used, freeBytes = free)
    }

    /** Delete history and files older than [days]; returns the number removed. */
    suspend fun cleanupOldHistory(days: Int): Int = withContext(Dispatchers.IO) {
        if (days <= 0) return@withContext 0
        val cutoff = System.currentTimeMillis() - days * 86_400_000L
        val old = _history.value.filter { it.completedAt < cutoff }
        if (old.isEmpty()) return@withContext 0
        old.forEach { record ->
            if (releaseFinished(record.id)) deleteData(record.dir, record.name)
        }
        _history.update { current -> current.filterNot { it in old } }
        stateStore.saveHistory(_history.value)
        old.size
    }

    /** Restore a backup without starting transfers or seeding. */
    fun replaceFromBackup(
        downloads: List<DownloadRecord>,
        history: List<HistoryRecord>,
    ) {
        directJobs.values.forEach { it.cancel() }
        directJobs.clear()
        seedJobs.values.forEach { it.cancel() }
        seedJobs.clear()
        engine.stop()
        _downloads.value = downloads.map {
            it.copy(
                status = DownloadStatus.PAUSED,
                scheduledAt = null,
                speed = 0,
                peers = 0,
                etaSeconds = null,
            )
        }
        _history.value = history
        scope.launch {
            stateStore.saveDownloads(_downloads.value)
            stateStore.saveHistory(_history.value)
        }
        ensureService()
    }

    fun shutdown() {
        directJobs.values.forEach { it.cancel() }
        persistJob?.cancel()
        persistNow()
        engine.stop()
        scope.cancel()
    }

    /**
     * Resolve one playable file for the local HTTP server. Completed history
     * items are assumed complete (libtorrent verified them); active downloads
     * report a contiguous available prefix from the piece bitfield.
     */
    /**
     * Resolve one playable file for the local stream server. [mediaKey] comes
     * from [mediaChoices]; [DEFAULT_MEDIA] picks the largest file.
     */
    fun streamEntry(id: String, mediaKey: Int = DEFAULT_MEDIA): StreamEntry? {
        val download = _downloads.value.firstOrNull { it.id == id }
        val history = _history.value.firstOrNull { it.id == id }
        val dir = download?.dir ?: history?.dir ?: return null
        if (download != null && awaitsFileList(download)) return null
        val media = mediaPaths(
            id = id,
            dir = dir,
            paths = download?.filePaths ?: history?.filePaths.orEmpty(),
            displayName = history?.name ?: download?.name.orEmpty(),
        )
        val selected = if (mediaKey == DEFAULT_MEDIA) {
            media.maxByOrNull { it.size }
        } else {
            media.firstOrNull { it.key == mediaKey }
        } ?: return null
        val file = File(dir, selected.path)
        if (!file.isFile) return null
        // An item being downloaded again is in history but not complete.
        val complete = download == null || download.status == DownloadStatus.SEEDING
        val availability = if (complete) null else engine.fileAvailability(id, selected.torrentIndex)
        val size = when {
            complete -> file.length().takeIf { it > 0 } ?: selected.size
            availability != null && availability.totalBytes > 0 -> availability.totalBytes
            else -> selected.size
        }
        if (size <= 0) return null
        val available = if (complete) {
            size
        } else {
            (availability?.availableBytes ?: 0L).coerceIn(0, size)
        }
        return StreamEntry(
            id = id,
            mediaIndex = selected.key,
            torrentFileIndex = selected.torrentIndex,
            file = file,
            name = file.name,
            mime = mediaMime(file.name),
            size = size,
            available = available,
            complete = complete,
        )
    }

    /** The playable files of a queued or finished item, in episode order. */
    fun mediaChoices(id: String): List<MediaChoice> {
        val download = _downloads.value.firstOrNull { it.id == id }
        val history = _history.value.firstOrNull { it.id == id }
        val dir = download?.dir ?: history?.dir ?: return emptyList()
        if (download != null && awaitsFileList(download)) return emptyList()
        return mediaPaths(
            id = id,
            dir = dir,
            paths = download?.filePaths ?: history?.filePaths.orEmpty(),
            displayName = history?.name ?: download?.name.orEmpty(),
        )
            .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.path })
            .map { MediaChoice(it.key, File(dir, it.path).absolutePath, it.size) }
    }

    /** Fetch the start and end of a file first, so that playback can begin sooner. */
    fun warmUpStream(id: String, torrentFileIndex: Int) {
        if (torrentFileIndex < 0) return
        if (_downloads.value.any { it.id == id }) {
            engine.warmUp(id, torrentFileIndex)
        }
    }

    fun prioritizeStream(id: String, torrentFileIndex: Int, byteOffset: Long) {
        if (torrentFileIndex < 0) return
        if (_downloads.value.any { it.id == id }) {
            engine.prioritizeStream(id, torrentFileIndex, byteOffset)
        }
    }

    /**
     * Whether every byte of this file range is on disk, or null if the item is
     * gone. Cheap enough to poll from the stream server.
     */
    fun rangeAvailable(id: String, torrentFileIndex: Int, start: Long, end: Long): Boolean? {
        val download = _downloads.value.firstOrNull { it.id == id }
            ?: return if (_history.value.any { it.id == id }) true else null
        if (download.status == DownloadStatus.SEEDING) return true
        if (torrentFileIndex < 0) return false
        return engine.isRangeAvailable(id, torrentFileIndex, start, end) ?: false
    }

    /** Snapshot for the details screen; falls back to queue/history when no handle is attached. */
    suspend fun torrentDetails(id: String): TorrentDetail? = withContext(Dispatchers.IO) {
        engine.details(id) ?: fallbackDetails(id)
    }

    suspend fun setFilePriorities(id: String, priorities: List<FilePriority>): Boolean =
        withContext(Dispatchers.IO) {
            if (priorities.isEmpty()) return@withContext false
            val ok = engine.setFilePriorities(id, priorities)
            if (ok) {
                updateRecord(id) { it.copy(filePriorities = priorities.map { p -> p.ordinal }) }
            }
            ok
        }

    suspend fun replaceTrackers(id: String, urls: List<String>): Boolean =
        withContext(Dispatchers.IO) {
            val clean = urls.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
            val ok = engine.replaceTrackers(id, clean)
            if (ok) updateRecord(id) { it.copy(trackers = clean) }
            ok
        }

    /**
     * Try a downloading torrent again from the start: take it out of the engine
     * and put it back, which asks for peers afresh. Files stay where they are.
     */
    fun reconnect(id: String) {
        val record = _downloads.value.firstOrNull { it.id == id } ?: return
        if (record.status != DownloadStatus.DOWNLOADING || record.kind != DownloadKind.TORRENT) {
            return
        }
        stallWatch.forget(id)
        _health.update { it - id }
        EngineLog.add("${EngineLog.tag(id)} retry by user")
        scope.launch(Dispatchers.IO) {
            engine.remove(id)
            // Removal takes a moment, and adding before it ends does nothing.
            delay(RECONNECT_PAUSE_MS)
            val current = _downloads.value.firstOrNull { it.id == id }
            if (current?.status == DownloadStatus.DOWNLOADING) {
                startEngine(current)
                ensureTicker()
            }
        }
    }

    suspend fun reannounce(id: String) = withContext(Dispatchers.IO) {
        engine.reannounce(id)
    }

    suspend fun recheck(id: String) = withContext(Dispatchers.IO) {
        engine.recheck(id)
    }

    private fun fallbackDetails(id: String): TorrentDetail? {
        val download = _downloads.value.firstOrNull { it.id == id }
        val history = _history.value.firstOrNull { it.id == id }
        val name = download?.name ?: history?.name ?: return null
        val dir = download?.dir ?: history?.dir ?: ""
        val paths = download?.filePaths ?: history?.filePaths ?: emptyList()
        val files = paths.mapIndexed { index, path ->
            val file = File(path)
            val size = file.length()
            TorrentFileEntry(
                index = index,
                name = file.name,
                path = path,
                size = size,
                downloaded = if (history != null) size else 0,
                priority = FilePriority.NORMAL,
            )
        }
        val total = download?.totalBytes?.takeIf { it > 0 }
            ?: history?.sizeBytes?.takeIf { it > 0 }
            ?: files.sumOf { it.size }
        val downloaded = if (history != null) total else download?.downloadedBytes ?: 0
        return TorrentDetail(
            id = id,
            name = name,
            infoHash = id,
            savePath = dir,
            totalBytes = total,
            downloadedBytes = downloaded,
            uploadedBytes = 0,
            progress = if (total > 0) {
                (downloaded.toFloat() / total).coerceIn(0f, 1f)
            } else if (history != null) {
                1f
            } else {
                0f
            },
            downloadSpeed = download?.speed ?: 0,
            uploadSpeed = 0,
            etaSeconds = download?.etaSeconds,
            seeders = 0,
            leechers = 0,
            connectedSeeders = 0,
            connectedLeechers = download?.peers ?: 0,
            shareRatio = 0f,
            availability = 0f,
            piecesDone = 0,
            piecesTotal = 0,
            pieceLength = 0,
            state = history?.let { "FINISHED" } ?: download?.status?.name ?: "UNKNOWN",
            files = files,
            trackers = download?.trackers.orEmpty().map {
                TorrentTracker(it, TrackerState.NOT_CONTACTED)
            },
            peers = emptyList(),
            canModify = download != null,
        )
    }

    private data class MediaPath(
        val key: Int,
        val torrentIndex: Int,
        val path: String,
        val size: Long,
    )

    // Searching the folder instead would find other downloads' videos.
    private fun awaitsFileList(record: DownloadRecord): Boolean =
        record.filePaths.isEmpty() && record.status != DownloadStatus.SEEDING

    private fun mediaPaths(
        id: String,
        dir: String,
        paths: List<String>,
        displayName: String,
    ): List<MediaPath> {
        val root = File(dir)
        val fromPaths = paths.mapIndexedNotNull { index, path ->
            if (!isMediaFile(path)) return@mapIndexedNotNull null
            // A partly downloaded file is shorter than its real size on disk.
            val size = engine.fileAvailability(id, index)?.totalBytes
                ?: File(root, path).length()
            MediaPath(index, index, path, size)
        }
        if (fromPaths.isNotEmpty()) return fromPaths

        val base = File(root, displayName)
        val scanRoot = if (base.isDirectory) base else root
        return scanRoot.walkTopDown()
            .maxDepth(3)
            .filter { it.isFile && isMediaFile(it.name) }
            .map { it.relativeTo(root).path to it.length() }
            .toList()
            .sortedBy { it.first }
            .mapIndexed { index, (path, size) -> MediaPath(SCANNED_KEYS + index, -1, path, size) }
    }

    /** Flush queue and history off the main thread, e.g. when the app backgrounds. */
    fun persistNow() {
        engine.saveResumeData()
        val downloads = _downloads.value
        val history = _history.value
        scope.launch(Dispatchers.IO) {
            stateStore.saveDownloads(downloads)
            stateStore.saveHistory(history)
        }
    }

    private fun activeCount(): Int = _downloads.value.count {
        it.status == DownloadStatus.DOWNLOADING && it.kind == DownloadKind.TORRENT
    }

    private fun startEngine(record: DownloadRecord) {
        val denied = denyReason()
        // Without a VPN the engine itself blocks all traffic, so a torrent that
        // is seeding or awaiting a file choice can be attached as it is.
        val heldByEngine = denied == TransferPolicy.WAITING_VPN &&
            record.status != DownloadStatus.DOWNLOADING
        if (denied != null && !heldByEngine) {
            updateRecord(record.id) {
                it.copy(status = DownloadStatus.QUEUED, error = denied, speed = 0)
            }
            ensureService()
            return
        }
        runCatching {
            val extra = (settings.current.trackers + record.trackers).distinct()
            if (record.torrentFile != null) {
                engine.addTorrent(
                    record.id,
                    File(record.torrentFile),
                    record.dir,
                    settings.current.sequentialDownload,
                )
                if (extra.isNotEmpty()) engine.replaceTrackers(record.id, extra)
            } else {
                engine.add(
                    record.id,
                    withExtraTrackers(record.magnet, extra),
                    record.dir,
                    settings.current.sequentialDownload,
                )
                if (record.trackers.isNotEmpty()) {
                    engine.replaceTrackers(record.id, record.trackers)
                }
            }
            if (record.downloadLimitKbps > 0 || record.uploadLimitKbps > 0) {
                engine.setTorrentRateLimits(
                    record.id,
                    record.downloadLimitKbps * 1024,
                    record.uploadLimitKbps * 1024,
                )
            }
            engine.resume(record.id)
        }.onFailure { error ->
            updateRecord(record.id) {
                it.copy(
                    status = DownloadStatus.FAILED,
                    error = error.message ?: error.javaClass.simpleName,
                    speed = 0,
                    peers = 0,
                )
            }
        }
        ensureService()
    }

    fun setTorrentLimits(id: String, downloadKbps: Int, uploadKbps: Int) {
        val record = _downloads.value.firstOrNull { it.id == id } ?: return
        val down = downloadKbps.coerceIn(0, 1_000_000)
        val up = uploadKbps.coerceIn(0, 1_000_000)
        engine.setTorrentRateLimits(id, down * 1024, up * 1024)
        updateRecord(id) {
            it.copy(downloadLimitKbps = down, uploadLimitKbps = up)
        }
        schedulePersist()
    }

    private fun startSeedLimitMonitor(id: String, sizeBytes: Long) {
        val ratioLimit = settings.current.seedRatioLimit
        val minutesLimit = settings.current.seedTimeLimitMinutes
        if (ratioLimit <= 0f && minutesLimit <= 0) return
        seedJobs[id]?.cancel()
        val startedAt = System.currentTimeMillis()
        seedJobs[id] = scope.launch {
            while (isActive) {
                delay(15_000)
                val detail = engine.details(id) ?: break
                val ratio = if (sizeBytes > 0) {
                    detail.uploadedBytes.toDouble() / sizeBytes
                } else {
                    0.0
                }
                val minutes = (System.currentTimeMillis() - startedAt) / 60_000
                val ratioReached = settings.current.seedRatioLimit > 0f &&
                    ratio >= settings.current.seedRatioLimit
                val timeReached = settings.current.seedTimeLimitMinutes > 0 &&
                    minutes >= settings.current.seedTimeLimitMinutes
                if (ratioReached || timeReached) {
                    _notices.tryEmit(str(R.string.seeding_limit_reached, detail.name))
                    stopSeeding(id)
                    break
                }
            }
        }
    }

    suspend fun exportToFolder(id: String): Boolean = withContext(Dispatchers.IO) {
        val record = _history.value.firstOrNull { it.id == id } ?: return@withContext false
        val tree = settings.current.exportTreeUri.takeIf { it.isNotBlank() }
            ?: return@withContext false
        val root = DocumentFile.fromTreeUri(context, Uri.parse(tree))
            ?: return@withContext false
        val files = exportableFiles(record)
        if (files.isEmpty()) return@withContext false
        val folder = root.findFile(safeFolderName(record.name))?.takeIf { it.isDirectory }
            ?: root.createDirectory(safeFolderName(record.name))
            ?: return@withContext false
        files.forEach { file ->
            val document = folder.findFile(file.name)
                ?: folder.createFile(mimeOf(file.name), file.name)
                ?: return@withContext false
            val output = context.contentResolver.openOutputStream(document.uri)
                ?: return@withContext false
            output.use { target -> file.inputStream().use { source -> source.copyTo(target) } }
        }
        true
    }

    suspend fun exportToDownloads(id: String): Boolean = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return@withContext false
        val record = _history.value.firstOrNull { it.id == id } ?: return@withContext false
        val files = exportableFiles(record)
        if (files.isEmpty()) return@withContext false
        exportToDownloadsQ(files)
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun exportToDownloadsQ(files: List<File>): Boolean {
        files.forEach { file ->
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, file.name)
                put(MediaStore.MediaColumns.MIME_TYPE, mimeOf(file.name))
                put(
                    MediaStore.MediaColumns.RELATIVE_PATH,
                    Environment.DIRECTORY_DOWNLOADS + "/TorPlayer",
                )
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = context.contentResolver.insert(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                values,
            ) ?: return false
            try {
                val output = context.contentResolver.openOutputStream(uri)
                    ?: error("Could not open MediaStore destination")
                output.use { target ->
                    file.inputStream().use { source -> source.copyTo(target) }
                }
                values.clear()
                values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                context.contentResolver.update(uri, values, null, null)
            } catch (_: Exception) {
                context.contentResolver.delete(uri, null, null)
                return false
            }
        }
        return true
    }

    private fun exportableFiles(record: HistoryRecord): List<File> {
        val media = resolveMediaFiles(record)
        if (media.isNotEmpty()) return media
        val root = File(record.dir)
        return record.filePaths
            .map { File(root, it) }
            .filter { it.isFile }
    }

    private fun safeFolderName(name: String): String = name
        .replace(Regex("[\\\\/:*?\"<>|]"), "_")
        .take(80)
        .ifBlank { "TorPlayer" }

    private fun mimeOf(name: String): String {
        val extension = name.substringAfterLast('.', "").lowercase()
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension)
            ?: "application/octet-stream"
    }

    private fun readTorrentBytes(uri: Uri): ByteArray? {
        val input = context.contentResolver.openInputStream(uri) ?: return null
        return input.use { stream ->
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(64 * 1024)
            var total = 0
            while (true) {
                val read = stream.read(buffer)
                if (read < 0) break
                total += read
                if (total > 20 * 1024 * 1024) return null
                output.write(buffer, 0, read)
            }
            output.toByteArray()
        }
    }

    private fun startDirect(record: DownloadRecord, target: File) {
        if (directJobs[record.id]?.isActive == true) return
        val denied = denyReason()
        if (denied != null) {
            updateRecord(record.id) {
                it.copy(status = DownloadStatus.QUEUED, error = denied, speed = 0)
            }
            ensureService()
            return
        }
        if (record.directUrl.isBlank()) {
            updateRecord(record.id) {
                it.copy(status = DownloadStatus.FAILED, error = str(R.string.the_debrid_link_is_empty))
            }
            return
        }
        val job = scope.launch(Dispatchers.IO) { runDirect(record, target) }
        directJobs[record.id] = job
        job.invokeOnCompletion { directJobs.remove(record.id) }
    }

    private suspend fun runDirect(record: DownloadRecord, target: File) {
        try {
            val existing = if (target.isFile) target.length() else 0L
            val request = Request.Builder()
                .url(record.directUrl)
                .apply { if (existing > 0) header("Range", "bytes=$existing-") }
                .build()
            val client = if (settings.current.vpnOnly) {
                // Tied to the VPN, so a drop cannot move it to another network.
                val vpn = vpnNetwork(context) ?: throw IOException(TransferPolicy.WAITING_VPN)
                val onVpn = directClient.newBuilder()
                    .socketFactory(vpn.socketFactory)
                    .dns(
                        object : Dns {
                            override fun lookup(hostname: String) =
                                vpn.getAllByName(hostname).toList()
                        },
                    )
                    .build()
                // A chosen DNS service is asked through the VPN as well.
                AppDns.through(onVpn)?.let { onVpn.newBuilder().dns(it).build() } ?: onVpn
            } else {
                directClient
            }
            val call = client.newCall(request)
            currentCoroutineContext()[Job]?.invokeOnCompletion { call.cancel() }
            call.execute().use { response ->
                if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
                val body = response.body ?: throw IOException(str(R.string.empty_response))
                val append = existing > 0 && response.code == 206
                if (existing > 0 && !append) target.delete()
                val startBytes = if (append) existing else 0L
                val contentLength = body.contentLength()
                val total = when {
                    contentLength > 0 -> startBytes + contentLength
                    record.totalBytes > 0 -> record.totalBytes
                    else -> 0L
                }
                var done = startBytes
                val started = System.currentTimeMillis()
                var last = started
                FileOutputStream(target, append).use { out ->
                    body.byteStream().use { input ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val read = input.read(buffer)
                            if (read < 0) break
                            out.write(buffer, 0, read)
                            done += read
                            onDirectBytes(read.toLong())
                            val now = System.currentTimeMillis()
                            if (now - last >= 500) {
                                val speed = if (now > started) {
                                    (done - startBytes) * 1000 / (now - started)
                                } else {
                                    0
                                }
                                updateDirectProgress(record.id, done, total, speed)
                                last = now
                            }
                        }
                    }
                }
                if (total > 0 && done < total) {
                    throw IOException(str(R.string.download_ended_early_of_bytes, done, total))
                }
            }
            completeDirect(record, target)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val denied = denyReason()
            if (currentCoroutineContext().isActive && denied != null) {
                // The network went away; carry on when it is allowed again.
                updateRecord(record.id) {
                    it.copy(
                        status = DownloadStatus.QUEUED,
                        error = denied,
                        speed = 0,
                        etaSeconds = null,
                    )
                }
            } else if (currentCoroutineContext().isActive) {
                updateRecord(record.id) {
                    it.copy(
                        status = DownloadStatus.FAILED,
                        error = e.message ?: str(R.string.download_failed),
                        speed = 0,
                        etaSeconds = null,
                    )
                }
                _notices.tryEmit(str(R.string.debrid_download_failed, e.message ?: "unknown error"))
            }
        } finally {
            directJobs.remove(record.id)
        }
    }

    private fun updateDirectProgress(id: String, done: Long, total: Long, speed: Long) {
        _downloads.update { list ->
            list.map { record ->
                if (record.id != id) return@map record
                val effectiveTotal = if (total > 0) total else record.totalBytes
                val progress = if (effectiveTotal > 0) {
                    ((done.toDouble() / effectiveTotal) * 100).toInt().coerceIn(0, 100)
                } else {
                    record.progress
                }
                val eta = if (speed > 0 && effectiveTotal > done) {
                    (effectiveTotal - done) / speed
                } else {
                    null
                }
                record.copy(
                    downloadedBytes = done,
                    totalBytes = effectiveTotal,
                    progress = progress,
                    speed = speed,
                    etaSeconds = eta,
                )
            }
        }
        schedulePersist()
    }

    private fun completeDirect(record: DownloadRecord, target: File) {
        val size = target.length().takeIf { it > 0 } ?: record.totalBytes
        val history = HistoryRecord(
            id = record.id,
            name = record.name,
            magnet = record.magnet,
            source = record.source,
            dir = record.dir,
            sizeBytes = size,
            completedAt = System.currentTimeMillis(),
            filePaths = listOf(target.name),
            provider = record.provider,
        )
        _history.update { current ->
            (listOf(history) + current.filterNot { it.id == history.id }).take(HISTORY_MAX)
        }
        _downloads.update { list -> list.filterNot { it.id == record.id } }
        scope.launch { stateStore.saveHistory(_history.value) }
        schedulePersist()
        _notices.tryEmit(str(R.string.downloaded, record.name))
        NotificationHelper.notifyComplete(context, record.name, record.id)
        promote()
        ensureService()
    }

    private fun targetFor(record: DownloadRecord): File =
        record.filePaths.firstOrNull()?.let { File(record.dir, it) }
            ?: File(record.dir, record.name)

    private fun uniqueFile(dir: File, rawName: String): File {
        val safe = rawName.substringAfterLast('/')
            .replace(Regex("[\\\\/:*?\"<>|]"), "_")
            .trim()
            .ifBlank { "debrid-file" }
        var candidate = File(dir, safe)
        if (!candidate.exists()) return candidate
        val stem = safe.substringBeforeLast('.', safe)
        val ext = safe.substringAfterLast('.', "")
        var index = 1
        while (candidate.exists()) {
            candidate = File(
                dir,
                if (ext.isBlank()) "$stem ($index)" else "$stem ($index).$ext",
            )
            index++
        }
        return candidate
    }

    private fun promote() {
        if (denyReason() != null) return
        val max = settings.current.maxDownloads
        val cap = if (max <= 0) Int.MAX_VALUE else max
        val now = System.currentTimeMillis()
        val toStart = LinkedHashSet<String>()
        _downloads.update { current ->
            toStart.clear()
            var active = current.count {
                it.status == DownloadStatus.DOWNLOADING && it.kind == DownloadKind.TORRENT
            }
            current.map { record ->
                val due = record.scheduledAt == null || record.scheduledAt <= now
                if (record.status == DownloadStatus.QUEUED && due && active < cap) {
                    active++
                    toStart.add(record.id)
                    record.copy(status = DownloadStatus.DOWNLOADING, scheduledAt = null)
                } else {
                    record
                }
            }
        }
        val byId = _downloads.value.associateBy { it.id }
        toStart.forEach { id -> byId[id]?.let(::startEngine) }

        _downloads.value
            .filter {
                it.kind == DownloadKind.DEBRID &&
                    it.status == DownloadStatus.QUEUED &&
                    (it.scheduledAt == null || it.scheduledAt <= now)
            }
            .forEach { record ->
                val updated = updateRecord(record.id) {
                    it.copy(
                        status = DownloadStatus.DOWNLOADING,
                        scheduledAt = null,
                        error = null,
                        speed = 0,
                    )
                }
                if (updated != null) startDirect(updated, targetFor(updated))
            }

        ensureService()
        schedulePersist()
        ensureTicker()
    }

    /** Keep a foreground service alive whenever something can transfer. */
    private fun ensureService() {
        // Android 12+ forbids starting a foreground service from the
        // background. Restore and completion callbacks run off the UI thread,
        // so only start it while an Activity is visible; onAppForeground()
        // retries once the user is back.
        if (!appForeground) return
        if (_downloads.value.any {
                it.status == DownloadStatus.DOWNLOADING ||
                    (it.status == DownloadStatus.QUEUED &&
                        (it.scheduledAt == null || it.scheduledAt <= System.currentTimeMillis()))
            }
        ) {
            runCatching { DownloadService.start(context) }
        }
    }

    private fun updateRecord(
        id: String,
        transform: (DownloadRecord) -> DownloadRecord,
    ): DownloadRecord? {
        var result: DownloadRecord? = null
        _downloads.update { list ->
            list.map { record ->
                if (record.id == id) transform(record).also { result = it } else record
            }
        }
        schedulePersist()
        return result
    }

    // A finish can come from the library and from the ticker at the same time.
    @Synchronized
    private fun onEngineEvent(event: TorrentEvent) {
        when (event) {
            is TorrentEvent.Metadata -> {
                val updated = updateRecord(event.id) {
                    it.copy(
                        name = event.name.ifBlank { it.name },
                        totalBytes = if (event.totalBytes > 0) event.totalBytes else it.totalBytes,
                        filePaths = event.filePaths,
                    )
                }
                if (updated != null && updated.status != DownloadStatus.SELECTING) {
                    event.filePaths.indices
                        .filter { isMediaFile(event.filePaths[it]) }
                        .maxByOrNull { engine.fileAvailability(event.id, it)?.totalBytes ?: 0L }
                        ?.let { engine.warmUp(event.id, it) }
                }
                if (updated?.status == DownloadStatus.SELECTING) {
                    val ignored = List(event.filePaths.size) { FilePriority.IGNORE }
                    engine.setFilePriorities(event.id, ignored)
                    engine.pause(event.id)
                } else {
                    val stored = updated?.filePriorities.orEmpty()
                    if (stored.isNotEmpty()) {
                        val priorities = stored.mapNotNull { FilePriority.entries.getOrNull(it) }
                        if (priorities.size == stored.size) {
                            engine.setFilePriorities(event.id, priorities)
                        }
                    }
                }
            }
            is TorrentEvent.Done -> {
                val record = _downloads.value.firstOrNull { it.id == event.id } ?: return
                // Already dealt with.
                if (record.status == DownloadStatus.SEEDING) return
                val paths = event.filePaths.ifEmpty { engine.filePaths(event.id) }
                val history = HistoryRecord(
                    id = record.id,
                    name = record.name,
                    magnet = record.magnet,
                    source = record.source,
                    dir = record.dir,
                    sizeBytes = record.totalBytes,
                    completedAt = System.currentTimeMillis(),
                    filePaths = paths,
                    provider = record.provider,
                    deleteAfterWatching = record.deleteAfterWatching,
                )
                _history.update { current ->
                    (listOf(history) + current.filterNot { it.id == history.id }).take(HISTORY_MAX)
                }
                if (settings.current.keepSeeding) {
                    updateRecord(event.id) {
                        it.copy(
                            status = DownloadStatus.SEEDING,
                            progress = 100,
                            downloadedBytes = it.totalBytes,
                            speed = 0,
                            peers = 0,
                            etaSeconds = null,
                            filePaths = paths,
                        )
                    }
                    startSeedLimitMonitor(event.id, record.totalBytes)
                } else {
                    _downloads.update { list -> list.filterNot { it.id == event.id } }
                    seedJobs.remove(event.id)?.cancel()
                    engine.forget(event.id)
                    engine.remove(event.id)
                }
                scope.launch { stateStore.saveHistory(_history.value) }
                schedulePersist()
                _notices.tryEmit(str(R.string.downloaded, record.name))
                NotificationHelper.notifyComplete(context, record.name, record.id)
                promote()
                if (activeCount() == 0 && _downloads.value.none { it.status == DownloadStatus.QUEUED }) {
                    ticker?.cancel()
                    ticker = null
                }
            }
            is TorrentEvent.Error -> {
                updateRecord(event.id) {
                    it.copy(
                        status = DownloadStatus.FAILED,
                        error = event.message,
                        speed = 0,
                        peers = 0,
                        etaSeconds = null,
                    )
                }
                _notices.tryEmit(str(R.string.download_failed_2, event.message))
                promote()
            }
            is TorrentEvent.State -> Unit
        }
    }

    private fun ensureTicker() {
        if (ticker?.isActive == true) return
        ticker = scope.launch { tickLoop() }
    }

    private suspend fun tickLoop() {
        while (currentCoroutineContext().isActive) {
            delay(POLL_MS)
            if (_downloads.value.none {
                    it.status == DownloadStatus.DOWNLOADING && it.kind == DownloadKind.TORRENT
                }
            ) break
            var changed = false
            val finished = ArrayList<String>()
            val samples = LinkedHashMap<String, Sample?>()
            // Update through the flow's atomic update: a completion can remove
            // a record between the stats read and the write, and assigning a
            // stale snapshot would resurrect it as a stuck 100% row.
            _downloads.update { current ->
                changed = false
                samples.clear()
                val updated = current.map { record ->
                    if (record.status != DownloadStatus.DOWNLOADING ||
                        record.kind != DownloadKind.TORRENT
                    ) {
                        return@map record
                    }
                    val stats = engine.stats(record.id)
                    if (stats == null) {
                        samples[record.id] = null
                        return@map record
                    }
                    changed = true
                    val total = if (stats.total > 0) stats.total else record.totalBytes
                    val remaining = (total - stats.downloaded).coerceAtLeast(0)
                    if (stats.total > 0 && stats.downloaded >= stats.total &&
                        stats.state in FINISHED_STATES
                    ) {
                        finished.add(record.id)
                    }
                    // Sizes of magnets are only known once the transfer has begun.
                    if (stats.total > 0) checkSpace(record, total, remaining)
                    // In case the announcement of the file list was missed.
                    val paths = record.filePaths.ifEmpty { engine.filePaths(record.id) }
                    samples[record.id] = Sample(
                        state = stats.state,
                        hasFileList = paths.isNotEmpty(),
                        downloaded = stats.downloaded,
                        bytesPerSecond = stats.speed,
                        peers = stats.peers,
                    )
                    record.copy(
                        filePaths = paths,
                        progress = (stats.progress * 100f).roundToInt().coerceIn(0, 100),
                        downloadedBytes = stats.downloaded,
                        totalBytes = total,
                        speed = stats.speed,
                        peers = stats.peers,
                        etaSeconds = if (stats.speed > 0 && remaining > 0) remaining / stats.speed else null,
                    )
                }
                if (changed) updated else current
            }
            if (changed) schedulePersist()
            val now = SystemClock.elapsedRealtime()
            stallWatch.retain(samples.keys)
            val judged = LinkedHashMap<String, Health>()
            samples.forEach { (id, sample) ->
                stallWatch.observe(id, now, sample)?.let { judged[id] = it }
            }
            _health.value = judged
            if (now - lastSaveAt >= SAVE_EVERY_MS) {
                lastSaveAt = now
                engine.saveResumeData()
            }
            if (now - lastStatusAt >= STATUS_EVERY_MS) {
                lastStatusAt = now
                samples.forEach { (id, sample) ->
                    val what = sample?.let {
                        "${it.state} done=${it.downloaded} peers=${it.peers} " +
                            "speed=${it.bytesPerSecond} files=${it.hasFileList}"
                    } ?: "not in the engine"
                    EngineLog.add("${EngineLog.tag(id)} $what ${judged[id]?.stall ?: ""}")
                }
            }
            // The library does not always announce a finish, as when the files
            // turn out to be complete already.
            finished.distinct().forEach { id ->
                onEngineEvent(TorrentEvent.Done(id, engine.filePaths(id)))
            }
        }
        stallWatch.retain(emptySet())
        _health.value = emptyMap()
        ticker = null
    }

    private fun schedulePersist() {
        persistJob?.cancel()
        persistJob = scope.launch {
            delay(PERSIST_DEBOUNCE_MS)
            stateStore.saveDownloads(_downloads.value)
        }
    }

    private suspend fun deleteData(dir: String, name: String) = withContext(Dispatchers.IO) {
        val base = File(name.trim()).name
        if (base.isBlank() || base == "." || base == "..") return@withContext
        val root = runCatching { File(dir).canonicalFile }.getOrNull() ?: return@withContext
        val target = runCatching { File(root, base).canonicalFile }.getOrNull() ?: return@withContext
        if (target.parentFile == root) runCatching { target.deleteRecursively() }
    }

    private fun withExtraTrackers(magnet: String, extra: List<String>): String {
        if (extra.isEmpty()) return magnet
        return magnet + extra.joinToString("") { "&tr=${percentEncode(it)}" }
    }

    companion object {
        const val DEFAULT_MEDIA = -1
        private const val SCANNED_KEYS = 1_000_000
        private const val POLL_MS = 500L
        private const val PERSIST_DEBOUNCE_MS = 300L
        private const val HISTORY_MAX = 500
        private const val RECONNECT_PAUSE_MS = 1_500L
        private const val SAVE_EVERY_MS = 30_000L
        private const val STATUS_EVERY_MS = 60_000L
        private val FINISHED_STATES = setOf("FINISHED", "SEEDING")
    }
}
