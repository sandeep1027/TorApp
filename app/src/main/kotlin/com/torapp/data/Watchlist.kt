package com.torapp.data

import com.torapp.R
import com.torapp.i18n.str
import android.content.Context
import com.torapp.core.model.SearchCategory
import com.torapp.core.net.HttpFetcher
import com.torapp.core.search.SearchService
import com.torapp.core.search.matchesTitle
import com.torapp.core.media.episodeLabel
import com.torapp.core.media.episodeMarker
import com.torapp.core.media.episodeOrder
import com.torapp.core.media.parseReleaseName
import com.torapp.core.media.pickNewEpisodes
import com.torapp.service.NotificationHelper
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class WatchRule(
    val id: String,
    val name: String,
    val query: String = "",
    val feedUrl: String = "",
    val minSeeders: Int = 1,
    val category: String = "ALL",
    val enabled: Boolean = true,
    val intervalMinutes: Int = 60,
    val lastChecked: Long = 0,
    val seen: List<String> = emptyList(),
    val includeWords: String = "",
    val excludeWords: String = "",
    val quality: String = "",
    /** Set when following a series: only new episodes of it are queued. */
    val seriesKey: String = "",
    /** The episode, as [episodeOrder], that the following started from. */
    val afterEpisode: Int = 0,
) {
    fun accepts(title: String): Boolean =
        matchesTitle(title, includeWords, excludeWords, quality)
}

data class RssItem(
    val title: String,
    val magnet: String,
    val infoHash: String,
)

object RssParser {
    private val block = Regex("<(item|entry)[\\s\\S]*?</\\1>", RegexOption.IGNORE_CASE)
    private val title = Regex("<title[^>]*>([\\s\\S]*?)</title>", RegexOption.IGNORE_CASE)
    private val magnet = Regex("magnet:\\?[^\"'<>\\s]+", RegexOption.IGNORE_CASE)
    private val hash = Regex("btih:([A-Fa-f0-9]{40})", RegexOption.IGNORE_CASE)

