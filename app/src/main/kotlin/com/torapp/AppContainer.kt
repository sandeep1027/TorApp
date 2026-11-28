package com.torapp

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
import com.torapp.engine.LibtorrentEngine
import com.torapp.engine.TorrentEngine
import com.torapp.core.net.RetryingHttpFetcher
import com.torapp.core.search.SearchService
import com.torapp.core.source.SourceRegistry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val settings = SettingsStore(appContext)
    val resume = ResumeStore(appContext)
    val searchHistory = SearchHistory(appContext)
    val trackMemory = com.torapp.data.TrackMemory(appContext)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val fetcher = RetryingHttpFetcher(OkHttpHttpFetcher())
    val sourceRegistry = SourceRegistry(fetcher)
    val searchService = SearchService(sourceRegistry.sources)
    val engine: TorrentEngine = LibtorrentEngine()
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
    val backupManager = BackupManager(appContext, settings, repository)
    val metadata = com.torapp.data.MetadataRepository(appContext, fetcher, settings)
    val subtitleRepository = SubtitleRepository(appContext, fetcher, settings)
    val updateChecker = UpdateChecker(fetcher)
    val installer = UpdateInstaller(appContext)
    val streamServer = com.torapp.stream.StreamServer(appContext, repository)

    val lanShare = com.torapp.stream.LanShare(repository, streamServer)

    fun start() {
        repository.start()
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

    fun shutdown() {
        lanShare.stop()
        streamServer.stop()
        repository.shutdown()
        scope.cancel()
    }
}
