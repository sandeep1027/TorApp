package com.torapp.core

import com.torapp.core.model.SourceId
import com.torapp.core.model.TorrentResult
import com.torapp.core.model.isWatchable
import com.torapp.core.search.bestMatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BestMatchTest {
    private fun result(
        name: String,
        seeders: Int,
        source: SourceId = SourceId.TPB_MOVIES,
        size: Long = 2_000_000_000,
        video: Boolean? = null,
    ) = TorrentResult(
        infoHash = name.hashCode().toString(),
        name = name,
        sizeBytes = size,
        seeders = seeders,
        source = source,
        magnet = "magnet:?xt=urn:btih:x",
        videoCategory = video,
    )

    private fun best(query: String, vararg results: TorrentResult) =
        bestMatch(results.toList(), query)?.name

    @Test
    fun prefersFullHdWithAHealthySwarm() {
        assertEquals(
            "Sintel 2010 1080p",
            best(
                "sintel",
                result("Sintel 2010 720p", 900),
                result("Sintel 2010 1080p", 40),
                result("Sintel 2010 2160p", 300),
            ),
        )
        // A nearly dead 1080p copy loses to a healthy smaller one.
        assertEquals(
            "Sintel 2010 720p",
            best("sintel", result("Sintel 2010 720p", 50), result("Sintel 2010 1080p", 2)),
        )
    }

    @Test
    fun leavesOutCinemaCopiesDeadOnesAndOtherTitles() {
        assertNull(
            best(
                "sintel",
                result("Sintel 2010 1080p HDCAM", 999),
                result("Sintel.2010.TS.x264", 999),
                result("Sintel 2010 1080p", 0),
                result("Big Buck Bunny 1080p", 999),
                result("Sintel Game 1080p", 999, SourceId.FITGIRL),
            ),
        )
        assertNull(best("   ", result("Sintel 1080p", 5)))
    }

    @Test
    fun exactTitleBeatsALongerOne() {
        assertEquals(
            "The Bear S01E01 720p",
            best(
                "the bear",
                result("The Bear Facts S01E01 1080p", 500),
                result("The Bear S01E01 720p", 20),
            ),
        )
    }

    @Test
    fun animeIsWatchableOnlyInVideoCategories() {
        assertTrue(result("Show - 01", 1, SourceId.SUBSPLEASE).isWatchable)
        assertTrue(result("Show - 01", 1, SourceId.NYAA, video = true).isWatchable)
        assertEquals(false, result("Show vol 1", 1, SourceId.NYAA, video = false).isWatchable)
        assertEquals(false, result("Show vol 1", 1, SourceId.NYAA).isWatchable)
    }
}
