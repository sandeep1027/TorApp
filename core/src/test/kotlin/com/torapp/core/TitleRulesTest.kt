package com.torapp.core

import com.torapp.core.search.matchesTitle
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TitleRulesTest {
    private val title = "Camelot.S01E02.1080p.WEB-DL.x265-GROUP"

    @Test
    fun emptyRulesAcceptEverything() {
        assertTrue(matchesTitle(title))
    }

    @Test
    fun everyIncludedWordIsRequired() {
        assertTrue(matchesTitle(title, include = "camelot, s01e02"))
        assertFalse(matchesTitle(title, include = "camelot s02e01"))
    }

    @Test
    fun excludedWordsMatchWholeWordsOnly() {
        assertTrue(matchesTitle(title, exclude = "cam"))
        assertFalse(matchesTitle(title, exclude = "x265"))
        assertFalse(matchesTitle(title, exclude = "web-dl"))
    }

    @Test
    fun anyOneQualityIsEnough() {
        assertTrue(matchesTitle(title, quality = "720p, 1080p"))
        assertFalse(matchesTitle(title, quality = "2160p"))
    }
}
