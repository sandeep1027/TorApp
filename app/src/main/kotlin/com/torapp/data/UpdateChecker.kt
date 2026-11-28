package com.torapp.data

import android.os.SystemClock
import android.os.Build
import com.torapp.BuildConfig
import com.torapp.core.update.chooseApk
import com.torapp.core.net.HttpFetcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class UpdateInfo(
    val currentVersion: String,
    val latestVersion: String,
    val latestCommit: String,
    val commitMessage: String,
    val changelog: List<String>,
    val releaseUrl: String,
    val downloadUrl: String,
    val updateAvailable: Boolean,
    val apkUrl: String? = null,
    val apkSha256: String? = null,
    val apkSize: Long = 0L,
)

/**
 * Lightweight GitHub update check. It compares the latest main commit with the
 * SHA embedded at build time and the latest release tag with the installed
 * version. A failure is silent; the app must still launch offline.
 */
class UpdateChecker(private val fetcher: HttpFetcher) {
    private var known: UpdateInfo? = null
    private var nextCheckAt = 0L

    /**
     * The newest answer, asking GitHub again only when the last one is old: it
     * limits how often an address may ask. After a failure it tries again
     * sooner, and meanwhile the earlier answer stands.
     */
    suspend fun checkIfDue(now: Long = SystemClock.elapsedRealtime()): UpdateInfo? {
        if (now < nextCheckAt) return known
        // Set first, so that a second caller does not ask at the same time.
        nextCheckAt = now + RETRY_MILLIS
        val answer = runCatching { check() }.getOrNull() ?: return known
        known = answer
        nextCheckAt = now + FRESH_MILLIS
        return answer
    }

    suspend fun check(
        currentVersion: String = BuildConfig.VERSION_NAME,
        currentCommit: String = BuildConfig.GIT_COMMIT,
    ): UpdateInfo? = withContext(Dispatchers.IO) {
        val headers = mapOf(
            "Accept" to "application/vnd.github+json",
            "User-Agent" to "TorApp",
        )
        val commitsResponse = runCatching { fetcher.get(COMMITS_URL, headers) }.getOrNull()
            ?: return@withContext null
        if (commitsResponse.status !in 200..299) return@withContext null
        val commits = runCatching { JSONArray(commitsResponse.body) }.getOrNull()
            ?: return@withContext null
        if (commits.length() == 0) return@withContext null

        val latest = commits.optJSONObject(0) ?: return@withContext null
        val latestCommit = latest.optString("sha")
        val commitObject = latest.optJSONObject("commit")
        val commitMessage = commitObject
            ?.optString("message")
            ?.lineSequence()
            ?.firstOrNull()
            ?.trim()
            .orEmpty()
        val changelog = (0 until minOf(commits.length(), 6)).mapNotNull { index ->
            commits.optJSONObject(index)
                ?.optJSONObject("commit")
                ?.optString("message")
                ?.lineSequence()
                ?.firstOrNull()
                ?.trim()
                ?.takeIf { it.isNotBlank() }
        }

        val releaseResponse = runCatching { fetcher.get(RELEASE_URL, headers) }.getOrNull()
        val release = releaseResponse
            ?.takeIf { it.status in 200..299 }
            ?.let { runCatching { JSONObject(it.body) }.getOrNull() }
        val latestVersion = release?.optString("tag_name")?.removePrefix("v").orEmpty()
        val releaseUrl = release?.optString("html_url")
            ?.takeIf { it.isNotBlank() }
            ?: RELEASES_PAGE
        val apkAsset = release
            ?.optJSONArray("assets")
            ?.let { assets ->
                (0 until assets.length())
                    .mapNotNull { assets.optJSONObject(it) }
                    .let { found ->
                        val wanted = chooseApk(
                            found.map { it.optString("name") },
                            Build.SUPPORTED_ABIS.toList(),
                        )
                        found.firstOrNull { it.optString("name") == wanted }
                    }
            }
        val apkUrl = apkAsset?.optString("browser_download_url")
            ?.takeIf { it.isNotBlank() }
        val apkSha256 = apkAsset?.optString("digest")
            ?.takeIf { it.startsWith("sha256:", ignoreCase = true) }
            ?.substringAfter(':')
        val apkSize = apkAsset?.optLong("size")?.coerceAtLeast(0L) ?: 0L
        val downloadUrl = apkUrl ?: releaseUrl

        val versionNewer = latestVersion.isNotBlank() &&
            compareVersions(latestVersion, currentVersion) > 0
        val commitNewer = currentCommit.isNotBlank() &&
            !currentCommit.equals("unknown", ignoreCase = true) &&
            latestCommit.isNotBlank() &&
            !latestCommit.startsWith(currentCommit.take(8), ignoreCase = true)

        UpdateInfo(
            currentVersion = currentVersion,
            latestVersion = latestVersion,
            latestCommit = latestCommit,
            commitMessage = commitMessage,
            changelog = changelog,
            releaseUrl = releaseUrl,
            downloadUrl = downloadUrl,
            updateAvailable = versionNewer || commitNewer,
            apkUrl = apkUrl,
            apkSha256 = apkSha256,
            apkSize = apkSize,
        )
    }

    private fun compareVersions(a: String, b: String): Int {
        val left = a.split('.').map { it.toIntOrNull() ?: 0 }
        val right = b.split('.').map { it.toIntOrNull() ?: 0 }
        for (index in 0 until maxOf(left.size, right.size)) {
            val l = left.getOrElse(index) { 0 }
            val r = right.getOrElse(index) { 0 }
            if (l != r) return l.compareTo(r)
        }
        return 0
    }

    private companion object {
        const val FRESH_MILLIS = 5 * 60_000L
        const val RETRY_MILLIS = 60_000L
        const val REPO = "sandeep1027/TorApp"
        const val COMMITS_URL = "https://api.github.com/repos/$REPO/commits?sha=main&per_page=8"
        const val RELEASE_URL = "https://api.github.com/repos/$REPO/releases/latest"
        const val RELEASES_PAGE = "https://github.com/$REPO/releases/latest"
    }
}
