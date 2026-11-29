package com.torapp.engine

import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * The library's saved state of each torrent: which pieces are on disk and the
 * file list, so that a restart neither checks everything again nor waits for a
 * peer to send the list. One small file per torrent.
 */
class ResumeFiles(private val directory: File) {
    // Dropped torrents, whose late saves must not bring the file back.
    private val dropped = ConcurrentHashMap.newKeySet<String>()

    private fun file(id: String) = File(directory, "${id.lowercase()}.resume")

    /** The torrent is wanted again; saves for it are accepted. */
    fun wanted(id: String) {
        dropped.remove(id.lowercase())
    }

    @Synchronized
    fun read(id: String): ByteArray? = runCatching {
        file(id).takeIf { it.isFile && it.length() > 0 }?.readBytes()
    }.getOrNull()

    /** Replace the saved state; the old one stays if writing fails. */
    @Synchronized
    fun write(id: String, bytes: ByteArray): Boolean {
        if (id.lowercase() in dropped) return false
        return runCatching {
            directory.mkdirs()
            val target = file(id)
            val temp = File(directory, "${target.name}.tmp")
            temp.writeBytes(bytes)
            temp.renameTo(target) || run {
                temp.copyTo(target, overwrite = true)
                temp.delete()
                true
            }
        }.getOrDefault(false)
    }

    /** Remove the state of a torrent that is gone for good. */
    @Synchronized
    fun drop(id: String) {
        dropped.add(id.lowercase())
        file(id).delete()
    }

    /** Remove state that cannot be used, keeping the torrent wanted. */
    @Synchronized
    fun discard(id: String) {
        file(id).delete()
    }
}
