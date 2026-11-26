package com.torapp.core.source

import com.torapp.core.model.SourceId
import com.torapp.core.model.TorrentResult
import com.torapp.core.net.HttpException
import com.torapp.core.net.HttpFetcher
import com.torapp.core.net.USER_AGENT
import com.torapp.core.net.percentEncode
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlin.coroutines.coroutineContext

fun unescapeEntities(value: String): String = value
    .replace(Regex("&#0?38;|&amp;"), "&")
    .replace(Regex("&#8211;|&#8212;"), "-")
    .replace(Regex("&#8217;|&#0?39;|&apos;"), "'")
    .replace(Regex("&#8220;|&#8221;|&quot;"), "\"")
    .replace("&lt;", "<")
    .replace("&gt;", ">")

private val ITEM = Regex("<item>")
private val MAGNET_HREF = Regex("href=\"(magnet:\\?xt=urn:btih:[^\"]+)\"", RegexOption.IGNORE_CASE)
private val INFO_HASH = Regex("urn:btih:([a-zA-Z0-9]+)")
private val TITLE = Regex("<title>(.*?)</title>", setOf(RegexOption.DOT_MATCHES_ALL))
private val PUB_DATE = Regex("<pubDate>(.*?)</pubDate>", setOf(RegexOption.DOT_MATCHES_ALL))

fun parseRssItems(xml: String, source: SourceId): List<TorrentResult> {
    val out = ArrayList<TorrentResult>()
    for (item in xml.split(ITEM).drop(1)) {
        val magnetMatch = MAGNET_HREF.find(item)?.groupValues?.get(1) ?: continue
        val magnet = unescapeEntities(magnetMatch)
        val hash = INFO_HASH.find(magnet)?.groupValues?.get(1)?.lowercase() ?: continue
        val name = unescapeEntities(TITLE.find(item)?.groupValues?.get(1) ?: "Unknown Title")
        val added = com.torapp.core.format.parseUnixSeconds(
            PUB_DATE.find(item)?.groupValues?.get(1),
        )
        out.add(
            TorrentResult(
                infoHash = hash,
                name = name,
                source = source,
                magnet = magnet,
                added = added,
            ),
        )
    }
    return out
}

private const val WP_FEED_PAGE_SIZE = 10
private const val FEED_DEPTH = 3

private fun feedUrl(base: String, query: String, page: Int): String {
    val q = query.trim()
    val first = if (q.isNotEmpty()) {
        "$base/?s=${percentEncode(q)}&feed=rss2&orderby=relevance"
    } else {
        "$base/feed/"
    }
    if (page <= 1) return first
    return first + if (q.isNotEmpty()) "&paged=$page" else "?paged=$page"
}

private suspend fun fetchFeedPage(
    fetcher: HttpFetcher,
    url: String,
    source: SourceId,
): String {
    val res = fetcher.get(url, mapOf("User-Agent" to USER_AGENT, "Accept" to "application/rss+xml"))
    if (!res.ok) throw HttpException(res.status, "$source feed returned ${res.status}")
    return res.body
}

/**
 * FitGirl and other WordPress sites expose search as an RSS feed. WordPress
 * sorts by date unless orderby=relevance is present, so an older exact match
 * can sink below pages of newer posts that merely mention the query.
 */
suspend fun fetchWordpressRss(
    fetcher: HttpFetcher,
    base: String,
    source: SourceId,
    query: String,
): List<TorrentResult> {
    val first = fetchFeedPage(fetcher, feedUrl(base, query, 1), source)
    val results = parseRssItems(first, source).toMutableList()
    if (first.split(ITEM).size - 1 < WP_FEED_PAGE_SIZE) return results

    val deeper = coroutineScope {
        (2..FEED_DEPTH).map { page ->
            async {
                try {
                    parseRssItems(fetchFeedPage(fetcher, feedUrl(base, query, page), source), source)
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    coroutineContext.ensureActive()
                    emptyList<TorrentResult>()
                }
            }
        }.let { jobs -> jobs.map { it.await() } }
    }
    val seen = results.mapTo(HashSet()) { it.infoHash }
    for (item in deeper.flatten()) {
        if (seen.add(item.infoHash)) results.add(item)
    }
    return results
}
