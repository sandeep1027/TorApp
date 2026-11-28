package com.torapp.data

import com.torapp.R
import com.torapp.i18n.str
import android.content.Context
import com.torapp.BuildConfig
import com.torapp.core.net.HttpFetcher
import com.torapp.core.net.percentEncode
import java.io.File
import org.json.JSONObject

data class SubtitleResult(
    val fileId: Long,
    val title: String,
    val fileName: String,
    val language: String,
    val release: String,
    val downloads: Int,
)

class SubtitleRepository(
    private val context: Context,
    private val fetcher: HttpFetcher,
    private val settings: SettingsStore,
) {
    private val searchCache = mutableMapOf<String, Pair<Long, List<SubtitleResult>>>()
    private val searchTtlMs = 10 * 60 * 1000L

    private fun key(): String = settings.current.subtitleApiKey.trim()

    private fun headers(): Map<String, String> = mapOf(
        "Api-Key" to key(),
        "User-Agent" to "TorApp/${BuildConfig.VERSION_NAME}",
        "Accept" to "application/json",
    )

    suspend fun search(query: String, language: String = "en"): List<SubtitleResult> {
        val apiKey = key()
        if (apiKey.isBlank()) throw IllegalStateException(str(R.string.opensubtitles_api_key_is_not_set))
        val cacheKey = "$query|$language"
        val now = System.currentTimeMillis()
        val cached = synchronized(searchCache) {
            searchCache[cacheKey]?.takeIf { now - it.first < searchTtlMs }?.second
        }
        if (cached != null) return cached
        val url = "https://api.opensubtitles.com/api/v1/subtitles?query=${percentEncode(query)}&languages=${percentEncode(language)}&order_by=download_count&order_direction=desc"
        val response = fetcher.get(url, headers())
        if (!response.ok) {
            throw IllegalStateException(str(R.string.opensubtitles_http, response.status))
        }
        val data = JSONObject(response.body).optJSONArray("data") ?: return emptyList()
        val results = buildList {
            for (index in 0 until data.length()) {
                val item = data.optJSONObject(index) ?: continue
                val attributes = item.optJSONObject("attributes") ?: continue
                val file = attributes.optJSONArray("files")?.optJSONObject(0) ?: continue
                val fileId = file.optLong("file_id", 0L)
                if (fileId <= 0L) continue
                val title = attributes
                    .optJSONObject("feature_details")
                    ?.optString("title")
                    .orEmpty()
                    .ifBlank { item.optString("id") }
                add(
                    SubtitleResult(
                        fileId = fileId,
                        title = title,
                        fileName = file.optString("file_name"),
                        language = attributes.optString("language", language),
                        release = attributes.optString("release"),
                        downloads = attributes.optInt("download_count", 0),
                    ),
                )
            }
        }
        synchronized(searchCache) {
            searchCache[cacheKey] = System.currentTimeMillis() to results
        }
        return results
    }

    suspend fun download(result: SubtitleResult): File? {
        val apiKey = key()
        if (apiKey.isBlank()) return null
        val response = fetcher.post(
            "https://api.opensubtitles.com/api/v1/download",
            JSONObject().put("file_id", result.fileId).toString(),
            "application/json",
            headers(),
        )
        if (!response.ok) throw IllegalStateException(str(R.string.opensubtitles_download_http, response.status))
        val link = JSONObject(response.body).optString("link")
        if (link.isBlank()) return null
        val fileResponse = fetcher.get(link)
        if (!fileResponse.ok) throw IllegalStateException(str(R.string.subtitle_file_http, fileResponse.status))
        val name = result.fileName.ifBlank { "opensubtitles-${result.fileId}.srt" }
            .substringAfterLast('/')
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
        val dir = File(context.cacheDir, "subtitles").apply { mkdirs() }
        val file = File(dir, "${result.fileId}-${name.ifBlank { "${result.fileId}.srt" }}")
        if (file.exists() && file.length() > 0) return file
        file.writeText(fileResponse.body)
        return file
    }
}
