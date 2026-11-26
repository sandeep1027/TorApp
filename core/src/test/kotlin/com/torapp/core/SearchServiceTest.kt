package com.torapp.core

import com.torapp.core.magnet.buildMagnet
import com.torapp.core.model.SearchCategory
import com.torapp.core.model.SourceGroup
import com.torapp.core.model.SourceId
import com.torapp.core.model.TorrentResult
import com.torapp.core.net.HttpException
import com.torapp.core.search.SearchService
import com.torapp.core.source.Source
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private class FakeSource(
    override val id: SourceId,
    override val groups: Set<SourceGroup> = setOf(SourceGroup.MOVIES),
    private val results: List<TorrentResult> = emptyList(),
    private val delayMs: Long = 0,
    private val failure: Throwable? = null,
) : Source {
    override val label = id.key
    override val homepage = "https://example.invalid"
    override val reportsHealth = true

    override suspend fun search(query: String): List<TorrentResult> {
        if (delayMs > 0) delay(delayMs)
        failure?.let { throw it }
        return results
    }
}

private fun torrent(
    hash: String,
    seeders: Int,
    source: SourceId,
    trackers: List<String> = emptyList(),
) = TorrentResult(
    infoHash = hash,
    name = "Result $hash",
    seeders = seeders,
    source = source,
    magnet = buildMagnet(hash, "Result $hash", trackers),
)

class SearchServiceTest {
    @Test
    fun mergesSourcesAndDedupesByInfoHash() = runTest {
        val hash = "a".repeat(40)
        val service = SearchService(
            listOf(
                FakeSource(
                    SourceId.YTS,
                    results = listOf(torrent(hash, 5, SourceId.YTS, listOf("udp://one:1/announce"))),
                ),
                FakeSource(
                    SourceId.BITTORRENTED,
                    groups = setOf(SourceGroup.MOVIES, SourceGroup.TV),
                    results = listOf(torrent(hash, 50, SourceId.BITTORRENTED, listOf("udp://two:2/announce"))),
                ),
            ),
        )
        val execution = service.search("movie")
        assertEquals(1, execution.document.count)
        assertEquals(50, execution.document.results.first().seeders)
        assertTrue(execution.document.results.first().magnet.contains("one"))
        assertTrue(execution.document.results.first().magnet.contains("two"))
        assertEquals(0, execution.exitCode)
    }

    @Test
    fun categorySelectsOnlyMatchingSources() = runTest {
        val service = SearchService(
            listOf(
                FakeSource(SourceId.YTS, results = listOf(torrent("a".repeat(40), 1, SourceId.YTS))),
                FakeSource(
                    SourceId.NYAA,
                    groups = setOf(SourceGroup.ANIME),
                    results = listOf(torrent("b".repeat(40), 1, SourceId.NYAA)),
                ),
            ),
        )
        val execution = service.search("x", SearchCategory.ANIME)
        assertEquals(setOf(SourceId.NYAA), execution.document.sources.keys)
        assertEquals(1, execution.document.count)
    }

    @Test
    fun timeoutIsReportedPerSourceAndOthersSurvive() = runTest {
        val service = SearchService(
            listOf(
                FakeSource(SourceId.YTS, results = listOf(torrent("a".repeat(40), 1, SourceId.YTS))),
                FakeSource(SourceId.BITTORRENTED, delayMs = 5_000),
            ),
        )
        val execution = service.search("x", timeoutMs = 50)
        assertEquals("timeout", execution.document.sources[SourceId.BITTORRENTED]?.code)
        assertEquals(1, execution.document.count)
        assertEquals(0, execution.exitCode)
    }

    @Test
    fun httpFailureCarriesItsStatusCode() = runTest {
        val service = SearchService(
            listOf(
                FakeSource(SourceId.YTS, failure = HttpException(503, "down")),
                FakeSource(SourceId.BITTORRENTED, failure = IllegalStateException("boom")),
            ),
        )
        val execution = service.search("x")
        assertEquals("HTTP 503", execution.document.sources[SourceId.YTS]?.code)
        assertEquals("no response", execution.document.sources[SourceId.BITTORRENTED]?.code)
        assertEquals(1, execution.exitCode)
    }
}
