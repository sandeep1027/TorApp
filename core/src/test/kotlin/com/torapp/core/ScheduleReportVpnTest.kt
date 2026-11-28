package com.torapp.core

import com.torapp.core.media.TmdbClient
import com.torapp.core.net.HttpFetcher
import com.torapp.core.net.HttpResponse
import com.torapp.core.net.interfaceSettings
import com.torapp.core.report.redactReport
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScheduleReportVpnTest {
    private class Pages(private val pages: Map<String, String>) : HttpFetcher {
        val asked = mutableListOf<String>()

        override suspend fun get(url: String, headers: Map<String, String>): HttpResponse {
            asked += url
            val path = url.removePrefix("https://api.themoviedb.org/3").substringBefore('?')
            return HttpResponse(200, pages.getValue(path))
        }
    }

    @Test
    fun upcomingEpisodes() = runBlocking {
        val fetcher = Pages(
            mapOf(
                "/search/tv" to
                    """{"results":[{"id":1,"name":"The Bear Facts"},{"id":2,"name":"The Bear"}]}""",
                "/tv/2" to
                    """{"name":"The Bear","status":"Returning Series",
                    "next_episode_to_air":{"season_number":4,"air_date":"2026-12-03"},
                    "last_episode_to_air":{"season_number":4,"air_date":"2026-11-26"}}""",
                "/tv/2/season/4" to
                    """{"episodes":[
                    {"season_number":4,"episode_number":1,"name":"Old","air_date":"2026-11-01"},
                    {"season_number":4,"episode_number":3,"name":"Next","air_date":"2026-12-03"},
                    {"season_number":4,"episode_number":2,"name":"Last","air_date":"2026-11-26"},
                    {"season_number":4,"episode_number":4,"name":"Undated","air_date":null}]}""",
            ),
        )
        val show = TmdbClient(fetcher).schedule("the bear", "2026-11-21", "key")!!
        assertEquals("Returning Series", show.status)
        assertEquals(listOf(2, 3), show.episodes.map { it.episode })
        assertTrue(fetcher.asked.all { "api_key=key" in it })
    }

    @Test
    fun endedSeriesAsksForNoSeason() = runBlocking {
        val fetcher = Pages(
            mapOf(
                "/search/tv" to """{"results":[{"id":5,"name":"Done"}]}""",
                "/tv/5" to
                    """{"name":"Done","status":"Ended","next_episode_to_air":null,
                    "last_episode_to_air":{"season_number":8,"air_date":"2019-05-19"}}""",
            ),
        )
        val show = TmdbClient(fetcher).schedule("Done", "2026-11-21", "key")!!
        assertTrue(show.episodes.isEmpty())
        assertEquals(2, fetcher.asked.size)
    }

    @Test
    fun unknownSeries() = runBlocking {
        val fetcher = Pages(mapOf("/search/tv" to """{"results":[]}"""))
        assertNull(TmdbClient(fetcher).schedule("Nothing", "2026-11-21", "key"))
    }

    @Test
    fun reportsLoseWhatIdentifies() {
        val report = redactReport(
            """
            java.io.FileNotFoundException: /storage/emulated/0/Download/My Film (2020).mkv: open failed
            magnet:?xt=urn:btih:0123456789abcdef0123456789abcdef01234567&dn=My+Film
            GET https://api.example.org/search?q=secret&api_key=abc123 from 192.168.1.20
            hash 0123456789abcdef0123456789abcdef01234567 mail someone@example.com
                at com.torapp.data.DownloadRepository.updateDirectProgress(DownloadRepository.kt:1311)
            """.trimIndent(),
        )
        listOf("My Film", "0123456789abcdef", "secret", "abc123", "192.168", "someone@").forEach {
            assertFalse(it, it in report)
        }
        assertTrue("https://api.example.org/<removed>" in report)
        assertTrue("<path removed>: open failed" in report)
        assertTrue("updateDirectProgress(DownloadRepository.kt:1311)" in report)
    }

    @Test
    fun vpnInterfaces() {
        val bound = interfaceSettings(listOf("10.8.0.2", "fd00::2", "fe80::1%tun0"))
        assertEquals("10.8.0.2:6881,[fd00::2]:6881", bound.listen)
        assertEquals("10.8.0.2,fd00::2", bound.outgoing)
        val blocked = interfaceSettings(emptyList())
        assertEquals("", blocked.listen)
        assertEquals("127.0.0.1", blocked.outgoing)
    }
}
