package com.torapp

import android.content.Context
import com.torapp.data.DebridRepository
import com.torapp.data.DownloadRepository
import com.torapp.data.OkHttpHttpFetcher
import com.torapp.data.SettingsStore
import com.torapp.data.UpdateChecker
import com.torapp.engine.LibtorrentEngine
import com.torapp.engine.TorrentEngine
import com.torapp.core.net.RetryingHttpFetcher
import com.torapp.core.search.SearchService
import com.torapp.core.source.SourceRegistry

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val settings = SettingsStore(appContext)
    private val fetcher = RetryingHttpFetcher(OkHttpHttpFetcher())
    val sourceRegistry = SourceRegistry(fetcher)
    val searchService = SearchService(sourceRegistry.sources)
    val engine: TorrentEngine = LibtorrentEngine()
    val repository = DownloadRepository(appContext, settings, engine)
    val debrid = DebridRepository(fetcher, settings)
    val updateChecker = UpdateChecker(fetcher)
    val streamServer = com.torapp.stream.StreamServer(appContext, repository)

    fun start() {
        repository.start()
    }

    fun shutdown() {
        streamServer.stop()
        repository.shutdown()
    }
}
