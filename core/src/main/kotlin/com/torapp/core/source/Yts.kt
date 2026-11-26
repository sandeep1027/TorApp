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
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject

class YtsSource(private val fetcher: HttpFetcher) : Source {
    override val id = SourceId.YTS
    override val label = "YTS"
    override val groups = setOf(SourceGroup.MOVIES)
    override val homepage = "https://yts.mx"
    override val reportsHealth = true

    private val hosts = listOf("yts.mx", "yts.am", "yts.rs")

    override suspend fun search(query: String): List<TorrentResult> {
        val q = query.trim()
        val params = buildList {
            add("limit" to "50")
            if (q.isNotEmpty()) add("query_term" to q) else add("sort_by" to "date_added")
        }
        var last: Throwable? = null
        for (host in hosts) {
            try {
                val url = "https://$host/api/v2/list_movies.json?${queryString(params)}"
                val res = fetcher.get(
                    url,
                    mapOf("User-Agent" to USER_AGENT, "Accept" to "application/json"),
                )
                if (res.ok) return mapMovies(res.body)
                last = HttpException(res.status, "YTS returned ${res.status}")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                last = e
            }
        }
        throw last ?: HttpException(0, "YTS unreachable")
    }

    private fun mapMovies(body: String): List<TorrentResult> {
        val root = lenientJson.parseToJsonElement(body).jsonObject
        val movies = root.obj("data")?.array("movies")?.jsonArray ?: return emptyList()
        val out = ArrayList<TorrentResult>()
        for (movieElement in movies) {
            val movie = movieElement.jsonObject
            val base = movie.string("title_long") ?: movie.string("title") ?: "Unknown"
            val date = movie.long("date_uploaded_unix")
            for (torrentElement in movie.array("torrents")?.jsonArray ?: emptyList()) {
                val torrent = torrentElement.jsonObject
                val hash = torrent.string("hash")?.lowercase() ?: continue
                val tag = listOfNotNull(torrent.string("quality"), torrent.string("type"))
                    .joinToString(" ")
                val name = if (tag.isNotEmpty()) "$base [$tag]" else base
                out.add(
                    TorrentResult(
                        infoHash = hash,
                        name = name,
                        sizeBytes = torrent.long("size_bytes") ?: 0,
                        seeders = torrent.int("seeds") ?: 0,
                        leechers = torrent.int("peers") ?: 0,
                        source = id,
                        magnet = buildMagnet(hash, name),
                        added = date,
                    ),
                )
            }
        }
        return out
    }
}
