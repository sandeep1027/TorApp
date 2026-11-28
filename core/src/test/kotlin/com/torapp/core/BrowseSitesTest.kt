package com.torapp.core

import com.torapp.core.search.BrowseSite
import com.torapp.core.search.isOnHosts
import com.torapp.core.search.isTorrentFile
import com.torapp.core.search.looksLikeVideo
import com.torapp.core.search.webHost
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowseSitesTest {
    @Test
    fun searchAddresses() {
        assertEquals(
            "https://1337x.st/search/the%20bear%2Fs01/1/",
            BrowseSite.LEET.searchUrl(" the bear/s01 "),
        )
        assertEquals("https://ext.to/browse/?q=a%26b", BrowseSite.EXT.searchUrl("a&b"))
    }

    @Test
    fun onlyTheSiteItselfIsFollowed() {
        val hosts = setOf("ext.to")
        assertTrue(isOnHosts("https://ext.to/browse/?q=x", hosts))
        assertTrue(isOnHosts("https://www.EXT.to:443/a b", hosts))
        assertFalse(isOnHosts("https://ext.to.example.com/", hosts))
        assertFalse(isOnHosts("https://notext.to/", hosts))
        assertFalse(isOnHosts("https://ext.to@evil.example/", hosts))
        assertFalse(isOnHosts("intent://ext.to/#Intent;end", hosts))
        assertNull(webHost("market://details?id=x"))
    }

    @Test
    fun torrentFiles() {
        assertTrue(isTorrentFile("https://a.example/x/Film.torrent?title=1"))
        assertTrue(isTorrentFile("https://a.example/get", "application/x-bittorrent"))
        assertTrue(isTorrentFile("https://a.example/get", disposition = "attachment; filename=a.torrent"))
        assertFalse(isTorrentFile("https://a.example/app.apk", "application/vnd.android.package-archive"))
    }

    @Test
    fun videoNames() {
        assertTrue(looksLikeVideo("Sintel 2010 1080p"))
        assertTrue(looksLikeVideo("The.Bear.S01E01"))
        assertFalse(looksLikeVideo("Some Game v1.2 Repack"))
    }
}
