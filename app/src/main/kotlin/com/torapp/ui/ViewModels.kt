package com.torapp.ui

import com.torapp.data.chosenDns
import com.torapp.data.DnsProvider
import com.torapp.data.AppDns
import com.torapp.data.DownloadRecord
import com.torapp.data.DownloadKind
import com.torapp.R
import com.torapp.i18n.str
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.torapp.AppContainer
import com.torapp.data.AppSettings
import com.torapp.data.DownloadRepository
import com.torapp.data.DownloadStatus
import com.torapp.data.PlayerPreference
import com.torapp.data.SearchHistory
import com.torapp.data.SettingsStore
import com.torapp.data.ThemeMode
import com.torapp.data.WatchManager
import com.torapp.data.WatchRule
import com.torapp.engine.FilePriority
import com.torapp.engine.TorrentDetail
import com.torapp.core.model.SearchCategory
import com.torapp.core.media.parseReleaseName
import com.torapp.core.model.SourceId
import com.torapp.core.model.TorrentResult
import com.torapp.core.net.HttpException
import com.torapp.core.search.SearchCache
import com.torapp.core.search.SortState
import com.torapp.core.search.defaultOrder
import com.torapp.core.search.dedupeResults
import com.torapp.core.source.SourceRegistry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.update

data class SourceStatus(
    val loading: Boolean = false,
    val error: String? = null,
    val code: String? = null,
    val count: Int = 0,
)

data class SearchUiState(
    val query: String = "",
    val submittedQuery: String = "",
    val category: SearchCategory = SearchCategory.ALL,
    val results: List<TorrentResult> = emptyList(),
    val perSource: Map<SourceId, SourceStatus> = emptyMap(),
    val loading: Boolean = false,
    val done: Int = 0,
    val total: Int = 0,
    val sort: SortState? = null,
    val hideDead: Boolean = false,
    val textFilter: String = "",
    val quality: QualityFilter = QualityFilter.ANY,
)

enum class QualityFilter {
    ANY,
    UHD,
    FULL_HD,
    HD,
    HEVC;

    val label: String
        get() = when (this) {
            ANY -> str(R.string.any_quality)
            UHD -> "4K"
            FULL_HD -> "1080p"
            HD -> "720p"
            HEVC -> "x265"
        }

    fun accepts(title: String): Boolean {
        if (this == ANY) return true
        val release = parseReleaseName(title)
        return when (this) {
            ANY -> true
            UHD -> release.resolution == "2160p"
            FULL_HD -> release.resolution == "1080p"
            HD -> release.resolution == "720p"
            HEVC -> release.hevc
        }
    }
}

