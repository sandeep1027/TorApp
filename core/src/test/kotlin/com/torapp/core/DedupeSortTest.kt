package com.torapp.core

import com.torapp.core.magnet.buildMagnet
import com.torapp.core.magnet.trackersOf
import com.torapp.core.model.SourceId
import com.torapp.core.model.TorrentResult
import com.torapp.core.search.SortDir
import com.torapp.core.search.SortField
import com.torapp.core.search.SortState
import com.torapp.core.search.defaultOrder
import com.torapp.core.search.dedupeResults
import com.torapp.core.search.filterResults
import com.torapp.core.search.nextSort
import com.torapp.core.search.sortResults
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private fun result(
    hash: String,
    seeders: Int,
    size: Long = 0,
    source: SourceId = SourceId.YTS,
    name: String = hash,
    added: Long? = null,
    trackers: List<String> = emptyList(),
) = TorrentResult(
    infoHash = hash,
    name = name,
    sizeBytes = size,
    seeders = seeders,
    leechers = 0,
    source = source,
    magnet = buildMagnet(hash, name, trackers),
    added = added,
)

class DedupeSortTest {
    @Test
    fun dedupeKeepsHealthiestRowAndFoldsTrackers() {
        val a = result("a".repeat(40), 5, trackers = listOf("udp://one:1/announce"))
        val b = result("a".repeat(40), 50, trackers = listOf("udp://two:2/announce"))
        val merged = dedupeResults(listOf(a, b))
        assertEquals(1, merged.size)
        assertEquals(50, merged.first().seeders)
        val trackers = trackersOf(merged.first().magnet)
        assertTrue(trackers.contains("udp://one:1/announce"))
        assertTrue(trackers.contains("udp://two:2/announce"))
    }

    @Test
    fun defaultOrderPutsSeedersFirstThenNewest() {
        val old = result("a".repeat(40), 10, added = 100)
        val new = result("b".repeat(40), 10, added = 200)
        val dead = result("c".repeat(40), 0, added = 300)
        val ordered = defaultOrder(listOf(old, dead, new))
        assertEquals(listOf(new, old, dead), ordered)
    }

    @Test
    fun sortCycleReturnsToDefault() {
        var sort: SortState? = null
        repeat(com.torapp.core.search.SORT_CYCLE.size) { sort = nextSort(sort) }
        assertNull(sort)
    }

    @Test
    fun sortBySizeAndSeeders() {
        val small = result("a".repeat(40), 1, size = 10)
        val big = result("b".repeat(40), 9, size = 1000)
        assertEquals(
            listOf(big, small),
            sortResults(listOf(small, big), SortState(SortField.SIZE, SortDir.DESC)),
        )
        assertEquals(
            listOf(big, small),
            sortResults(listOf(small, big), SortState(SortField.SEEDERS, SortDir.DESC)),
        )
    }

    @Test
    fun hideDeadOnlyJudgesSourcesThatReportHealth() {
        val dead = result("a".repeat(40), 0, source = SourceId.YTS)
        val unknown = result("b".repeat(40), 0, source = SourceId.FITGIRL)
        val alive = result("c".repeat(40), 1, source = SourceId.YTS)
        val filtered = filterResults(
            listOf(dead, unknown, alive),
            hideDead = true,
            reportsHealth = { it != SourceId.FITGIRL },
        )
        assertEquals(listOf(unknown, alive).map { it.infoHash }.toSet(), filtered.map { it.infoHash }.toSet())
    }

    @Test
    fun textFilterRequiresEveryTokenAndScoresExactPhraseHigher() {
        val exact = result("a".repeat(40), 1, name = "The Matrix 1999")
        val loose = result("b".repeat(40), 1, name = "Matrix Reloaded The")
        val miss = result("c".repeat(40), 1, name = "Unrelated")
        val filtered = filterResults(listOf(loose, miss, exact), hideDead = false, textFilter = "the matrix")
        assertEquals(listOf(exact.infoHash, loose.infoHash), filtered.map { it.infoHash })
    }
}
