package com.torapp.data

import com.torapp.core.media.LibraryFile
import com.torapp.core.media.groupShows
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class ShowSize(val title: String, val bytes: Long)

/** The space finished downloads take: by series, largest first, and the rest. */
data class LibraryStorage(val shows: List<ShowSize>, val other: Long) {
    val total: Long get() = shows.sumOf { it.bytes } + other
}

suspend fun libraryStorage(history: List<HistoryRecord>): LibraryStorage =
    withContext(Dispatchers.IO) {
        // A file listed by two entries is counted once.
        val files = LinkedHashMap<String, LibraryFile>()
        history.forEach { record ->
            record.filePaths.forEach { path ->
                val file = File(record.dir, path)
                files.putIfAbsent(
                    file.absolutePath,
                    LibraryFile(record.id, record.name, file.absolutePath),
                )
            }
        }
        val sizes = files.keys.associateWith { File(it).length() }
        val (shows, others) = groupShows(files.values.filter { sizes.getValue(it.path) > 0 })
        LibraryStorage(
            shows = shows
                .map { show ->
                    ShowSize(show.title, show.episodes.sumOf { sizes.getValue(it.file.path) })
                }
                .sortedByDescending { it.bytes },
            other = others.sumOf { sizes.getValue(it.path) },
        )
    }
