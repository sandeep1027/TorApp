package com.torapp.core

import com.torapp.core.model.SourceId
import com.torapp.core.net.HttpFetcher
import com.torapp.core.net.HttpResponse
import com.torapp.core.source.BitTorrentedSource
import com.torapp.core.source.EztvSource
import com.torapp.core.source.FitGirlSource
import com.torapp.core.source.NyaaSource
import com.torapp.core.source.PirateBaySource
import com.torapp.core.source.SubsPleaseSource
import com.torapp.core.source.YtsSource
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private class FakeFetcher(
    private val handler: suspend (String) -> HttpResponse,
) : HttpFetcher {
    override suspend fun get(url: String, headers: Map<String, String>): HttpResponse = handler(url)
}

private fun body(text: String) = HttpResponse(200, text)

private const val H1 = "1111111111111111111111111111111111111111"
private const val H2 = "2222222222222222222222222222222222222222"

class SourceParsersTest {
    @Test
    fun ytsMapsQualityVariants() = runTest {
        val json = """
            {"data":{"movies":[{"title_long":"Movie (2020)","date_uploaded_unix":1600000000,
            "torrents":[{"hash":"$H1","quality":"1080p","type":"bluray",
            "size_bytes":123456,"seeds":42,"peers":7}]}]}}
        """.trimIndent()
        val results = YtsSource(FakeFetcher { body(json) }).search("movie")
        assertEquals(1, results.size)
        val result = results.first()
        assertEquals(H1, result.infoHash)
        assertEquals("Movie (2020) [1080p bluray]", result.name)
        assertEquals(123456, result.sizeBytes)
        assertEquals(42, result.seeders)
        assertEquals(1600000000L, result.added)
    }

    @Test
    fun pirateBayFiltersCategoryAndSkipsSentinel() = runTest {
        val json = """
            [{"id":"1","name":"A Movie","info_hash":"$H1","seeders":"12","leechers":"3",
            "num_files":"4","size":"1000","added":"1600000000","category":"207"},
            {"id":"2","name":"A Show","info_hash":"$H2","seeders":"9","leechers":"1",
            "num_files":"2","size":"2000","added":"1600000000","category":"205"}]
        """.trimIndent()
        val results = PirateBaySource.movies(FakeFetcher { body(json) }).search("movie")
        assertEquals(1, results.size)
        assertEquals("A Movie", results.first().name)
        assertEquals(12, results.first().seeders)

        val sentinel = PirateBaySource.movies(
            FakeFetcher { url ->
                if (url.contains("cat=0")) body("[]") else body("""[{"id":"0"}]""")
            },
        ).search("nothing")
        assertTrue(sentinel.isEmpty())
    }

    @Test
    fun eztvEmptyQueryReadsLatestPage() = runTest {
        val json = """
            {"torrents":[{"title":"Show S01E01 1080p","hash":"$H1",
            "magnet_url":"magnet:?xt=urn:btih:$H1","seeds":30,"peers":2,
            "size_bytes":"1500000000","date_released_unix":1600000000}]}
        """.trimIndent()
        val results = EztvSource(FakeFetcher { body(json) }).search("")
        assertEquals(1, results.size)
        assertEquals(30, results.first().seeders)
        assertEquals(1_500_000_000L, results.first().sizeBytes)
    }

    @Test
    fun nyaaParsesRss() = runTest {
        val xml = """
            <rss><channel><item>
            <title>Anime - 01 [1080p]</title>
            <nyaa:infoHash>$H1</nyaa:infoHash>
            <nyaa:seeders>15</nyaa:seeders>
            <nyaa:leechers>2</nyaa:leechers>
            <nyaa:size>1.5 GiB</nyaa:size>
            <pubDate>Mon, 01 Jan 2024 00:00:00 +0000</pubDate>
            </item></channel></rss>
        """.trimIndent()
        val results = NyaaSource(FakeFetcher { body(xml) }).search("anime")
        assertEquals(1, results.size)
        assertEquals(15, results.first().seeders)
        assertTrue(results.first().sizeBytes in 1_600_000_000L..1_620_000_000L)
        assertEquals(1_704_067_200L, results.first().added)
    }

    @Test
    fun subsPleasePicksHighestAvailableResolution() = runTest {
        val json = """
            {"show1":{"show":"Anime","episode":"01","release_date":"2024-01-02 03:04:05",
            "downloads":[
              {"res":"720","magnet":"magnet:?xt=urn:btih:$H1&xl=100"},
              {"res":"1080","magnet":"magnet:?xt=urn:btih:$H2&xl=200"}
            ]}}
        """.trimIndent()
        val results = SubsPleaseSource(FakeFetcher { body(json) }).search("anime")
        assertEquals(1, results.size)
        assertEquals(H2, results.first().infoHash)
        assertEquals(200, results.first().sizeBytes)
        assertTrue(results.first().name.endsWith("[1080p]"))
    }

    @Test
    fun bitTorrentedMapsResultsAndRejectsShortQueries() = runTest {
        val json = """
            {"results":[{"torrent_infohash":"$H1","torrent_name":"Movie 2024",
            "torrent_total_size":999,"torrent_seeders":8,"torrent_leechers":1,
            "torrent_file_count":3,"torrent_created_at":"2024-01-01T00:00:00Z"}]}
        """.trimIndent()
        val source = BitTorrentedSource(FakeFetcher { body(json) })
        assertEquals(0, source.search("ab").size)
        val results = source.search("movie")
        assertEquals(1, results.size)
        assertEquals(8, results.first().seeders)
        assertEquals(3, results.first().numFiles)
        assertEquals(1_704_067_200L, results.first().added)
    }

    @Test
    fun fitGirlParsesWordpressFeed() = runTest {
        val xml = """
            <rss><channel><item>
            <title>Game Repack</title>
            <link>https://fitgirl-repacks.site/game/</link>
            <pubDate>Mon, 01 Jan 2024 00:00:00 +0000</pubDate>
            <description><a href="magnet:?xt=urn:btih:$H1&dn=game">magnet</a></description>
            </item></channel></rss>
        """.trimIndent()
        val results = FitGirlSource(FakeFetcher { body(xml) }).search("game")
        assertEquals(1, results.size)
        assertEquals(H1, results.first().infoHash)
        assertEquals("Game Repack", results.first().name)
        assertEquals(SourceId.FITGIRL, results.first().source)
    }
}
