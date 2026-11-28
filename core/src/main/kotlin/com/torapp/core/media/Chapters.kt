package com.torapp.core.media

import java.io.File
import java.io.RandomAccessFile

data class Chapter(val startMs: Long, val title: String)

/**
 * Chapter marks of a Matroska (RFC 9559) or MP4 file. MP4 chapters are read
 * from the Nero "chpl" box only. Returns an empty list for anything else,
 * including a damaged or still downloading file.
 */
fun readChapters(file: File): List<Chapter> = runCatching {
    RandomAccessFile(file, "r").use { input ->
        if (input.length() < 12) return@use emptyList()
        val magic = input.readInt()
        input.seek(0)
        if (magic == EBML_MAGIC) readMatroska(input) else readMp4(input)
    }
}.getOrDefault(emptyList())
    .sortedBy { it.startMs }
    .distinctBy { it.startMs }

private const val EBML_MAGIC = 0x1A45DFA3
private const val SEGMENT = 0x18538067L
private const val SEEK_HEAD = 0x114D9B74L
private const val SEEK = 0x4DBBL
private const val SEEK_ID = 0x53ABL
private const val SEEK_POSITION = 0x53ACL
private const val CHAPTERS = 0x1043A770L
private const val EDITION = 0x45B9L
private const val ATOM = 0xB6L
private const val TIME_START = 0x91L
private const val FLAG_HIDDEN = 0x98L
private const val DISPLAY = 0x80L
private const val CHAP_STRING = 0x85L
private const val CLUSTER = 0x1F43B675L

private const val MAX_ELEMENTS = 4_000
private const val MAX_CHAPTERS = 500

private class Element(val id: Long, val start: Long, val end: Long)

/** An EBML variable-length integer; IDs keep their length marker bit. */
private fun RandomAccessFile.vint(keepMarker: Boolean): Long {
    val first = read()
    require(first > 0)
    val extra = Integer.numberOfLeadingZeros(first) - 24
    var value = if (keepMarker) first.toLong() else (first and (0xFF shr (extra + 1))).toLong()
    var allOnes = !keepMarker && value == (0xFF shr (extra + 1)).toLong()
    repeat(extra) {
        val next = read()
        require(next >= 0)
        value = (value shl 8) or next.toLong()
        if (next != 0xFF) allOnes = false
    }
    // An all-ones size means "unknown"; the caller bounds it by the parent.
    return if (allOnes) -1 else value
}

private fun RandomAccessFile.children(start: Long, end: Long): Sequence<Element> = sequence {
    var at = start
    var count = 0
    while (at < end && count++ < MAX_ELEMENTS) {
        seek(at)
        val id = vint(keepMarker = true)
        val size = vint(keepMarker = false)
        val body = filePointer
        val stop = if (size < 0) end else minOf(end, body + size)
        yield(Element(id, body, stop))
        if (stop <= at) break
        at = stop
    }
}

private fun RandomAccessFile.unsigned(element: Element): Long {
    seek(element.start)
    var value = 0L
    repeat((element.end - element.start).toInt().coerceIn(0, 8)) {
        value = (value shl 8) or read().toLong()
    }
    return value
}

private fun RandomAccessFile.text(element: Element): String {
    seek(element.start)
    val bytes = ByteArray((element.end - element.start).toInt().coerceIn(0, 1_024))
    readFully(bytes)
    return bytes.toString(Charsets.UTF_8).trimEnd('\u0000')
}

private fun readMatroska(input: RandomAccessFile): List<Chapter> {
    val segment = input.children(0, input.length()).firstOrNull { it.id == SEGMENT }
        ?: return emptyList()
    var chapters: Element? = null
    var indexed: Long? = null
    // Chapters sit before the media data, or the seek index says where they are.
    for (element in input.children(segment.start, segment.end)) {
        when (element.id) {
            CHAPTERS -> chapters = element
            SEEK_HEAD -> input.children(element.start, element.end)
                .filter { it.id == SEEK }
                .toList()
                .forEach { seek ->
                    val fields = input.children(seek.start, seek.end).toList()
                    val target = fields.firstOrNull { it.id == SEEK_ID }
                    val position = fields.firstOrNull { it.id == SEEK_POSITION }
                    if (target != null && position != null && input.unsigned(target) == CHAPTERS) {
                        indexed = segment.start + input.unsigned(position)
                    }
                }
        }
        if (chapters != null || element.id == CLUSTER) break
    }
    val found = chapters
        ?: indexed?.takeIf { it < segment.end }?.let { at ->
            input.children(at, segment.end).firstOrNull()?.takeIf { it.id == CHAPTERS }
        }
        ?: return emptyList()

    val edition = input.children(found.start, found.end).firstOrNull { it.id == EDITION }
        ?: return emptyList()
    return input.children(edition.start, edition.end)
        .filter { it.id == ATOM }
        .toList()
        .take(MAX_CHAPTERS)
        .mapNotNull { atom ->
            val fields = input.children(atom.start, atom.end).toList()
            val hidden = fields.firstOrNull { it.id == FLAG_HIDDEN }
            if (hidden != null && input.unsigned(hidden) != 0L) return@mapNotNull null
            val start = fields.firstOrNull { it.id == TIME_START } ?: return@mapNotNull null
            val display = fields.firstOrNull { it.id == DISPLAY }
            val title = display?.let { shown ->
                input.children(shown.start, shown.end)
                    .firstOrNull { it.id == CHAP_STRING }
                    ?.let(input::text)
            }.orEmpty()
            // ChapterTimeStart is in nanoseconds.
            Chapter(input.unsigned(start) / 1_000_000, title)
        }
}

/** Find a box of [type] among those between [start] and [end]. */
private fun RandomAccessFile.box(type: String, start: Long, end: Long): Pair<Long, Long>? {
    var at = start
    var count = 0
    while (at + 8 <= end && count++ < MAX_ELEMENTS) {
        seek(at)
        var size = readInt().toLong() and 0xFFFFFFFFL
        val name = ByteArray(4).also { readFully(it) }.toString(Charsets.ISO_8859_1)
        var header = 8L
        if (size == 1L) {
            size = readLong()
            header = 16
        } else if (size == 0L) {
            size = end - at
        }
        if (size < header) return null
        if (name == type) return (at + header) to minOf(end, at + size)
        at += size
    }
    return null
}

private fun readMp4(input: RandomAccessFile): List<Chapter> {
    val moov = input.box("moov", 0, input.length()) ?: return emptyList()
    val udta = input.box("udta", moov.first, moov.second) ?: return emptyList()
    val chpl = input.box("chpl", udta.first, udta.second) ?: return emptyList()
    input.seek(chpl.first)
    val version = input.read()
    input.skipBytes(3)
    if (version != 0) input.skipBytes(4)
    val count = input.read()
    val result = ArrayList<Chapter>()
    repeat(count.coerceAtLeast(0)) {
        if (input.filePointer + 9 > chpl.second) return result
        // Start times are in units of 100 nanoseconds.
        val start = input.readLong() / 10_000
        val length = input.read()
        val bytes = ByteArray(length.coerceAtLeast(0))
        input.readFully(bytes)
        result.add(Chapter(start, bytes.toString(Charsets.UTF_8)))
    }
    return result
}
