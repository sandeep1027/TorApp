package com.torapp.core

import com.torapp.core.transfer.Health
import com.torapp.core.transfer.Sample
import com.torapp.core.transfer.Stall
import com.torapp.core.transfer.StallWatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StallTest {
    private val watch = StallWatch(quietMillis = 100)

    private fun sample(
        downloaded: Long = 0,
        speed: Long = 0,
        peers: Int = 0,
        files: Boolean = true,
        state: String = "DOWNLOADING",
    ) = Sample(state, files, downloaded, speed, peers)

    @Test
    fun movingDownloadsNeedNoExplanation() {
        assertNull(watch.observe("a", 0, sample(downloaded = 10, speed = 5, peers = 2)))
        assertNull(watch.observe("a", 500, sample(downloaded = 20, speed = 5, peers = 2)))
        // A short pause is not yet a problem.
        assertNull(watch.observe("a", 550, sample(downloaded = 20, peers = 2)))
    }

    @Test
    fun quietDownloadsSayWhy() {
        watch.observe("a", 0, sample(downloaded = 10))
        assertEquals(Health(Stall.NO_PEERS, true), watch.observe("a", 100, sample(downloaded = 10)))
        assertEquals(
            Health(Stall.NO_DATA, true),
            watch.observe("a", 200, sample(downloaded = 10, peers = 3)),
        )
        // Anything arriving clears it.
        assertNull(watch.observe("a", 300, sample(downloaded = 11, peers = 3)))
    }

    @Test
    fun fileListIsExplainedAtOnceAndBecomesStuck() {
        assertEquals(
            Health(Stall.FINDING_FILE_LIST, false),
            watch.observe("a", 0, sample(files = false)),
        )
        assertEquals(
            Health(Stall.GETTING_FILE_LIST, true),
            watch.observe("a", 150, sample(files = false, peers = 1)),
        )
    }

    @Test
    fun checkingIsNeverStuckAndRestartsTheWait() {
        watch.observe("a", 0, sample())
        assertEquals(
            Health(Stall.CHECKING, false),
            watch.observe("a", 1_000, sample(state = "CHECKING_FILES")),
        )
        assertNull(watch.observe("a", 1_050, sample()))
    }

    @Test
    fun missingFromTheEngine() {
        assertNull(watch.observe("a", 0, null))
        assertEquals(Health(Stall.NOT_RUNNING, true), watch.observe("a", 100, null))
        watch.forget("a")
        assertNull(watch.observe("a", 200, null))
    }
}
