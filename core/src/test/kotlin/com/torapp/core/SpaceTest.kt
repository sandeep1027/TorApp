package com.torapp.core

import com.torapp.core.transfer.spaceShortfall
import org.junit.Assert.assertEquals
import org.junit.Test

class SpaceTest {
    @Test
    fun fitsWithRoomToSpare() {
        assertEquals(0L, spaceShortfall(needed = 100, free = 500, spare = 50))
        assertEquals(0L, spaceShortfall(needed = 450, free = 500, spare = 50))
    }

    @Test
    fun saysHowMuchIsLacking() {
        assertEquals(1L, spaceShortfall(needed = 451, free = 500, spare = 50))
        // Less free than the spare amount counts as none at all.
        assertEquals(100L, spaceShortfall(needed = 100, free = 10, spare = 50))
    }

    @Test
    fun unknownSizesAreLetThrough() {
        assertEquals(0L, spaceShortfall(needed = 0, free = 0))
        assertEquals(0L, spaceShortfall(needed = -1, free = 0))
    }
}
