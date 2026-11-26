package com.torapp.data

import java.io.File

val MEDIA_EXTENSIONS = setOf(
    "mp4", "mkv", "webm", "avi", "mov", "m4v", "mp3", "m4a", "flac",
    "ogg", "opus", "wav", "aac", "mka", "ts", "m2ts", "wmv", "mpeg", "mpg",
)

fun isMediaFile(name: String): Boolean =
    name.substringAfterLast('.', "").lowercase() in MEDIA_EXTENSIONS

/**
 * Resolve the playable files of a finished torrent. Stored file paths come from
 * libtorrent and are relative to the download directory; older records without
 * them fall back to a shallow scan of the torrent's own folder.
 */
fun resolveMediaFiles(record: HistoryRecord): List<File> {
    val root = File(record.dir)
    val candidates = if (record.filePaths.isNotEmpty()) {
        record.filePaths.map { File(root, it) }
    } else {
        val base = File(root, record.name)
        val scanRoot = if (base.isDirectory) base else root
        scanRoot.walkTopDown()
            .maxDepth(3)
            .filter { it.isFile }
            .toList()
    }
    return candidates
        .filter { it.isFile && isMediaFile(it.name) }
        .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.path })
}
