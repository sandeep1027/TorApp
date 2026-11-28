package com.torapp.data

import com.torapp.R
import com.torapp.i18n.str
import com.torapp.core.debrid.DebridAccount
import com.torapp.core.debrid.DebridClient
import com.torapp.core.debrid.DebridException
import com.torapp.core.debrid.DebridFile
import com.torapp.core.debrid.DebridProvider
import com.torapp.core.debrid.DebridResolution
import com.torapp.core.debrid.DebridTorrent
import com.torapp.core.debrid.chooseDebridFile
import com.torapp.core.debrid.createDebridClient
import com.torapp.core.debrid.isVideo
import com.torapp.core.net.HttpFetcher

/**
 * Small facade over the provider clients. Tokens live in SettingsStore and are
 * only read when the user explicitly chooses a Debrid action.
 */
class DebridRepository(
    private val fetcher: HttpFetcher,
    private val settings: SettingsStore,
) {
    fun isEnabled(): Boolean = settings.current.debridEnabled

    fun configuredProviders(): List<DebridProvider> {
        if (!isEnabled()) return emptyList()
        return buildList {
            if (settings.current.torboxToken.isNotBlank()) add(DebridProvider.TORBOX)
            if (settings.current.realDebridToken.isNotBlank()) add(DebridProvider.REAL_DEBRID)
        }
    }

    fun token(provider: DebridProvider): String? = when (provider) {
        DebridProvider.TORBOX -> settings.current.torboxToken.trim().takeIf { it.isNotEmpty() }
        DebridProvider.REAL_DEBRID -> settings.current.realDebridToken.trim().takeIf { it.isNotEmpty() }
    }

    fun client(provider: DebridProvider): DebridClient {
        if (!isEnabled()) {
            throw DebridException(provider, str(R.string.debrid_is_disabled_enable_it_in))
        }
        val token = token(provider)
            ?: throw DebridException(provider, str(R.string.token_is_missing_from_settings, provider.label()))
        return createDebridClient(provider, token, fetcher)
    }

    suspend fun resolve(
        provider: DebridProvider,
        magnet: String,
        onProgress: (String) -> Unit = {},
    ): DebridResolution = client(provider).resolveMagnet(magnet, onProgress)

    fun preferredProvider(): DebridProvider? = configuredProviders().firstOrNull()

    fun providerByName(name: String?): DebridProvider? =
        DebridProvider.entries.firstOrNull { it.name.equals(name, ignoreCase = true) }
            ?: DebridProvider.entries.firstOrNull { it.label() == name }

    fun cachedOnlyDefault(): Boolean = settings.current.debridCachedOnly

    suspend fun listFiles(
        provider: DebridProvider,
        magnet: String,
        cachedOnly: Boolean = cachedOnlyDefault(),
        onProgress: (String) -> Unit = {},
    ): DebridTorrent = client(provider).resolveTorrent(
        magnet = magnet,
        cachedOnly = cachedOnly,
        onProgress = onProgress,
    )

    /** Resolve a chosen subset of an already-listed torrent. */
    suspend fun resolveFiles(
        provider: DebridProvider,
        torrent: DebridTorrent,
        files: List<DebridFile>,
    ): List<DebridResolution> {
        if (files.isEmpty()) throw DebridException(provider, str(R.string.choose_at_least_one_file))
        return client(provider).resolveFiles(torrent, files)
    }

    /** Re-resolve a file by id/name for an expired link. */
    suspend fun resolveMatching(
        provider: DebridProvider,
        magnet: String,
        fileId: String?,
        fileName: String?,
        cachedOnly: Boolean = false,
    ): DebridResolution {
        val client = client(provider)
        val torrent = client.resolveTorrent(magnet, cachedOnly)
        val file = torrent.files.firstOrNull { it.id == fileId }
            ?: torrent.files.firstOrNull {
                it.name.equals(fileName, ignoreCase = true) ||
                    it.path.endsWith("/$fileName", ignoreCase = true)
            }
            ?: chooseDebridFile(torrent.files)
            ?: throw DebridException(provider, str(R.string.the_provider_returned_no_files_for))
        return client.resolveFile(torrent, file)
    }

    suspend fun account(provider: DebridProvider): DebridAccount = client(provider).account()
}

fun DebridProvider.label(): String = when (this) {
    DebridProvider.TORBOX -> "TorBox"
    DebridProvider.REAL_DEBRID -> "Real-Debrid"
}
