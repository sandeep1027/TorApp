package com.torapp.data

import android.content.Context
import com.torapp.core.media.MediaInfo
import com.torapp.core.media.TmdbClient
import com.torapp.core.media.parseReleaseName
import com.torapp.core.net.HttpFetcher
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Posters and descriptions for release names, looked up on TMDB with the user's
 * key and remembered on disk. Does nothing when no key is set.
 */
class MetadataRepository(
    context: Context,
    fetcher: HttpFetcher,
    private val settings: SettingsStore,
) {
    private val client = TmdbClient(fetcher)
    private val file = File(context.filesDir, "state/media_info.json")
    private val json = Json { ignoreUnknownKeys = true }
    private val requests = Semaphore(3)
    private val found = ConcurrentHashMap<String, MediaInfo>(load())
    // Titles TMDB does not know; asked again after a restart.
    private val unknown = ConcurrentHashMap.newKeySet<String>()

    suspend fun lookup(releaseName: String): MediaInfo? {
        val credential = settings.current.tmdbKey
        if (credential.isBlank()) return null
        val release = parseReleaseName(releaseName)
        val id = "${release.key}|${release.year ?: ""}|${release.isSeries}"
        found[id]?.let { return it }
        if (id in unknown) return null
        return requests.withPermit {
            withContext(Dispatchers.IO) {
                try {
                    val info = client.find(release, credential)
                    if (info == null) {
                        unknown.add(id)
                    } else {
                        found[id] = info
                        save()
                    }
                    info
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // Offline or a bad key: try again next time.
                    null
                }
            }
        }
    }

    private fun load(): Map<String, MediaInfo> = runCatching {
        if (file.exists()) json.decodeFromString<Map<String, MediaInfo>>(file.readText()) else null
    }.getOrNull().orEmpty()

    @Synchronized
    private fun save() {
        runCatching {
            file.parentFile?.mkdirs()
            file.writeText(json.encodeToString(HashMap(found).toMap()))
        }
    }
}
