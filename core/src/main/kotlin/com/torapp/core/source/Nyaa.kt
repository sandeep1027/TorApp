package com.torapp.core.source

import com.torapp.core.format.parseSize
import com.torapp.core.format.parseUnixSeconds
import com.torapp.core.magnet.buildMagnet
import com.torapp.core.model.SourceGroup
import com.torapp.core.model.SourceId
import com.torapp.core.model.TorrentResult
import com.torapp.core.net.HttpException
import com.torapp.core.net.HttpFetcher
import com.torapp.core.net.USER_AGENT
import com.torapp.core.net.queryString

private const val BASE = "https://nyaa.si/"

class NyaaSource(private val fetcher: HttpFetcher) : Source {
    override val id = SourceId.NYAA
    override val label = "Nyaa"
    override val groups = setOf(SourceGroup.ANIME)
    override val homepage = "https://nyaa.si"
    override val reportsHealth = true

    override suspend fun search(query: String): List<TorrentResult> {
        val url = BASE + "?" + queryString(
            listOf(
                "page" to "rss",
                "q" to query.trim(),
                "c" to "0_0",
                "f" to "0",
            ),
        )
        val res = fetcher.get(url, mapOf("User-Agent" to USER_AGENT, "Accept" to "application/rss+xml"))
        if (!res.ok) throw HttpException(res.status, "Nyaa returned ${res.status}")
        val out = ArrayList<TorrentResult>()
        for (item in res.body.split("<item>").drop(1)) {
            val hash = tag(item, "nyaa:infoHash").lowercase()
            val name = unescapeEntities(tag(item, "title"))
            if (hash.isEmpty() || name.isEmpty()) continue
            out.add(
                TorrentResult(
                    infoHash = hash,
                    name = name,
                    sizeBytes = parseSize(tag(item, "nyaa:size")),
                    seeders = tag(item, "nyaa:seeders").toIntOrNull() ?: 0,
                    leechers = tag(item, "nyaa:leechers").toIntOrNull() ?: 0,
                    source = id,
                    magnet = buildMagnet(hash, name),
                    added = parseUnixSeconds(tag(item, "pubDate")),
                    // 1_x is anime and 4_x live action; the rest is not video.
                    videoCategory = tag(item, "nyaa:categoryId")
                        .let { it.startsWith("1_") || it.startsWith("4_") },
                ),
            )
        }
        return out
    }

    private fun tag(item: String, name: String): String {
        val regex = Regex(
            "<$name>(?:<!\\[CDATA\\[)?(.*?)(?:\\]\\]>)?</$name>",
            RegexOption.DOT_MATCHES_ALL,
        )
        return regex.find(item)?.groupValues?.get(1)?.trim() ?: ""
    }
}
