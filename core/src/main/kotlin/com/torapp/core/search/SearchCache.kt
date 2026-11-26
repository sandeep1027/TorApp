package com.torapp.core.search

import com.torapp.core.model.TorrentResult
import com.torapp.core.source.Source
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private const val TTL_MS = 5 * 60 * 1000L
private const val MAX_ENTRIES = 100

class SearchCache(
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val ttlMs: Long = TTL_MS,
    private val maxEntries: Int = MAX_ENTRIES,
) {
    private data class Entry(val at: Long, val results: List<TorrentResult>)

    private val mutex = Mutex()
    private val entries = LinkedHashMap<String, Entry>()

    suspend fun search(source: Source, query: String): List<TorrentResult> {
        val key = "${source.id.key}::${query.trim().lowercase()}"
        val hit = mutex.withLock {
            entries[key]?.takeIf { clock() - it.at < ttlMs }?.results
        }
        if (hit != null) return hit

        val results = source.search(query)
        mutex.withLock {
            // Re-insert so iteration order stays fetch order and the oldest is
            // always the entry that gives way.
            entries.remove(key)
            entries[key] = Entry(clock(), results)
            while (entries.size > maxEntries) {
                val oldest = entries.keys.firstOrNull() ?: break
                entries.remove(oldest)
            }
        }
        return results
    }

    suspend fun clear() = mutex.withLock { entries.clear() }
}
