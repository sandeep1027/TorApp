package com.torapp.data

import java.io.ByteArrayOutputStream
import java.net.URLDecoder
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

private const val MAX_TORRENT_BYTES = 5 * 1024 * 1024

private val client = OkHttpClient.Builder()
    .dns(AppDns)
    .connectTimeout(20, TimeUnit.SECONDS)
    .callTimeout(60, TimeUnit.SECONDS)
    .build()

private val FILE_NAME = Regex("filename\\*?=(?:UTF-8'')?\"?([^\";]+)", RegexOption.IGNORE_CASE)

/**
 * Fetch a .torrent file the user tapped in the in-app browser, as the browser
 * would. Returns its name and bytes, or null if it cannot be had.
 */
suspend fun fetchTorrentFile(
    url: String,
    userAgent: String?,
    cookies: String?,
    disposition: String?,
): Pair<String, ByteArray>? = withContext(Dispatchers.IO) {
    runCatching {
        val request = Request.Builder().url(url).apply {
            if (!userAgent.isNullOrBlank()) header("User-Agent", userAgent)
            if (!cookies.isNullOrBlank()) header("Cookie", cookies)
        }.build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return@use null
            val input = response.body?.byteStream() ?: return@use null
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(32 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                if (output.size() + read > MAX_TORRENT_BYTES) return@use null
                output.write(buffer, 0, read)
            }
            val bytes = output.toByteArray()
            // Every torrent file is a bencoded dictionary; anything else is a web page.
            if (bytes.firstOrNull() != 'd'.code.toByte()) return@use null
            val named = disposition?.let { FILE_NAME.find(it)?.groupValues?.get(1) }
                ?: url.substringBefore('?').substringAfterLast('/')
            val name = runCatching { URLDecoder.decode(named, "UTF-8") }.getOrDefault(named)
                .removeSuffix(".torrent")
                .trim()
                .ifBlank { "torrent" }
            name to bytes
        }
    }.getOrNull()
}
