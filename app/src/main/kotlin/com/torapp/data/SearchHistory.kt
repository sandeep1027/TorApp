package com.torapp.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The most recent search queries, newest first. */
class SearchHistory(context: Context) {
    private val prefs = context.getSharedPreferences("torapp_search", Context.MODE_PRIVATE)
    private val _queries = MutableStateFlow(
        prefs.getString(KEY, "").orEmpty().split('\n').filter { it.isNotBlank() },
    )
    val queries: StateFlow<List<String>> = _queries.asStateFlow()

    fun add(query: String) {
        val clean = query.replace('\n', ' ').trim()
        if (clean.isEmpty()) return
        store((listOf(clean) + _queries.value.filterNot { it.equals(clean, true) }).take(MAX))
    }

    fun clear() = store(emptyList())

    private fun store(next: List<String>) {
        _queries.value = next
        prefs.edit().putString(KEY, next.joinToString("\n")).apply()
    }

    private companion object {
        const val KEY = "recent"
        const val MAX = 10
    }
}