    fun parse(xml: String): List<RssItem> = block.findAll(xml).mapNotNull { match ->
        val body = htmlUnescape(match.value)
        val magnetUrl = magnet.find(body)?.value ?: return@mapNotNull null
        val infoHash = hash.find(magnetUrl)?.groupValues?.getOrNull(1)?.lowercase()
            ?: return@mapNotNull null
        val rawTitle = title.find(body)?.groupValues?.getOrNull(1).orEmpty()
        val cleanTitle = htmlUnescape(rawTitle)
            .replace(Regex("<[^>]+>"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .ifBlank { infoHash }
        RssItem(cleanTitle, magnetUrl, infoHash)
    }.toList()

    private fun htmlUnescape(value: String): String = value
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&apos;", "'")
}

class WatchStore(context: Context) {
    private val file = File(context.filesDir, "state/watchlist.json")
    private val json = Json {
        prettyPrint = true
        encodeDefaults = true
        ignoreUnknownKeys = true
    }

    fun load(): List<WatchRule> = runCatching {
        if (file.exists()) json.decodeFromString<List<WatchRule>>(file.readText()) else emptyList()
    }.getOrDefault(emptyList())

    fun save(rules: List<WatchRule>) {
        runCatching {
            file.parentFile?.mkdirs()
            file.writeText(json.encodeToString(rules))
        }
    }
}

class WatchManager(
    private val context: Context,
    private val store: WatchStore,
    private val search: SearchService,
    private val fetcher: HttpFetcher,
    private val repository: DownloadRepository,
    private val scope: CoroutineScope,
) {
    private val _rules = MutableStateFlow(store.load())
    val rules: StateFlow<List<WatchRule>> = _rules.asStateFlow()

    fun start() {
        scope.launch {
            while (isActive) {
                checkDue()
                delay(60_000)
            }
        }
    }

    /** Add a rule, or replace the one with the same id where it stands. */
    fun save(rule: WatchRule) {
        _rules.update { list ->
            if (list.none { it.id == rule.id }) {
                listOf(rule) + list
            } else {
                list.map { existing ->
                    if (existing.id != rule.id) return@map existing
                    // Keep what has been downloaded; check again with the new terms.
                    rule.copy(
                        enabled = existing.enabled,
                        seen = existing.seen,
                        lastChecked = 0,
                    )
                }
            }
        }
        persist()
    }

    /**
     * Watch for episodes of the series in [releaseName] that come after it.
     * Returns a message for the user.
     */
    fun follow(releaseName: String): String {
        val release = parseReleaseName(releaseName)
        val episode = release.episode ?: return str(R.string.that_release_is_not_a_single)
        if (_rules.value.any { it.seriesKey == release.key }) {
            return str(R.string.already_following, release.title)
        }
        save(
            WatchRule(
                id = java.util.UUID.randomUUID().toString(),
                name = release.title,
                query = release.title,
                quality = release.resolution.orEmpty(),
                seriesKey = release.key,
                afterEpisode = episodeOrder(release.season, episode),
            ),
        )
        return str(R.string.following_new_episodes_after, release.title) +
            episodeLabel(release.season, episode)
    }

    fun delete(id: String) {
        _rules.update { list -> list.filterNot { it.id == id } }
        persist()
    }

    fun setEnabled(id: String, enabled: Boolean) {
        _rules.update { list ->
            list.map { if (it.id == id) it.copy(enabled = enabled) else it }
        }
        persist()
    }

    suspend fun runNow(id: String): Int {
        val rule = _rules.value.firstOrNull { it.id == id } ?: return 0
        return runRule(rule, force = true)
    }

    suspend fun checkDue(): Int {
        var added = 0
        val now = System.currentTimeMillis()
        for (rule in _rules.value) {
            if (!rule.enabled) continue
            val interval = rule.intervalMinutes.coerceAtLeast(15) * 60_000L
            if (now - rule.lastChecked < interval) continue
            added += runRule(rule, force = false)
        }
        return added
    }

    private suspend fun runRule(rule: WatchRule, force: Boolean): Int {
        val seen = rule.seen.toMutableSet()
        var added = 0

        if (rule.feedUrl.isNotBlank()) {
            val response = runCatching { fetcher.get(rule.feedUrl) }.getOrNull()
            if (response != null && response.status in 200..299) {
                RssParser.parse(response.body).forEach { item ->
                    if (rule.accepts(item.title) && seen.add(item.infoHash)) {
                        repository.add(item.infoHash, item.title, item.magnet, null)
                        added++
                    }
                }
            }
        } else if (rule.query.isNotBlank()) {
            val category = runCatching { SearchCategory.valueOf(rule.category) }
                .getOrDefault(SearchCategory.ALL)
            val results = runCatching { search.search(rule.query, category) }
                .getOrNull()?.document?.results.orEmpty()
            val wanted = results.filter {
                it.seeders >= rule.minSeeders && rule.accepts(it.name)
            }
            val chosen = if (rule.seriesKey.isBlank()) {
                wanted.take(10)
            } else {
                pickNewEpisodes(wanted, rule.seriesKey, rule.afterEpisode, seen)
                    .take(10)
                    .map { (order, result) ->
                        seen.add(episodeMarker(order))
                        result
                    }
            }
            chosen.forEach { result ->
                    if (seen.add(result.infoHash)) {
                        repository.add(
                            result.infoHash,
                            result.name,
                            result.magnet,
                            result.source.key,
                        )
                        added++
                    }
                }
        }

        // Update only the bookkeeping, so an edit made during the run survives.
        _rules.update { list ->
            list.map {
                if (it.id == rule.id) {
                    it.copy(
                        lastChecked = System.currentTimeMillis(),
                        seen = seen.toList().takeLast(500),
                    )
                } else {
                    it
                }
            }
        }
        persist()
        if (added > 0) {
            NotificationHelper.notifyWatch(context, rule.name, added)
        }
        return added
    }

    private fun persist() = store.save(_rules.value)
}
