package com.torapp.core.source

import com.torapp.core.magnet.buildMagnet
import com.torapp.core.model.SourceGroup
import com.torapp.core.model.SourceId
import com.torapp.core.model.TorrentResult
import com.torapp.core.net.HttpException
import com.torapp.core.net.HttpFetcher
import com.torapp.core.net.USER_AGENT
import com.torapp.core.net.percentEncode
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject

private const val API = "https://apibay.org"
private val MOVIE_CATS = setOf(201, 202, 207, 209)
private val TV_CATS = setOf(205, 208)
private const val ZERO_HASH = "0000000000000000000000000000000000000000"

class PirateBaySource(
    private val fetcher: HttpFetcher,
    override val id: SourceId,
    private val categories: Set<Int>,
    private val browseUrl: String,
) : Source {
    override val label = "TPB"
    override val groups = when (id) {
        SourceId.TPB_TV -> setOf(SourceGroup.TV)
        else -> setOf(SourceGroup.MOVIES)
    }
    override val homepage = "https://thepiratebay.org"
    override val reportsHealth = true

    override suspend fun search(query: String): List<TorrentResult> {
        val q = query.trim()
        val items = if (q.isNotEmpty()) searchItems(q) else fetchItems(browseUrl)
        val out = ArrayList<TorrentResult>()
        for (item in items) {
            val obj = item.jsonObject
            if (q.isNotEmpty() && (obj.int("category") ?: -1) !in categories) continue
            toResult(obj)?.let(out::add)
        }
        return out
    }

    private suspend fun fetchItems(url: String): List<kotlinx.serialization.json.JsonElement> {
        val res = fetcher.get(url, mapOf("User-Agent" to USER_AGENT, "Accept" to "application/json"))
        if (!res.ok) throw HttpException(res.status, "Pirate Bay returned ${res.status}")
        return runCatching {
            lenientJson.parseToJsonElement(res.body).jsonArray.toList()
        }.getOrDefault(emptyList())
    }

    // apibay answers an empty search with one placeholder row instead of [].
    private fun isNoResultsSentinel(items: List<kotlinx.serialization.json.JsonElement>): Boolean =
        items.size == 1 && items.first().jsonObject.string("id") == "0"

    private suspend fun searchItems(q: String): List<kotlinx.serialization.json.JsonElement> {
        val first = fetchItems("$API/q.php?q=${percentEncode(q)}")
        if (!isNoResultsSentinel(first)) return first
        return fetchItems("$API/q.php?q=${percentEncode(q)}&cat=0")
    }

    private fun toResult(obj: kotlinx.serialization.json.JsonObject): TorrentResult? {
        val hash = obj.string("info_hash")?.lowercase() ?: return null
        if (hash == ZERO_HASH || obj.string("id") == "0") return null
        val name = obj.string("name") ?: "Unknown"
        val numFiles = obj.int("num_files")?.takeIf { it > 0 }
        return TorrentResult(
            infoHash = hash,
            name = name,
            sizeBytes = obj.long("size") ?: 0,
            seeders = obj.int("seeders") ?: 0,
            leechers = obj.int("leechers") ?: 0,
            numFiles = numFiles,
            source = id,
            magnet = buildMagnet(hash, name),
            added = obj.long("added"),
        )
    }

    companion object {
        fun movies(fetcher: HttpFetcher) = PirateBaySource(
            fetcher,
            SourceId.TPB_MOVIES,
            MOVIE_CATS,
            "$API/precompiled/data_top100_207.json",
        )

        fun tv(fetcher: HttpFetcher) = PirateBaySource(
            fetcher,
            SourceId.TPB_TV,
            TV_CATS,
            "$API/precompiled/data_top100_208.json",
        )
    }
}
