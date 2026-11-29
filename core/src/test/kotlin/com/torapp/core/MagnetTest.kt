package com.torapp.core

import com.torapp.core.magnet.withoutTlsAddresses
import com.torapp.core.magnet.needsTls
import com.torapp.core.magnet.DEFAULT_TRACKERS
import com.torapp.core.magnet.buildMagnet
import com.torapp.core.magnet.isInfoHash
import com.torapp.core.magnet.mergeMagnetTrackers
import com.torapp.core.magnet.normalizeInfoHash
import com.torapp.core.magnet.parseInput
import com.torapp.core.magnet.parseMagnet
import com.torapp.core.magnet.trackersOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private const val HASH = "0123456789abcdef0123456789abcdef01234567"

class MagnetTest {
    @Test
    fun buildMagnetCarriesNameAndDefaultTrackers() {
        val magnet = buildMagnet(HASH, "Some Movie (2024)")
        assertTrue(magnet.startsWith("magnet:?xt=urn:btih:$HASH"))
        assertTrue(magnet.contains("dn=Some%20Movie%20%282024%29"))
        val trackers = trackersOf(magnet)
        assertEquals(DEFAULT_TRACKERS.size, trackers.size)
        assertEquals(DEFAULT_TRACKERS.toSet(), trackers.toSet())
    }

    @Test
    fun extraTrackersComeFirstAndDedupe() {
        val magnet = buildMagnet(HASH, "x", listOf("udp://custom:1/announce", DEFAULT_TRACKERS[0]))
        val trackers = trackersOf(magnet)
        assertEquals("udp://custom:1/announce", trackers.first())
        assertEquals(DEFAULT_TRACKERS.size + 1, trackers.size)
    }

    @Test
    fun parseMagnetReadsHashAndDisplayName() {
        val parsed = parseMagnet(buildMagnet(HASH, "Hello & World"))
        assertNotNull(parsed)
        assertEquals(HASH, parsed!!.infoHash)
        assertEquals("Hello & World", parsed.name)
    }

    @Test
    fun bareInfoHashIsAccepted() {
        assertTrue(isInfoHash(HASH))
        val parsed = parseInput(HASH)
        assertNotNull(parsed)
        assertEquals(HASH, parsed!!.infoHash)
        assertTrue(parsed.magnet.startsWith("magnet:?xt=urn:btih:$HASH"))
    }

    @Test
    fun base32InfoHashNormalizesToHex() {
        assertEquals("0".repeat(40), normalizeInfoHash("A".repeat(32)))
    }

    @Test
    fun ordinaryQueriesAreNotInfoHashes() {
        assertNull(parseInput("the matrix"))
        assertNull(parseMagnet("magnet:?dn=nothing"))
    }

    @Test
    fun mergeAppendsOnlyMissingTrackersAndKeepsPrimaryBytes() {
        val primary = buildMagnet(HASH, "a", listOf("udp://one:1/announce"))
        val other = buildMagnet(HASH, "b", listOf("udp://two:2/announce", "udp://one:1/announce"))
        val merged = mergeMagnetTrackers(primary, listOf(other))
        assertTrue(merged.startsWith(primary))
        assertTrue(trackersOf(merged).contains("udp://two:2/announce"))
        assertEquals(1, trackersOf(merged).count { it == "udp://one:1/announce" })
    }

    @Test
    fun addressesThatNeedTlsAreRemoved() {
        val magnet = "magnet:?xt=urn:btih:0123456789abcdef0123456789abcdef01234567" +
            "&dn=https%3A%2F%2Fname&tr=udp%3A%2F%2Fa.example%3A1%2Fannounce" +
            "&tr=https%3A%2F%2Fb.example%2Fannounce&tr=WSS%3A%2F%2Fc.example" +
            "&tr.1=https://d.example/announce&ws=https%3A%2F%2Fe.example%2Ffile" +
            "&tr=http%3A%2F%2Ff.example%2Fannounce"
        assertEquals(
            "magnet:?xt=urn:btih:0123456789abcdef0123456789abcdef01234567" +
                "&dn=https%3A%2F%2Fname&tr=udp%3A%2F%2Fa.example%3A1%2Fannounce" +
                "&tr=http%3A%2F%2Ff.example%2Fannounce",
            withoutTlsAddresses(magnet),
        )
        assertEquals("not a magnet", withoutTlsAddresses("not a magnet"))
        assertTrue(DEFAULT_TRACKERS.none(::needsTls))
    }
}
