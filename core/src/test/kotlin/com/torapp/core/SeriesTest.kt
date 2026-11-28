package com.torapp.core

import com.torapp.core.media.LibraryFile
import com.torapp.core.media.episodeMarker
import com.torapp.core.media.episodeOrder
import com.torapp.core.media.groupShows
import com.torapp.core.media.parseTmdbSearch
import com.torapp.core.media.pickNewEpisodes
import com.torapp.core.model.SourceId
import com.torapp.core.model.TorrentResult
import com.torapp.core.update.chooseApk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SeriesTest {
    private fun result(name: String, seeders: Int) = TorrentResult(
        infoHash = name,
        name = name,
        seeders = seeders,
        source = SourceId.entries.first(),
        magnet = "magnet:?xt=urn:btih:$name",
    )

    @Test
    fun followingPicksTheBestReleaseOfEachNewEpisode() {
        val results = listOf(
            result("The.Bear.S03E02.720p", 5),
            result("The.Bear.S03E03.720p", 5),
            result("The.Bear.S03E03.1080p", 50),
            result("The.Bear.S03E04.1080p", 9),
            result("The.Bear.Season.3.Complete", 900),
            result("Another.Show.S09E09", 900),
        )
        val picked = pickNewEpisodes(
            results,
            seriesKey = "the bear",
            after = episodeOrder(3, 2),
            taken = setOf(episodeMarker(episodeOrder(3, 4))),
        )
        assertEquals(listOf("The.Bear.S03E03.1080p"), picked.map { it.second.name })
    }

    @Test
    fun libraryGroupsEpisodesAndLeavesFilms() {
        val (shows, other) = groupShows(
            listOf(
                LibraryFile("a", "Severance Season 1", "/d/S/Severance.S01E02.mkv"),
                LibraryFile("a", "Severance Season 1", "/d/S/Severance.S01E01.mkv"),
                LibraryFile("b", "Severance S02E01 1080p", "/d/S02E01.mkv"),
                LibraryFile("c", "Heat 1995 1080p", "/d/Heat.1995.mkv"),
            ),
        )
        assertEquals(listOf("Severance"), shows.map { it.title })
        assertEquals(listOf(1 to 1, 1 to 2, 2 to 1), shows[0].episodes.map { it.season to it.episode })
        assertEquals(listOf("c"), other.map { it.itemId })
    }

    @Test
    fun readsTheFirstTmdbResult() {
        val info = parseTmdbSearch(
            """{"page":1,"results":[{"name":"Breaking Bad","first_air_date":"2008-01-20",
               "overview":"A teacher.","vote_average":8.9,"poster_path":"/p.jpg"}]}""",
        )!!
        assertEquals("Breaking Bad", info.title)
        assertEquals("2008", info.year)
        assertEquals("https://image.tmdb.org/t/p/w342/p.jpg", info.posterUrl)
        assertNull(parseTmdbSearch("""{"results":[]}"""))
    }

    @Test
    fun updatePicksTheApkForThisDevice() {
        val names = listOf("app-x86_64-release.apk", "app-universal-release.apk", "app-arm64-v8a-release.apk")
        assertEquals("app-arm64-v8a-release.apk", chooseApk(names, listOf("arm64-v8a")))
        assertEquals("app-universal-release.apk", chooseApk(names, listOf("armeabi-v7a")))
        assertEquals("app-x86_64-release.apk", chooseApk(names, listOf("x86_64", "x86")))
        assertNull(chooseApk(listOf("app-x86_64.apk"), listOf("x86")))
    }
}
