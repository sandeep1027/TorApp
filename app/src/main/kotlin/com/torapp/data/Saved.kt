package com.torapp.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** A list kept on the device that things are added to and taken from by hand. */
class SavedList(context: Context, file: String) {
    private val prefs = context.getSharedPreferences(file, Context.MODE_PRIVATE)
    private val _items = MutableStateFlow(
        prefs.getString(KEY, "").orEmpty().split('\n').filter { it.isNotBlank() },
    )
    /** Newest first. */
    val items: StateFlow<List<String>> = _items.asStateFlow()

    /** Capitals do not make a different entry. */
    fun contains(value: String): Boolean =
        _items.value.any { it.equals(clean(value), ignoreCase = true) }

    @Synchronized
    fun set(value: String, saved: Boolean) {
        val entry = clean(value)
        if (entry.isEmpty()) return
        val others = _items.value.filterNot { it.equals(entry, ignoreCase = true) }
        store(if (saved) listOf(entry) + others else others)
    }

    fun toggle(value: String) = set(value, !contains(value))

    /** Put back a list from a backup. */
    @Synchronized
    fun replaceAll(values: List<String>) {
        store(values.map(::clean).filter { it.isNotEmpty() }.distinctBy { it.lowercase() })
    }

    private fun clean(value: String) = value.replace('\n', ' ').trim()

    private fun store(next: List<String>) {
        _items.value = next
        prefs.edit().putString(KEY, next.joinToString("\n")).apply()
    }

    private companion object {
        const val KEY = "items"
    }
}
