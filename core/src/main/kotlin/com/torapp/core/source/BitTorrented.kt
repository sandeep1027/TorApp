package com.torapp.core.source

import com.torapp.core.format.parseUnixSeconds
import com.torapp.core.magnet.buildMagnet
import com.torapp.core.model.SourceGroup
import com.torapp.core.model.SourceId
import com.torapp.core.model.TorrentResult
import com.torapp.core.net.HttpException
import com.torapp.core.net.HttpFetcher
import com.torapp.core.net.USER_AGENT
import com.torapp.core.net.queryString
import kotlinx.serialization.json.JsonObject

private const val BASE = "https://bittorrented.com"
private const val MIN_QUERY = 3

class BitTorrentedSource(private val fetcher: HttpFetcher) : Source {
    override val id = SourceId.BITTORRENTED
    override val label = "BitTorrented"
    override val groups = setOf(SourceGroup.MOVIES, SourceGroup.TV)
    override val homepage = BASE
    override val reportsHealth = true

    override suspend fun search(query: String): List<TorrentResult> {
        val q = query.trim()
        if (q.length < MIN_QUERY) return emptyList()
        val url = "$BASE/api/search/torrents?" + queryString(
            listOf(
                "q" to q,
                "type" to "video",
                "limit" to "50",
                "sortBy" to "seeders",
                "sortOrder" to "desc",
            ),
        )
        val res = fetcher.get(
            url,
            mapOf("User-Agent" to USER_AGENT, "Accept" to "application/json"),
        )
        if (!res.ok) throw HttpException(res.status, "BitTorrented returned ${res.status}")
        val root = lenientJson.parseToJsonElement(res.body) as? JsonObject ?: return emptyList()
        val results = root.array("results") ?: return emptyList()
        val out = ArrayList<TorrentResult>()
        for (element in results) {
            val row = element as? JsonObject ?: continue
            val hash = row.string("torrent_infohash")?.lowercase() ?: continue
            if (!Regex("^[a-f0-9]{40}$").matches(hash)) continue
            val name = row.string("torrent_name") ?: hash
            out.add(
                TorrentResult(
                    infoHash = hash,
                    name = name,
                    sizeBytes = row.long("torrent_total_size") ?: 0,
                    seeders = row.int("torrent_seeders") ?: 0,
                    leechers = row.int("torrent_leechers") ?: 0,
                    numFiles = row.int("torrent_file_count"),
                    source = id,
                    magnet = buildMagnet(hash, name),
                    added = parseUnixSeconds(row.string("torrent_created_at")),
                ),
            )
        }
        return out
    }
}
