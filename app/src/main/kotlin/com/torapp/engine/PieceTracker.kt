package com.torapp.engine

import java.util.BitSet
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import org.libtorrent4j.Priority
import org.libtorrent4j.TorrentFlags
import org.libtorrent4j.TorrentHandle

/**
 * Cached view of which pieces of a torrent are on disk, for streaming.
 *
 * Asking libtorrent for its status is a blocking round trip to the session
 * thread, which can take many seconds while it is busy with disk work. The
 * stream server asks several times a second, so answers come from this cache
 * and the cache is refreshed on a background thread. A piece that has been
 * downloaded stays downloaded, so a range found in the cache needs no call.
 */
internal class PieceTracker {
    private class Entry(
        val handle: TorrentHandle,
        val pieceLength: Long,
        val pieceCount: Int,
        val fileOffsets: LongArray,
        val fileSizes: LongArray,
    ) {
        @Volatile
        var have = BitSet()
        @Volatile
        var refreshedAt = 0L
        val refreshing = AtomicBoolean(false)

        // Guarded by synchronized(this).
        var cursor = -1
        var priorityFile = -1

        fun piece(fileIndex: Int, offset: Long): Int =
            ((fileOffsets[fileIndex] + offset) / pieceLength).toInt()
                .coerceIn(0, pieceCount - 1)
    }

    private val entries = ConcurrentHashMap<String, Entry>()
    private val worker = Executors.newSingleThreadExecutor { task ->
        Thread(task, "piece-tracker").apply { isDaemon = true }
    }

    fun remove(id: String) {
        entries.remove(id)
    }

    fun clear() {
        entries.clear()
    }

    /** Contiguous bytes from the start of the file. Blocks only on first use. */
    fun availability(
        id: String,
        fileIndex: Int,
        handle: () -> TorrentHandle?,
    ): FileAvailability? {
        val entry = entry(id, handle) ?: return null
        if (fileIndex !in entry.fileSizes.indices) return null
        val total = entry.fileSizes[fileIndex]
        if (total <= 0) return null
        refreshIfStale(entry)
        val first = entry.piece(fileIndex, 0)
        val last = entry.piece(fileIndex, total - 1)
        val missing = entry.have.nextClearBit(first)
        val available = if (missing > last) {
            total
        } else {
            (missing * entry.pieceLength - entry.fileOffsets[fileIndex]).coerceIn(0, total)
        }
        return FileAvailability(total, available)
    }

    fun isRangeAvailable(
        id: String,
        fileIndex: Int,
        start: Long,
        end: Long,
        handle: () -> TorrentHandle?,
    ): Boolean? {
        val entry = entry(id, handle) ?: return null
        if (fileIndex !in entry.fileSizes.indices) return false
        val total = entry.fileSizes[fileIndex]
        if (start < 0 || end < start || start >= total) return false
        val first = entry.piece(fileIndex, start)
        val last = entry.piece(fileIndex, end.coerceAtMost(total - 1))
        if (entry.have.nextClearBit(first) > last) return true
        refreshIfStale(entry)
        return false
    }

    /**
     * Fetch the start of a file, and its end where players look for the index
     * of an MP4 or MKV, before the rest.
     */
    fun warmUp(id: String, fileIndex: Int, handle: () -> TorrentHandle?) {
        val entry = entry(id, handle) ?: return
        if (fileIndex !in entry.fileSizes.indices) return
        val size = entry.fileSizes[fileIndex]
        if (size <= 0) return
        val first = entry.piece(fileIndex, 0)
        val head = entry.piece(fileIndex, (HEAD_BYTES - 1).coerceAtMost(size - 1))
        val tail = entry.piece(fileIndex, (size - TAIL_BYTES).coerceAtLeast(0))
        val last = entry.piece(fileIndex, size - 1)
        val have = entry.have
        ((first..head) + (tail..last)).distinct().forEachIndexed { step, piece ->
            if (!have.get(piece)) {
                entry.handle.setPieceDeadline(piece, DEADLINE_STEP_MS * (step + 1))
            }
        }
    }

