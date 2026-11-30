package com.torapp

import com.torapp.data.chosenDns
import com.torapp.data.AppDns
import java.io.File
import com.torapp.engine.ResumeFiles
import com.torapp.data.EngineLog
import android.content.Context
import com.torapp.data.DebridRepository
import com.torapp.data.DownloadRepository
import com.torapp.data.OkHttpHttpFetcher
import com.torapp.data.SettingsStore
import com.torapp.data.ResumeStore
import com.torapp.data.SearchHistory
import com.torapp.data.SubtitleRepository
import com.torapp.data.BackupManager
import com.torapp.data.WatchManager
import com.torapp.data.WatchStore
import com.torapp.data.UpdateChecker
import com.torapp.data.UpdateInstaller
import com.torapp.data.CalendarRepository
import com.torapp.data.StatsStore
import com.torapp.data.VpnMonitor
import com.torapp.data.vpnAddresses
import com.torapp.engine.LibtorrentEngine
import com.torapp.engine.TorrentEngine
import com.torapp.core.net.RetryingHttpFetcher
import com.torapp.core.search.SearchService
import com.torapp.core.source.SourceRegistry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val settings = SettingsStore(appContext)
    val resume = ResumeStore(appContext)
    val searchHistory = SearchHistory(appContext)
    val savedSearches = com.torapp.data.SavedList(appContext, "torapp_saved_searches")
    /** Library item ids marked as favourites. */
    val favourites = com.torapp.data.SavedList(appContext, "torapp_favourites")
    val trackMemory = com.torapp.data.TrackMemory(appContext)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val fetcher = RetryingHttpFetcher(OkHttpHttpFetcher())

    init {
        AppDns.apply(settings.current.chosenDns, settings.current.dnsCustomUrl)
        scope.launch {
            settings.settings
                .map { it.chosenDns to it.dnsCustomUrl }
                .distinctUntilChanged()
                .collect { (provider, address) -> AppDns.apply(provider, address) }
        }
    }
    val sourceRegistry = SourceRegistry(fetcher)
    val searchService = SearchService(sourceRegistry.sources)
    val engine: TorrentEngine = LibtorrentEngine(
        ResumeFiles(File(appContext.filesDir, "state/resume")),
        EngineLog::add,
    )
    val debrid = DebridRepository(fetcher, settings)
    val repository = DownloadRepository(appContext, settings, engine, debrid)
    val watchManager = WatchManager(
        appContext,
        WatchStore(appContext),
        searchService,
        fetcher,
        repository,
        scope,
    )
    val backupManager = BackupManager(appContext, settings, repository, savedSearches, favourites)
    val metadata = com.torapp.data.MetadataRepository(appContext, fetcher, settings)
    val subtitleRepository = SubtitleRepository(appContext, fetcher, settings)
    val updateChecker = UpdateChecker(fetcher)
    val installer = UpdateInstaller(appContext)
    val streamServer = com.torapp.stream.StreamServer(appContext, repository)

    val lanShare = com.torapp.stream.LanShare(repository, streamServer)

    val stats = StatsStore(appContext, engine)

    private val vpnMonitor = VpnMonitor(appContext)

    val calendar = CalendarRepository(fetcher, settings)

    fun start() {
        // Before anything can open the torrent session.
        applyVpnRule(settings.current.vpnOnly)
        vpnMonitor.start { addresses ->
            if (!settings.current.vpnOnly) return@start
            engine.restrictTo(addresses)
            scope.launch {
                // Give the system a moment to agree on which network is active.
                delay(500)
                repository.enforcePolicy()
            }
        }
        repository.onDirectBytes = stats::addDirect
        repository.start()
        scope.launch {
            settings.settings
                .map { it.vpnOnly }
                .distinctUntilChanged()
                .drop(1)
                .collect {
                    applyVpnRule(it)
                    repository.enforcePolicy()
                }
        }
        scope.launch {
            while (isActive) {
                delay(5_000)
                stats.sample()
            }
        }
        watchManager.start()
        com.torapp.service.BackgroundWork.start(appContext)
        scope.launch {
            val days = settings.current.cleanupAfterDays
            if (days > 0) repository.cleanupOldHistory(days)
        }
        scope.launch {
            settings.settings.collect { current ->
                engine.setRateLimits(
                    current.downloadLimitKbps * 1024,
                    current.uploadLimitKbps * 1024,
                )
            }
        }
    }

    private fun applyVpnRule(vpnOnly: Boolean) {
        engine.restrictTo(if (vpnOnly) vpnAddresses(appContext) else null)
    }

    fun shutdown() {
        stats.sample()
        vpnMonitor.stop()
        lanShare.stop()
        streamServer.stop()
        repository.shutdown()
        scope.cancel()
    }
}
