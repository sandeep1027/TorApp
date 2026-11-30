package com.torapp.data

import android.content.Context
import android.content.SharedPreferences
import android.os.Environment
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable

@Serializable
enum class ThemeMode { SYSTEM, DARK, LIGHT }

/** Where names are looked up for the app's own requests and its browser. */
@Serializable
enum class DnsProvider { CLOUDFLARE, GOOGLE, QUAD9, CUSTOM }

@Serializable
enum class PlayerPreference { BUILT_IN, EXTERNAL }

@Serializable
data class AppSettings(
    val downloadDir: String,
    val theme: ThemeMode = ThemeMode.DARK,
    /** A black background for the dark theme, which OLED screens leave unlit. */
    val pureBlack: Boolean = false,
    /** Take the colours from the wallpaper, on Android 12 and later. */
    val dynamicColor: Boolean = false,
    val maxDownloads: Int = 3,
    val keepSeeding: Boolean = false,
    val sequentialDownload: Boolean = true,
    val downloadLimitKbps: Int = 0,
    val uploadLimitKbps: Int = 0,
    val seedRatioLimit: Float = 0f,
    val seedTimeLimitMinutes: Int = 0,
    val wifiOnly: Boolean = false,
    val chargingOnly: Boolean = false,
    /** Move torrents and downloads only while a VPN is connected. */
    val vpnOnly: Boolean = false,
    val hideDead: Boolean = false,
    /** Optional; while off, names are looked up by the system as usual. */
    val dnsEnabled: Boolean = false,
    val dnsProvider: DnsProvider = DnsProvider.CLOUDFLARE,
    /** DNS over HTTPS address used when [dnsProvider] is CUSTOM. */
    val dnsCustomUrl: String = "",
    val trackers: List<String> = emptyList(),
    val playerPreference: PlayerPreference = PlayerPreference.BUILT_IN,
    /** Empty means show the Android player chooser for completed files. */
    val externalPlayerPackage: String = "",
    val debridEnabled: Boolean = false,
    val debridCachedOnly: Boolean = false,
    val torboxToken: String = "",
    val realDebridToken: String = "",
    /** User-supplied OpenSubtitles.com API key; empty disables online search. */
    val subtitleApiKey: String = "",
    val downloadNotifications: Boolean = true,
    val completionNotifications: Boolean = true,
    val watchlistNotifications: Boolean = true,
    val playbackNotifications: Boolean = true,
    /** Persisted SAF tree URI for exporting completed files. */
    val exportTreeUri: String = "",
    /** Delete the file(s) when playback reaches the end. */
    val autoDeleteWatched: Boolean = false,
    /** Remove what was started by streaming once it has been watched. */
    val deleteStreamed: Boolean = false,
    /** Delete history and files older than this many days; 0 disables cleanup. */
    val cleanupAfterDays: Int = 0,
    /** Preferred subtitle language, as an ISO 639-1 code. */
    val subtitleLanguage: String = "en",
    /** Fetch subtitles from OpenSubtitles when a video has none in that language. */
    val autoSubtitles: Boolean = false,
    /** User-supplied TMDB key or token; empty disables posters and descriptions. */
    val tmdbKey: String = "",
) {
    /** A copy that is safe to write to a file the user may share. */
    fun withoutSecrets(): AppSettings = copy(
        torboxToken = "",
        realDebridToken = "",
        subtitleApiKey = "",
        tmdbKey = "",
    )

    /** Keep the keys of [current] wherever this copy has none. */
    fun keepingSecretsFrom(current: AppSettings): AppSettings = copy(
        torboxToken = torboxToken.ifBlank { current.torboxToken },
        realDebridToken = realDebridToken.ifBlank { current.realDebridToken },
        subtitleApiKey = subtitleApiKey.ifBlank { current.subtitleApiKey },
        tmdbKey = tmdbKey.ifBlank { current.tmdbKey },
    )
}

/** The DNS service to use, or null while that is switched off. */
val AppSettings.chosenDns: DnsProvider? get() = dnsProvider.takeIf { dnsEnabled }

