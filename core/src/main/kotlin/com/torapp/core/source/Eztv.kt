package com.torapp.core.source

import com.torapp.core.magnet.buildMagnet
import com.torapp.core.model.SourceGroup
import com.torapp.core.model.SourceId
import com.torapp.core.model.TorrentResult
import com.torapp.core.net.HttpException
import com.torapp.core.net.HttpFetcher
import com.torapp.core.net.USER_AGENT
import com.torapp.core.net.queryString
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

private const val API = "https://eztvx.to/api/get-torrents"
private const val PAGE_LIMIT = 100
private const val INDEX_PAGES = 10
private const val MAX_SHOWS = 2
private const val MAX_RESULTS = 100
private const val INDEX_TTL_MS = 5 * 60 * 1000L

/**
 * EZTV's API has no text query: limit, page and imdb_id are the only inputs it
 * honors. Match the query against a cached recent index, then ask for the
 * matched shows by imdb_id to get their whole catalogue.
 */
class EztvSource(
    private val fetcher: HttpFetcher,
    private val clock: () -> Long = { System.currentTimeMillis() },
) : Source {
    override val id = SourceId.EZTV
    override val label = "EZTV"
    override val groups = setOf(SourceGroup.TV)
    override val homepage = "https://eztvx.to"
    override val reportsHealth = true

    private data class Index(val at: Long, val rows: List<JsonObject>)

    private val mutex = Mutex()
    private var index: Index? = null

    override suspend fun search(query: String): List<TorrentResult> {
        val q = query.trim()
        if (q.isEmpty()) return toResults(fetchPage(mapOf("page" to "1")))

        val tokens = q.lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
        val recent = recentIndex()
        val hits = recent.filter { matches(it, tokens) }

        val catalogues = coroutineScope {
            showIdsOf(hits).map { imdbId ->
                async {
                    try {
                        fetchPage(mapOf("page" to "1", "imdb_id" to imdbId))
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        emptyList()
                    }
                }
            }.map { it.await() }
        }

        val rows = hits + catalogues.flatten().filter { matches(it, tokens) }
        return toResults(rows).sortedByDescending { it.seeders }.take(MAX_RESULTS)
    }

    private suspend fun recentIndex(): List<JsonObject> = mutex.withLock {
        val now = clock()
        val cached = index
        if (cached != null && now - cached.at < INDEX_TTL_MS) return@withLock cached.rows

        // Page 1 decides whether the source is reachable at all; deeper pages
        // only widen the window, so one failing narrows the search.
        val first = fetchPage(mapOf("page" to "1"))
        val deeper = coroutineScope {
            (2..INDEX_PAGES).map { page ->
                async {
                    try {
                        fetchPage(mapOf("page" to "$page"))
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        emptyList()
                    }
                }
            }.map { it.await() }
        }
        val rows = first + deeper.flatten()
        index = Index(now, rows)
        rows
    }

    private suspend fun fetchPage(params: Map<String, String>): List<JsonObject> {
        val url = API + "?" + queryString(listOf("limit" to "$PAGE_LIMIT") + params.toList())
        val res = fetcher.get(url, mapOf("User-Agent" to USER_AGENT, "Accept" to "application/json"))
        if (!res.ok) throw HttpException(res.status, "EZTV returned ${res.status}")
        val root = lenientJson.parseToJsonElement(res.body) as? JsonObject ?: return emptyList()
        return root.array("torrents")?.mapNotNull { it as? JsonObject } ?: emptyList()
    }

    private fun haystack(obj: JsonObject): String =
        "${obj.string("title").orEmpty()} ${obj.string("filename").orEmpty()}".lowercase()

    private fun matches(obj: JsonObject, tokens: List<String>): Boolean {
        val name = haystack(obj)
        return tokens.all { name.contains(it) }
    }

    private fun toResults(rows: List<JsonObject>): List<TorrentResult> {
        val byHash = LinkedHashMap<String, TorrentResult>()
        for (row in rows) {
            val result = toResult(row) ?: continue
            byHash.putIfAbsent(result.infoHash, result)
        }
        return byHash.values.toList()
    }

    private fun toResult(obj: JsonObject): TorrentResult? {
        val hash = obj.string("hash")?.lowercase() ?: return null
        val name = obj.string("title") ?: obj.string("filename") ?: hash
        val magnet = obj.string("magnet_url") ?: buildMagnet(hash, name)
        val size = (obj["size_bytes"] as? JsonPrimitive)?.content?.toLongOrNull() ?: 0
        return TorrentResult(
            infoHash = hash,
            name = name,
            sizeBytes = size,
            seeders = obj.int("seeds") ?: 0,
            leechers = obj.int("peers") ?: 0,
            source = id,
            magnet = magnet,
            added = obj.long("date_released_unix"),
        )
    }

    private fun showIdsOf(hits: List<JsonObject>): List<String> {
        val ids = ArrayList<String>()
        for (row in hits) {
            val id = row.string("imdb_id")?.trim().orEmpty()
            if (id.isEmpty() || id == "0" || id in ids) continue
            ids.add(id)
            if (ids.size == MAX_SHOWS) break
        }
        return ids
    }
}