class SearchViewModel(
    private val registry: SourceRegistry,
    private val repository: DownloadRepository,
    private val settings: SettingsStore,
    private val searchHistory: SearchHistory,
    private val cache: SearchCache = SearchCache(),
) : ViewModel() {
    val recentSearches = searchHistory.queries
    val downloads = repository.downloads
    val library = repository.history

    fun clearRecentSearches() = searchHistory.clear()

    private val _state = MutableStateFlow(SearchUiState(hideDead = settings.current.hideDead))
    val state: StateFlow<SearchUiState> = _state.asStateFlow()

    private var job: Job? = null
    private var generation = 0
    private var initialised = false

    init {
        viewModelScope.launch {
            settings.settings.collect { current ->
                _state.update { it.copy(hideDead = current.hideDead) }
            }
        }
    }

    fun ensureInitialSearch() {
        if (initialised) return
        initialised = true
        search("")
    }

    fun setQuery(query: String) {
        _state.value = _state.value.copy(query = query)
    }

    fun submit() {
        searchHistory.add(_state.value.query)
        search(_state.value.query)
    }

    fun searchRecent(query: String) {
        setQuery(query)
        submit()
    }

    fun search(query: String) {
        job?.cancel()
        val gen = ++generation
        val sources = registry.sources
        val per = sources.associate { it.id to SourceStatus(loading = true) }.toMutableMap()
        val collected = ArrayList<TorrentResult>()
        var done = 0
        var published = 0

        _state.value = _state.value.copy(
            query = query,
            submittedQuery = query.trim(),
            results = emptyList(),
            perSource = per.toMap(),
            loading = true,
            done = 0,
            total = sources.size,
        )

        job = viewModelScope.launch {
            sources.forEach { source ->
                launch {
                    try {
                        val results = withTimeoutOrNull(SEARCH_TIMEOUT_MS) {
                            withContext(Dispatchers.Default) {
                                cache.search(source, query)
                            }
                        }
                        if (results == null) {
                            per[source.id] = SourceStatus(
                                loading = false,
                                error = str(R.string.timed_out_after_s, SEARCH_TIMEOUT_MS / 1000),
                                code = "timeout",
                            )
                        } else {
                            collected.addAll(results)
                            per[source.id] = SourceStatus(
                                loading = false,
                                count = results.size,
                            )
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        per[source.id] = SourceStatus(
                            loading = false,
                            error = e.message ?: e.toString(),
                            code = if (e is HttpException && e.status > 0) {
                                "HTTP ${e.status}"
                            } else {
                                str(R.string.no_response)
                            },
                        )
                    } finally {
                        if (gen == generation) {
                            val mine = ++done
                            // Copy on the main thread, where the list is mutated.
                            val snapshot = collected.toList()
                            val ordered = withContext(Dispatchers.Default) {
                                defaultOrder(dedupeResults(snapshot))
                            }
                            // Merges can finish out of order; never let an
                            // older one replace a newer one.
                            if (gen == generation && mine > published) {
                                published = mine
                                _state.value = _state.value.copy(
                                    results = ordered,
                                    perSource = per.toMap(),
                                    done = mine,
                                    loading = mine < sources.size,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    fun refresh() = search(_state.value.submittedQuery)

    fun setCategory(category: SearchCategory) {
        _state.value = _state.value.copy(category = category)
    }

    fun setSort(sort: SortState?) {
        _state.value = _state.value.copy(sort = sort)
    }

    fun toggleHideDead() {
        val next = !_state.value.hideDead
        _state.value = _state.value.copy(hideDead = next)
        settings.update { it.copy(hideDead = next) }
    }

    fun setTextFilter(text: String) {
        _state.value = _state.value.copy(textFilter = text)
    }

    fun addDownload(result: TorrentResult) {
        repository.add(
            id = result.infoHash,
            name = result.name,
            magnet = result.magnet,
            source = result.source.key,
            sizeBytes = result.sizeBytes,
        )
    }

    fun spaceWarning(result: TorrentResult) =
        repository.spaceWarning(result.infoHash, result.sizeBytes)

    fun acceptSpaceWarning(result: TorrentResult) =
        repository.acceptSpaceWarning(result.infoHash)

    fun startForStreaming(result: TorrentResult) {
        repository.startForStreaming(
            id = result.infoHash,
            name = result.name,
            magnet = result.magnet,
            source = result.source.key,
            sizeBytes = result.sizeBytes,
        )
    }

    fun addForSelection(result: TorrentResult): Boolean =
        repository.addForSelection(result.magnet)

    fun addMagnet(input: String): Boolean = repository.addMagnet(input)

    fun setQuality(quality: QualityFilter) {
        _state.value = _state.value.copy(quality = quality)
    }

    fun reportsHealth(id: SourceId): Boolean = registry.reportsHealth(id)

    fun labelOf(id: SourceId): String = registry.get(id).label

    fun groupsOf(id: SourceId): Set<com.torapp.core.model.SourceGroup> = registry.get(id).groups

    fun visibleResults(state: SearchUiState = _state.value): List<TorrentResult> {
        val group = state.category.group
        val base = if (group != null) {
            state.results.filter { group in registry.get(it.source).groups }
        } else {
            state.results
        }
        val matching = base.filter { state.quality.accepts(it.name) }
        return com.torapp.core.search.sortResults(
            com.torapp.core.search.filterResults(
                matching,
                hideDead = state.hideDead,
                textFilter = state.textFilter,
                reportsHealth = registry::reportsHealth,
            ),
            state.sort,
        )
    }

    override fun onCleared() {
        job?.cancel()
        super.onCleared()
    }

    private companion object {
        const val SEARCH_TIMEOUT_MS = 45_000L
    }
}

class DownloadsViewModel(private val repository: DownloadRepository) : ViewModel() {
    val downloads = repository.downloads
    val history = repository.history
    val health = repository.health

    fun reconnect(id: String) = repository.reconnect(id)
    fun recheck(id: String) {
        viewModelScope.launch { repository.recheck(id) }
    }
    fun pause(id: String) = repository.pause(id)
    fun resume(id: String) = repository.resume(id)
    fun cancel(id: String, deleteFiles: Boolean) = repository.cancel(id, deleteFiles)
    fun pauseAll() = repository.pauseAll()
    fun resumeAll() = repository.resumeAll()
    fun mediaChoices(id: String) = repository.mediaChoices(id)
    fun retry(id: String) = repository.retry(id)
    fun removeHistory(id: String, deleteFiles: Boolean) = repository.removeHistory(id, deleteFiles)
    fun addMagnet(input: String): Boolean = repository.addMagnet(input)
    fun moveUp(id: String) = repository.move(id, -1)
    fun moveDown(id: String) = repository.move(id, 1)
    fun schedule(id: String, atMillis: Long?) = repository.schedule(id, atMillis)
    fun keep(id: String) = repository.keep(id)
    fun stopSeeding(id: String) = repository.stopSeeding(id)

    private val _hidden = MutableStateFlow(emptySet<String>())
    /** Swiped away, and removed for good once the chance to undo has passed. */
    val hidden: StateFlow<Set<String>> = _hidden.asStateFlow()

    /** Takes a download off the list; returns how to undo it and how to finish. */
    fun removeLater(record: DownloadRecord): Pair<() -> Unit, () -> Unit> {
        // A scheduled download is left alone, so that it keeps its time.
        val running = record.status == DownloadStatus.DOWNLOADING ||
            (record.status == DownloadStatus.QUEUED && record.scheduledAt == null)
        _hidden.value += record.id
        if (running) repository.pause(record.id)
        val undo = {
            _hidden.value -= record.id
            if (running) repository.resume(record.id)
        }
        val finish = {
            // The same choice the remove dialog starts with.
            repository.cancel(record.id, record.kind == DownloadKind.DEBRID)
            _hidden.value -= record.id
        }
        return undo to finish
    }
}

class SettingsViewModel(private val store: SettingsStore) : ViewModel() {
    val settings: StateFlow<AppSettings> = store.settings

    fun setTheme(mode: ThemeMode) = store.update { it.copy(theme = mode) }
    fun setPureBlack(value: Boolean) = store.update { it.copy(pureBlack = value) }
    fun setDynamicColor(value: Boolean) = store.update { it.copy(dynamicColor = value) }
    fun setDnsEnabled(value: Boolean) = store.update { it.copy(dnsEnabled = value) }
    fun setDns(provider: DnsProvider) = store.update { it.copy(dnsProvider = provider) }
    fun setDnsAddress(value: String) = store.update { it.copy(dnsCustomUrl = value.trim()) }

    /** Look a well known name up with the present choice; true when it answers. */
    fun testDns(onResult: (Boolean) -> Unit) {
        viewModelScope.launch {
            // Applied here too, in case the change has not reached it yet.
            AppDns.apply(store.current.chosenDns, store.current.dnsCustomUrl)
            val works = withContext(Dispatchers.IO) {
                runCatching { AppDns.lookup("example.com").isNotEmpty() }.getOrDefault(false)
            }
            onResult(works)
        }
    }
    fun setMaxDownloads(value: Int) = store.update { it.copy(maxDownloads = value.coerceIn(0, 20)) }
    fun setKeepSeeding(value: Boolean) = store.update { it.copy(keepSeeding = value) }
    fun setSequential(value: Boolean) = store.update { it.copy(sequentialDownload = value) }
    fun setDownloadLimitKbps(value: Int) =
        store.update { it.copy(downloadLimitKbps = value.coerceIn(0, 1_000_000)) }
    fun setUploadLimitKbps(value: Int) =
        store.update { it.copy(uploadLimitKbps = value.coerceIn(0, 1_000_000)) }
    fun setSeedRatioLimit(value: Float) =
        store.update { it.copy(seedRatioLimit = value.coerceIn(0f, 100f)) }
    fun setSeedTimeLimitMinutes(value: Int) =
        store.update { it.copy(seedTimeLimitMinutes = value.coerceIn(0, 100_000)) }
    fun setAutoDeleteWatched(value: Boolean) = store.update { it.copy(autoDeleteWatched = value) }
    fun setDeleteStreamed(value: Boolean) = store.update { it.copy(deleteStreamed = value) }
    fun setCleanupDays(value: Int) =
        store.update { it.copy(cleanupAfterDays = value.coerceIn(0, 3650)) }
    fun setWifiOnly(value: Boolean) = store.update { it.copy(wifiOnly = value) }
    fun setChargingOnly(value: Boolean) = store.update { it.copy(chargingOnly = value) }
    fun setVpnOnly(value: Boolean) = store.update { it.copy(vpnOnly = value) }
    fun setHideDead(value: Boolean) = store.update { it.copy(hideDead = value) }
    fun setPlayerPreference(preference: PlayerPreference) =
        store.update { it.copy(playerPreference = preference) }
    fun setExternalPlayer(packageName: String) =
        store.update { it.copy(externalPlayerPackage = packageName) }
    fun setTrackers(text: String) {
        val trackers = text.split(Regex("[\\s,]+"))
            .map { it.trim() }
            .filter { it.startsWith("udp://") || it.startsWith("http://") || it.startsWith("https://") }
            .distinct()
        store.update { it.copy(trackers = trackers) }
    }

    fun resetDownloadDir() = store.resetDownloadDir()
    fun setDownloadDir(path: String) = store.update { it.copy(downloadDir = path) }

    fun setTorboxToken(value: String) = store.update { it.copy(torboxToken = value.trim()) }
    fun setRealDebridToken(value: String) = store.update { it.copy(realDebridToken = value.trim()) }
    fun setSubtitleApiKey(value: String) = store.update { it.copy(subtitleApiKey = value.trim()) }
    fun setDownloadNotifications(value: Boolean) = store.update { it.copy(downloadNotifications = value) }
    fun setCompletionNotifications(value: Boolean) = store.update { it.copy(completionNotifications = value) }
    fun setWatchlistNotifications(value: Boolean) = store.update { it.copy(watchlistNotifications = value) }
    fun setPlaybackNotifications(value: Boolean) = store.update { it.copy(playbackNotifications = value) }
    fun setDebridEnabled(value: Boolean) = store.update { it.copy(debridEnabled = value) }
    fun setDebridCachedOnly(value: Boolean) =
        store.update { it.copy(debridCachedOnly = value) }
    fun setSubtitleLanguage(value: String) =
        store.update { it.copy(subtitleLanguage = value.trim().lowercase().take(5)) }
    fun setAutoSubtitles(value: Boolean) = store.update { it.copy(autoSubtitles = value) }
    fun setTmdbKey(value: String) = store.update { it.copy(tmdbKey = value.trim()) }
    fun setExportTree(value: String) = store.update { it.copy(exportTreeUri = value) }
}

data class TorrentDetailsUiState(
    val detail: TorrentDetail? = null,
    val loading: Boolean = true,
    val missing: Boolean = false,
    /** Queue status, if still queued. The engine state does not report pauses. */
    val status: DownloadStatus? = null,
)

class TorrentDetailsViewModel(
    private val repository: DownloadRepository,
    private val id: String,
) : ViewModel() {
    private val _state = MutableStateFlow(TorrentDetailsUiState())
    val state: StateFlow<TorrentDetailsUiState> = _state.asStateFlow()

    private val _notices = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val notices: SharedFlow<String> = _notices.asSharedFlow()

    init {
        viewModelScope.launch {
            while (isActive) {
                refresh()
                delay(1000)
            }
        }
    }

    private suspend fun refresh() {
        val detail = runCatching { repository.torrentDetails(id) }.getOrNull()
        _state.update {
            it.copy(
                detail = detail ?: it.detail,
                loading = false,
                missing = detail == null && it.detail == null,
                status = repository.downloads.value.firstOrNull { record -> record.id == id }?.status,
            )
        }
    }

    fun pauseResume() {
        viewModelScope.launch {
            val record = repository.downloads.value.firstOrNull { it.id == id }
            when (record?.status) {
                DownloadStatus.DOWNLOADING, DownloadStatus.QUEUED -> {
                    repository.pause(id)
                    _notices.emit(str(R.string.download_paused))
                }
                DownloadStatus.PAUSED -> {
                    repository.resume(id)
                    _notices.emit(str(R.string.download_resumed))
                }
                else -> _notices.emit(str(R.string.nothing_to_pause_or_resume))
            }
            refresh()
        }
    }

    fun reannounce() {
        viewModelScope.launch {
            repository.reannounce(id)
            _notices.emit(str(R.string.tracker_reannounce_requested))
            refresh()
        }
    }

    fun recheck() {
        viewModelScope.launch {
            repository.recheck(id)
            _notices.emit(str(R.string.recheck_started))
            refresh()
        }
    }

    fun replaceTrackers(text: String) {
        viewModelScope.launch {
            val urls = text.split(Regex("[\\s,]+"))
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .distinct()
            val invalid = urls.firstOrNull { !isTrackerUrl(it) }
            if (invalid != null) {
                _notices.emit(str(R.string.invalid_tracker, invalid))
                return@launch
            }
            val ok = repository.replaceTrackers(id, urls)
            _notices.emit(if (ok) str(R.string.trackers_updated) else str(R.string.could_not_update_trackers))
            refresh()
        }
    }

    fun applyFilePriorities(priorities: List<FilePriority>) {
        viewModelScope.launch {
            val ok = repository.setFilePriorities(id, priorities)
            _notices.emit(if (ok) str(R.string.file_priorities_applied) else str(R.string.could_not_apply_file_priorities))
            refresh()
        }
    }

    fun limits(): Pair<Int, Int> {
        val record = repository.downloads.value.firstOrNull { it.id == id }
        return (record?.downloadLimitKbps ?: 0) to (record?.uploadLimitKbps ?: 0)
    }

    fun setLimits(downloadKbps: Int, uploadKbps: Int) {
        viewModelScope.launch {
            repository.setTorrentLimits(id, downloadKbps, uploadKbps)
            _notices.emit(str(R.string.torrent_speed_limits_updated))
            refresh()
        }
    }

    private fun isTrackerUrl(url: String): Boolean =
        url.startsWith("udp://") ||
            url.startsWith("http://") ||
            url.startsWith("https://") ||
            url.startsWith("ws://") ||
            url.startsWith("wss://")
}

class WatchlistViewModel(private val manager: WatchManager) : ViewModel() {
    val rules = manager.rules
    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    /** Add [rule], or save it over the rule with the same id. */
    fun save(rule: WatchRule) {
        val editing = rules.value.any { it.id == rule.id }
        val cleaned = rule.copy(
            id = rule.id.ifBlank { java.util.UUID.randomUUID().toString() },
            name = rule.name.trim().ifBlank {
                rule.query.trim().ifBlank {
                    rule.feedUrl.substringAfterLast('/').ifBlank { str(R.string.watchlist_rule) }
                }
            },
            query = rule.query.trim(),
            feedUrl = rule.feedUrl.trim(),
            minSeeders = rule.minSeeders.coerceAtLeast(0),
            intervalMinutes = rule.intervalMinutes.coerceIn(15, 1440),
        )
        manager.save(cleaned)
        _message.value = if (editing) str(R.string.watchlist_rule_saved) else str(R.string.watchlist_rule_added)
    }

    fun toggle(id: String, enabled: Boolean) = manager.setEnabled(id, enabled)

    fun delete(id: String) = manager.delete(id)

    fun runNow(id: String) {
        viewModelScope.launch {
            val added = manager.runNow(id)
            _message.value = if (added > 0) str(R.string.new_downloads_added, added) else str(R.string.no_new_results)
        }
    }

    fun clearMessage() {
        _message.value = null
    }
}

class AppViewModelFactory(
    private val container: AppContainer,
    private val torrentId: String? = null,
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T = when {
        modelClass.isAssignableFrom(SearchViewModel::class.java) ->
            SearchViewModel(
                container.sourceRegistry,
                container.repository,
                container.settings,
                container.searchHistory,
            ) as T
        modelClass.isAssignableFrom(DownloadsViewModel::class.java) ->
            DownloadsViewModel(container.repository) as T
        modelClass.isAssignableFrom(SettingsViewModel::class.java) ->
            SettingsViewModel(container.settings) as T
        modelClass.isAssignableFrom(WatchlistViewModel::class.java) ->
            WatchlistViewModel(container.watchManager) as T
        modelClass.isAssignableFrom(TorrentDetailsViewModel::class.java) ->
            TorrentDetailsViewModel(
                container.repository,
                torrentId ?: error("TorrentDetailsViewModel requires a torrent id"),
            ) as T
        else -> error("Unknown ViewModel: ${modelClass.name}")
    }
}
