package com.torapp.data

import android.content.Context
import android.net.Uri
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class BackupEnvelope(
    val version: Int = 1,
    val exportedAt: Long = System.currentTimeMillis(),
    val settings: AppSettings,
    val downloads: List<DownloadRecord> = emptyList(),
    val history: List<HistoryRecord> = emptyList(),
    /** Absent from older backups, which then leave the present lists alone. */
    val savedSearches: List<String>? = null,
    val favourites: List<String>? = null,
)

class BackupManager(
    context: Context,
    private val settings: SettingsStore,
    private val repository: DownloadRepository,
    private val savedSearches: SavedList,
    private val favourites: SavedList,
) {
    private val resolver = context.applicationContext.contentResolver
    private val json = Json {
        prettyPrint = true
        encodeDefaults = true
        ignoreUnknownKeys = true
    }

    /** API keys and tokens are left out unless [includeSecrets] is true. */
    suspend fun export(uri: Uri, includeSecrets: Boolean): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val backup = BackupEnvelope(
                settings = if (includeSecrets) {
                    settings.current
                } else {
                    settings.current.withoutSecrets()
                },
                downloads = repository.downloads.value,
                history = repository.history.value,
                savedSearches = savedSearches.items.value,
                favourites = favourites.items.value,
            )
            resolver.openOutputStream(uri)?.use { out ->
                out.write(json.encodeToString(backup).toByteArray())
            } ?: return@runCatching false
            true
        }.getOrDefault(false)
    }

    suspend fun import(uri: Uri): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val text = resolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                ?: return@runCatching false
            val backup = json.decodeFromString<BackupEnvelope>(text)
            if (backup.version > 1) return@runCatching false

            settings.replaceAll(backup.settings.keepingSecretsFrom(settings.current))
            repository.replaceFromBackup(backup.downloads, backup.history)
            backup.savedSearches?.let(savedSearches::replaceAll)
            backup.favourites?.let(favourites::replaceAll)
            true
        }.getOrDefault(false)
    }
}
