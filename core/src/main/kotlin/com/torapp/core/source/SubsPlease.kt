package com.torapp.core.source

import com.torapp.core.format.parseUnixSeconds
import com.torapp.core.magnet.parseMagnet
import com.torapp.core.model.SourceGroup
import com.torapp.core.model.SourceId
import com.torapp.core.model.TorrentResult
import com.torapp.core.net.HttpException
import com.torapp.core.net.HttpFetcher
import com.torapp.core.net.USER_AGENT
import com.torapp.core.net.queryString
import kotlinx.serialization.json.JsonObject

private const val API = "https://subsplease.org/api/"
private val RES_PREFERENCE = listOf("1080", "720", "480")

class SubsPleaseSource(private val fetcher: HttpFetcher) : Source {
    override val id = SourceId.SUBSPLEASE
    override val label = "SubsPlease"
    override val groups = setOf(SourceGroup.ANIME)
    override val homepage = "https://subsplease.org"
    override val reportsHealth = false

    override suspend fun search(query: String): List<TorrentResult> {
        val q = query.trim()
        val params = buildList {
            add("tz" to "UTC")
            if (q.isNotEmpty()) {
                add("f" to "search")
                add("s" to q)
            } else {
                add("f" to "latest")
            }
        }
        val res = fetcher.get(
            "$API?${queryString(params)}",
            mapOf("User-Agent" to USER_AGENT, "Accept" to "application/json"),
        )
        if (!res.ok) throw HttpException(res.status, "SubsPlease returned ${res.status}")
        val root = lenientJson.parseToJsonElement(res.body) as? JsonObject ?: return emptyList()

        val out = ArrayList<TorrentResult>()
        for (entryElement in root.values) {
            val entry = entryElement as? JsonObject ?: continue
            val downloads = entry.array("downloads") ?: continue
            val best = pickBest(downloads.mapNotNull { it as? JsonObject }) ?: continue
            val magnet = best.string("magnet") ?: continue
            val parsed = parseMagnet(magnet) ?: continue
            val show = entry.string("show") ?: "Unknown"
            val episode = entry.string("episode")?.let { " - $it" }.orEmpty()
            val resolution = best.string("res") ?: "?"
            val size = Regex("[?&]xl=(\\d+)").find(magnet)?.groupValues?.get(1)?.toLongOrNull() ?: 0
            out.add(
                TorrentResult(
                    infoHash = parsed.infoHash,
                    name = "$show$episode [$resolution" + "p]",
                    sizeBytes = size,
                    seeders = 0,
                    leechers = 0,
                    source = id,
                    magnet = parsed.magnet,
                    added = parseUnixSeconds(entry.string("release_date")),
                ),
            )
        }
        return out
    }

    private fun pickBest(downloads: List<JsonObject>): JsonObject? {
        for (res in RES_PREFERENCE) {
            downloads.firstOrNull {
                it.string("res") == res && !it.string("magnet").isNullOrEmpty()
            }?.let { return it }
        }
        return downloads.firstOrNull { !it.string("magnet").isNullOrEmpty() }
    }
}
