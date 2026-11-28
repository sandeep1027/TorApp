package com.torapp.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Where playback of one file stopped. */
@Serializable
data class ResumeEntry(
    val id: String,
    val path: String,
    val position: Long,
    val duration: Long,
    val updatedAt: Long,
) {
    val fraction: Float
        get() = if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f
}

/** Playback positions, newest first, behind the "Continue watching" row. */
class ResumeStore(context: Context) {
    private val prefs = context.getSharedPreferences("torapp_resume", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }
    private val _entries = MutableStateFlow(load())
    val entries: StateFlow<List<ResumeEntry>> = _entries.asStateFlow()

    private val _watched = MutableStateFlow(
        prefs.getStringSet(WATCHED, emptySet()).orEmpty().toSet(),
    )
    /** Paths of files that have been played to the end. */
    val watched: StateFlow<Set<String>> = _watched.asStateFlow()

    @Synchronized
    fun setWatched(path: String, value: Boolean) {
        val next = if (value) _watched.value + path else _watched.value - path
        if (next == _watched.value) return
        _watched.value = next
        prefs.edit().putStringSet(WATCHED, next).apply()
    }

    fun position(id: String, path: String): Long? =
        _entries.value.firstOrNull { it.id == id && it.path == path }?.position

    /** Record a position; a file watched to the end is forgotten. */
    @Synchronized
    fun save(id: String, path: String, position: Long, duration: Long) {
        val others = _entries.value.filterNot { it.id == id && it.path == path }
        val finished = duration > 0 && position >= duration - END_MARGIN_MS
        val next = if (finished) {
            setWatched(path, true)
            others
        } else {
            val entry = ResumeEntry(id, path, position, duration, System.currentTimeMillis())
            (listOf(entry) + others).take(MAX_ENTRIES)
        }
        _entries.value = next
        prefs.edit().putString(KEY, json.encodeToString(next)).apply()
    }

    private fun load(): List<ResumeEntry> = runCatching {
        prefs.getString(KEY, null)?.let { json.decodeFromString<List<ResumeEntry>>(it) }
    }.getOrNull().orEmpty()

    private companion object {
        const val KEY = "entries"
        const val WATCHED = "watched_files"
        const val END_MARGIN_MS = 10_000L
        const val MAX_ENTRIES = 50
    }
}