class SettingsStore(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("torapp_settings", Context.MODE_PRIVATE)
    private val secrets = SecretBox()
    private val _settings = MutableStateFlow(read())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private val _disclaimerAccepted = MutableStateFlow(prefs.getBoolean(KEY_DISCLAIMER, false))
    val disclaimerAccepted: StateFlow<Boolean> = _disclaimerAccepted.asStateFlow()

    private val _dismissedUpdate = MutableStateFlow(
        prefs.getString(KEY_DISMISSED_UPDATE, "").orEmpty(),
    )
    val dismissedUpdate: StateFlow<String> = _dismissedUpdate.asStateFlow()

    init {
        // Older versions saved keys as plain text; rewrite them encrypted.
        val plain = SECRET_KEYS.any {
            val stored = prefs.getString(it, "").orEmpty()
            stored.isNotEmpty() && !stored.startsWith("enc1:")
        }
        if (plain) write(current)
    }

    fun dismissUpdate(commit: String) {
        prefs.edit().putString(KEY_DISMISSED_UPDATE, commit).apply()
        _dismissedUpdate.value = commit
    }

    val current: AppSettings get() = _settings.value

    fun acceptDisclaimer() {
        prefs.edit().putBoolean(KEY_DISCLAIMER, true).apply()
        _disclaimerAccepted.value = true
    }

    fun update(transform: (AppSettings) -> AppSettings) {
        val next = transform(current)
        _settings.value = next
        write(next)
    }

    fun resetDownloadDir() {
        update { it.copy(downloadDir = defaultDownloadDir(appContext)) }
    }

    /** Restore a full settings document from a backup. */
    fun replaceAll(settings: AppSettings) {
        _settings.value = settings
        write(settings)
    }

    /** The chosen folder, or the default one if it has gone, as with a removed SD card. */
    fun ensureDownloadDir(): File {
        val chosen = File(current.downloadDir)
        if (isWritableDir(chosen)) return chosen
        return File(defaultDownloadDir(appContext))
    }

    private fun read(): AppSettings {
        val dir = prefs.getString(KEY_DOWNLOAD_DIR, null)
            ?.takeIf { it.isNotBlank() }
            ?: defaultDownloadDir(appContext)
        return AppSettings(
            downloadDir = dir,
            theme = runCatching {
                ThemeMode.valueOf(prefs.getString(KEY_THEME, ThemeMode.DARK.name) ?: ThemeMode.DARK.name)
            }.getOrDefault(ThemeMode.DARK),
            pureBlack = prefs.getBoolean(KEY_PURE_BLACK, false),
            dynamicColor = prefs.getBoolean(KEY_DYNAMIC_COLOR, false),
            maxDownloads = prefs.getInt(KEY_MAX_DOWNLOADS, 3).coerceIn(0, 20),
            keepSeeding = prefs.getBoolean(KEY_KEEP_SEEDING, false),
            sequentialDownload = prefs.getBoolean(KEY_SEQUENTIAL, true),
            downloadLimitKbps = prefs.getInt(KEY_DOWNLOAD_LIMIT, 0).coerceAtLeast(0),
            uploadLimitKbps = prefs.getInt(KEY_UPLOAD_LIMIT, 0).coerceAtLeast(0),
            seedRatioLimit = prefs.getFloat(KEY_SEED_RATIO, 0f).coerceAtLeast(0f),
            seedTimeLimitMinutes = prefs.getInt(KEY_SEED_TIME, 0).coerceAtLeast(0),
            wifiOnly = prefs.getBoolean(KEY_WIFI_ONLY, false),
            chargingOnly = prefs.getBoolean(KEY_CHARGING_ONLY, false),
            vpnOnly = prefs.getBoolean(KEY_VPN_ONLY, false),
            hideDead = prefs.getBoolean(KEY_HIDE_DEAD, false),
            dnsEnabled = prefs.getBoolean(KEY_DNS_ENABLED, false),
            dnsProvider = runCatching {
                DnsProvider.valueOf(prefs.getString(KEY_DNS, null) ?: DnsProvider.CLOUDFLARE.name)
            }.getOrDefault(DnsProvider.CLOUDFLARE),
            dnsCustomUrl = prefs.getString(KEY_DNS_URL, "").orEmpty(),
            trackers = prefs.getStringSet(KEY_TRACKERS, emptySet())
                ?.filter { it.isNotBlank() }
                ?.sorted()
                .orEmpty(),
            playerPreference = runCatching {
                PlayerPreference.valueOf(
                    prefs.getString(KEY_PLAYER, PlayerPreference.BUILT_IN.name)
                        ?: PlayerPreference.BUILT_IN.name,
                )
            }.getOrDefault(PlayerPreference.BUILT_IN),
            externalPlayerPackage = prefs.getString(KEY_EXTERNAL_PLAYER, "").orEmpty(),
            debridEnabled = prefs.getBoolean(KEY_DEBRID_ENABLED, false),
            debridCachedOnly = prefs.getBoolean(KEY_DEBRID_CACHED_ONLY, false),
            torboxToken = secret(KEY_TORBOX_TOKEN),
            realDebridToken = secret(KEY_REAL_DEBRID_TOKEN),
            subtitleApiKey = secret(KEY_SUBTITLE_API_KEY),
            downloadNotifications = prefs.getBoolean(KEY_NOTIFY_DOWNLOADS, true),
            completionNotifications = prefs.getBoolean(KEY_NOTIFY_COMPLETIONS, true),
            watchlistNotifications = prefs.getBoolean(KEY_NOTIFY_WATCHLIST, true),
            playbackNotifications = prefs.getBoolean(KEY_NOTIFY_PLAYBACK, true),
            exportTreeUri = prefs.getString(KEY_EXPORT_TREE, "").orEmpty(),
            autoDeleteWatched = prefs.getBoolean(KEY_AUTO_DELETE_WATCHED, false),
            deleteStreamed = prefs.getBoolean(KEY_DELETE_STREAMED, false),
            cleanupAfterDays = prefs.getInt(KEY_CLEANUP_DAYS, 0).coerceAtLeast(0),
            subtitleLanguage = prefs.getString(KEY_SUBTITLE_LANGUAGE, "en").orEmpty()
                .ifBlank { "en" },
            autoSubtitles = prefs.getBoolean(KEY_AUTO_SUBTITLES, false),
            tmdbKey = secret(KEY_TMDB),
        )
    }

    private fun secret(key: String): String =
        secrets.open(prefs.getString(key, "").orEmpty())

    private fun SharedPreferences.Editor.putSecret(
        key: String,
        value: String,
    ): SharedPreferences.Editor {
        val sealed = secrets.seal(value)
        // Never fall back to storing a key as plain text.
        return if (sealed == null) remove(key) else putString(key, sealed)
    }

    private fun write(settings: AppSettings) {
        prefs.edit()
            .putString(KEY_DOWNLOAD_DIR, settings.downloadDir)
            .putString(KEY_THEME, settings.theme.name)
            .putBoolean(KEY_PURE_BLACK, settings.pureBlack)
            .putBoolean(KEY_DYNAMIC_COLOR, settings.dynamicColor)
            .putInt(KEY_MAX_DOWNLOADS, settings.maxDownloads)
            .putBoolean(KEY_KEEP_SEEDING, settings.keepSeeding)
            .putBoolean(KEY_SEQUENTIAL, settings.sequentialDownload)
            .putInt(KEY_DOWNLOAD_LIMIT, settings.downloadLimitKbps)
            .putInt(KEY_UPLOAD_LIMIT, settings.uploadLimitKbps)
            .putFloat(KEY_SEED_RATIO, settings.seedRatioLimit)
            .putInt(KEY_SEED_TIME, settings.seedTimeLimitMinutes)
            .putBoolean(KEY_WIFI_ONLY, settings.wifiOnly)
            .putBoolean(KEY_CHARGING_ONLY, settings.chargingOnly)
            .putBoolean(KEY_VPN_ONLY, settings.vpnOnly)
            .putBoolean(KEY_HIDE_DEAD, settings.hideDead)
            .putBoolean(KEY_DNS_ENABLED, settings.dnsEnabled)
            .putString(KEY_DNS, settings.dnsProvider.name)
            .putString(KEY_DNS_URL, settings.dnsCustomUrl)
            .putStringSet(KEY_TRACKERS, settings.trackers.toSet())
            .putString(KEY_PLAYER, settings.playerPreference.name)
            .putString(KEY_EXTERNAL_PLAYER, settings.externalPlayerPackage)
            .putBoolean(KEY_DEBRID_ENABLED, settings.debridEnabled)
            .putBoolean(KEY_DEBRID_CACHED_ONLY, settings.debridCachedOnly)
            .putSecret(KEY_TORBOX_TOKEN, settings.torboxToken)
            .putSecret(KEY_REAL_DEBRID_TOKEN, settings.realDebridToken)
            .putSecret(KEY_SUBTITLE_API_KEY, settings.subtitleApiKey)
            .putSecret(KEY_TMDB, settings.tmdbKey)
            .putString(KEY_SUBTITLE_LANGUAGE, settings.subtitleLanguage)
            .putBoolean(KEY_AUTO_SUBTITLES, settings.autoSubtitles)
            .putBoolean(KEY_NOTIFY_DOWNLOADS, settings.downloadNotifications)
            .putBoolean(KEY_NOTIFY_COMPLETIONS, settings.completionNotifications)
            .putBoolean(KEY_NOTIFY_WATCHLIST, settings.watchlistNotifications)
            .putBoolean(KEY_NOTIFY_PLAYBACK, settings.playbackNotifications)
            .putString(KEY_EXPORT_TREE, settings.exportTreeUri)
            .putBoolean(KEY_AUTO_DELETE_WATCHED, settings.autoDeleteWatched)
            .putBoolean(KEY_DELETE_STREAMED, settings.deleteStreamed)
            .putInt(KEY_CLEANUP_DAYS, settings.cleanupAfterDays)
            .apply()
    }

    private companion object {
        const val KEY_DOWNLOAD_DIR = "download_dir"
        const val KEY_THEME = "theme"
        const val KEY_PURE_BLACK = "pure_black"
        const val KEY_DYNAMIC_COLOR = "dynamic_color"
        const val KEY_MAX_DOWNLOADS = "max_downloads"
        const val KEY_KEEP_SEEDING = "keep_seeding"
        const val KEY_SEQUENTIAL = "sequential_download"
        const val KEY_DOWNLOAD_LIMIT = "download_limit_kbps"
        const val KEY_UPLOAD_LIMIT = "upload_limit_kbps"
        const val KEY_SEED_RATIO = "seed_ratio_limit"
        const val KEY_SEED_TIME = "seed_time_limit_minutes"
        const val KEY_WIFI_ONLY = "wifi_only"
        const val KEY_CHARGING_ONLY = "charging_only"
        const val KEY_VPN_ONLY = "vpn_only"
        const val KEY_HIDE_DEAD = "hide_dead"
        const val KEY_TRACKERS = "extra_trackers"
        const val KEY_DNS_ENABLED = "dns_enabled"
        const val KEY_DNS = "dns_provider"
        const val KEY_DNS_URL = "dns_custom_url"
        const val KEY_DISCLAIMER = "disclaimer_accepted"
        const val KEY_DISMISSED_UPDATE = "dismissed_update"
        const val KEY_PLAYER = "player_preference"
        const val KEY_EXTERNAL_PLAYER = "external_player_package"
        const val KEY_DEBRID_ENABLED = "debrid_enabled"
        const val KEY_DEBRID_CACHED_ONLY = "debrid_cached_only"
        const val KEY_TORBOX_TOKEN = "torbox_token"
        const val KEY_REAL_DEBRID_TOKEN = "real_debrid_token"
        const val KEY_SUBTITLE_API_KEY = "subtitle_api_key"
        const val KEY_NOTIFY_DOWNLOADS = "notify_downloads"
        const val KEY_NOTIFY_COMPLETIONS = "notify_completions"
        const val KEY_NOTIFY_WATCHLIST = "notify_watchlist"
        const val KEY_NOTIFY_PLAYBACK = "notify_playback"
        const val KEY_EXPORT_TREE = "export_tree"
        const val KEY_AUTO_DELETE_WATCHED = "auto_delete_watched"
        const val KEY_DELETE_STREAMED = "delete_streamed"
        const val KEY_CLEANUP_DAYS = "cleanup_after_days"
        const val KEY_SUBTITLE_LANGUAGE = "subtitle_language"
        const val KEY_AUTO_SUBTITLES = "auto_subtitles"
        const val KEY_TMDB = "tmdb_key"
        val SECRET_KEYS = listOf(
            KEY_TORBOX_TOKEN,
            KEY_REAL_DEBRID_TOKEN,
            KEY_SUBTITLE_API_KEY,
            KEY_TMDB,
        )
    }
}

fun defaultDownloadDir(context: Context): String {
    val external = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
    val dir = external ?: File(context.filesDir, "downloads")
    dir.mkdirs()
    return dir.absolutePath
}