    /**
     * Ask for the pieces a player needs next, soonest first. Every call made
     * here is asynchronous in libtorrent, so this never blocks a request.
     */
    fun prioritize(id: String, fileIndex: Int, offset: Long, handle: () -> TorrentHandle?) {
        val entry = entry(id, handle) ?: return
        if (fileIndex !in entry.fileSizes.indices) return
        val piece = entry.piece(fileIndex, offset)
        synchronized(entry) {
            if (entry.priorityFile != fileIndex) {
                entry.priorityFile = fileIndex
                entry.handle.setFlags(
                    TorrentFlags.SEQUENTIAL_DOWNLOAD,
                    TorrentFlags.SEQUENTIAL_DOWNLOAD,
                )
                entry.handle.filePriority(fileIndex, Priority.TOP_PRIORITY)
                entry.cursor = -1
            }
            if (piece == entry.cursor) return
            val window = (WINDOW_BYTES / entry.pieceLength).toInt().coerceIn(MIN_WINDOW, MAX_WINDOW)
            // A seek: drop the deadlines around the old position.
            if (piece < entry.cursor || piece > entry.cursor + window) {
                entry.handle.clearPieceDeadlines()
                entry.handle.setSequentialRange(piece)
            }
            entry.cursor = piece
            val have = entry.have
            val last = entry.piece(fileIndex, entry.fileSizes[fileIndex] - 1)
            for (step in 0 until window) {
                val next = piece + step
                if (next > last) break
                if (!have.get(next)) {
                    entry.handle.setPieceDeadline(next, DEADLINE_STEP_MS * (step + 1))
                }
            }
        }
    }

    private fun entry(id: String, handle: () -> TorrentHandle?): Entry? {
        entries[id]?.let { return it }
        return runCatching {
            val torrent = handle()?.takeIf { it.isValid } ?: return null
            // Null until a magnet has received its metadata.
            val info = torrent.torrentFile() ?: return null
            val storage = info.files()
            val count = storage.numFiles()
            val pieceCount = info.numPieces()
            if (count <= 0 || pieceCount <= 0) return null
            val created = Entry(
                handle = torrent,
                pieceLength = info.pieceLength().toLong().coerceAtLeast(1),
                pieceCount = pieceCount,
                fileOffsets = LongArray(count) { storage.fileOffset(it) },
                fileSizes = LongArray(count) { storage.fileSize(it) },
            )
            refresh(created)
            entries.putIfAbsent(id, created) ?: created
        }.getOrNull()
    }

    private fun refreshIfStale(entry: Entry) {
        if (System.currentTimeMillis() - entry.refreshedAt < REFRESH_MS) return
        if (!entry.refreshing.compareAndSet(false, true)) return
        worker.execute {
            try {
                refresh(entry)
            } finally {
                entry.refreshing.set(false)
            }
        }
    }

    private fun refresh(entry: Entry) {
        runCatching {
            if (!entry.handle.isValid) return
            val status = entry.handle.status(TorrentHandle.QUERY_PIECES)
            val pieces = status.pieces()
            // Bounds-checked: reading past the bitfield crashes natively.
            val size = minOf(pieces.size(), entry.pieceCount)
            val next = BitSet(entry.pieceCount)
            for (index in 0 until size) {
                if (pieces.getBit(index)) next.set(index)
            }
            if (size == 0 && status.isSeeding) next.set(0, entry.pieceCount)
            entry.have = next
        }
        entry.refreshedAt = System.currentTimeMillis()
    }

    private companion object {
        const val REFRESH_MS = 400L
        const val WINDOW_BYTES = 4L * 1024 * 1024
        const val MIN_WINDOW = 4
        const val MAX_WINDOW = 32
        const val DEADLINE_STEP_MS = 500
        const val HEAD_BYTES = 3L * 1024 * 1024
        const val TAIL_BYTES = 1L * 1024 * 1024
    }
}
