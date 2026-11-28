package com.torapp.core

import com.torapp.core.media.Chapter
import com.torapp.core.media.parseReleaseName
import com.torapp.core.media.readChapters
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MediaTest {
    @Test
    fun seriesEpisode() {
        val name = parseReleaseName("The.Bear.S03E02.1080p.WEB-DL.x265-GRP.mkv")
        assertEquals("The Bear", name.title)
        assertEquals(3, name.season)
        assertEquals(2, name.episode)
        assertEquals("1080p", name.resolution)
        assertEquals(true, name.hevc)
        assertEquals("the bear", name.key)
    }

    @Test
    fun filmWithYear() {
        val name = parseReleaseName("Blade Runner 2049 (2017) [2160p] [BluRay]")
        assertEquals("Blade Runner 2049", name.title)
        assertEquals(2017, name.year)
        assertEquals("2160p", name.resolution)
        assertNull(name.season)
    }

    @Test
    fun yearAsTitle() {
        val name = parseReleaseName("1917.2019.720p.BluRay.x264")
        assertEquals("1917", name.title)
        assertEquals(2019, name.year)
    }

    @Test
    fun animeNumbering() {
        val name = parseReleaseName("[SubsPlease] Sousou no Frieren - 12 (1080p) [ABCD1234].mkv")
        assertEquals("Sousou no Frieren", name.title)
        assertEquals(12, name.episode)
        assertNull(name.season)
    }

    @Test
    fun seasonPack() {
        val name = parseReleaseName("Severance Season 2 Complete 4K")
        assertEquals("Severance", name.title)
        assertEquals(2, name.season)
        assertNull(name.episode)
        assertEquals("2160p", name.resolution)
    }

    @Test
    fun matroskaChapters() {
        fun element(id: Long, body: ByteArray): ByteArray {
            val out = ByteArrayOutputStream()
            val idBytes = (3 downTo 0).map { (id shr (it * 8)).toByte() }.dropWhile { it.toInt() == 0 }
            out.write(idBytes.toByteArray())
            out.write(0x80 or body.size) // one-byte size, enough for this fixture
            out.write(body)
            return out.toByteArray()
        }
        fun atom(nanos: Long, title: String): ByteArray = element(
            0xB6,
            element(0x91, ByteArray(8) { (nanos shr ((7 - it) * 8)).toByte() }) +
                element(0x80, element(0x85, title.toByteArray())),
        )
        val chapters = element(
            0x1043A770,
            element(0x45B9, atom(0, "Intro") + atom(90_000_000_000, "Part 1")),
        )
        val file = temp(element(0x1A45DFA3, ByteArray(0)) + element(0x18538067, chapters))

        assertEquals(listOf(Chapter(0, "Intro"), Chapter(90_000, "Part 1")), readChapters(file))
    }

    @Test
    fun mp4NeroChapters() {
        fun box(type: String, body: ByteArray): ByteArray {
            val out = ByteArrayOutputStream()
            DataOutputStream(out).apply {
                writeInt(body.size + 8)
                writeBytes(type)
                write(body)
            }
            return out.toByteArray()
        }
        val chpl = ByteArrayOutputStream()
        DataOutputStream(chpl).apply {
            writeInt(0x01000000) // version 1, no flags
            writeInt(0)
            writeByte(2)
            writeLong(0)
            writeByte(5)
            writeBytes("Intro")
            writeLong(900_000_000) // 90 s in 100 ns units
            writeByte(3)
            writeBytes("End")
        }
        val file = temp(
            box("ftyp", "isom0000".toByteArray()) +
                box("moov", box("udta", box("chpl", chpl.toByteArray()))),
        )

        assertEquals(listOf(Chapter(0, "Intro"), Chapter(90_000, "End")), readChapters(file))
    }

    @Test
    fun unreadableFileHasNoChapters() {
        assertEquals(emptyList<Chapter>(), readChapters(temp(ByteArray(64) { 7 })))
    }

    private fun temp(bytes: ByteArray): File =
        File.createTempFile("chapters", ".bin").apply {
            deleteOnExit()
            writeBytes(bytes)
        }
}
