package com.torapp.data

import com.torapp.core.debrid.DebridAccount
import com.torapp.core.debrid.DebridClient
import com.torapp.core.debrid.DebridException
import com.torapp.core.debrid.DebridProvider
import com.torapp.core.debrid.DebridResolution
import com.torapp.core.debrid.createDebridClient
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
            throw DebridException(provider, "Debrid is disabled. Enable it in Settings first.")
        }
        val token = token(provider)
            ?: throw DebridException(provider, "${provider.label()} token is missing from Settings.")
        return createDebridClient(provider, token, fetcher)
    }

    suspend fun resolve(
        provider: DebridProvider,
        magnet: String,
        onProgress: (String) -> Unit = {},
    ): DebridResolution = client(provider).resolveMagnet(magnet, onProgress)

    suspend fun account(provider: DebridProvider): DebridAccount = client(provider).account()
}

fun DebridProvider.label(): String = when (this) {
    DebridProvider.TORBOX -> "TorBox"
    DebridProvider.REAL_DEBRID -> "Real-Debrid"
}
