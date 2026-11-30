package com.torapp.data

import com.torapp.core.net.isLocalName
import java.net.InetAddress
import java.util.concurrent.TimeUnit
import okhttp3.Dns
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.dnsoverhttps.DnsOverHttps

/** A DNS over HTTPS address as typed by the person, or null if it cannot be used. */
fun dnsAddress(text: String): HttpUrl? = text.trim().toHttpUrlOrNull()?.takeIf { it.isHttps }

/**
 * The name lookups of every request the app makes: the system's, or the chosen
 * DNS over HTTPS service. Torrent traffic is not covered, because the torrent
 * engine looks names up itself.
 *
 * A chosen service is never quietly replaced by the system's when it fails, as
 * that would send the lookups where the person asked for them not to go.
 */
object AppDns : Dns {
    private val bootstrapClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .callTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    private class Service(val url: HttpUrl, val addresses: List<String>)

    @Volatile private var service: Service? = null
    @Volatile private var resolver: Dns? = null

    /** Whether lookups go somewhere other than the system's servers. */
    val active: Boolean get() = resolver != null

    /** [provider] is null while the setting is off. */
    fun apply(provider: DnsProvider?, customAddress: String) {
        // Addresses are given too, so that finding the service needs no lookup.
        val next = when (provider) {
            null -> null
            DnsProvider.CLOUDFLARE -> preset(
                "https://cloudflare-dns.com/dns-query",
                "1.1.1.1",
                "1.0.0.1",
            )
            DnsProvider.GOOGLE -> preset("https://dns.google/dns-query", "8.8.8.8", "8.8.4.4")
            DnsProvider.QUAD9 -> preset(
                "https://dns.quad9.net/dns-query",
                "9.9.9.9",
                "149.112.112.112",
            )
            DnsProvider.CUSTOM -> dnsAddress(customAddress)?.let { Service(it, emptyList()) }
        }
        service = next
        resolver = next?.let { build(it, bootstrapClient) }
    }

    /** The chosen service asked through [client], as when it must use a VPN. */
    fun through(client: OkHttpClient): Dns? = service?.let { chosen ->
        val over = build(chosen, client)
        object : Dns {
            override fun lookup(hostname: String): List<InetAddress> =
                if (isLocalName(hostname)) client.dns.lookup(hostname) else over.lookup(hostname)
        }
    }

    override fun lookup(hostname: String): List<InetAddress> {
        val chosen = resolver
        return if (chosen == null || isLocalName(hostname)) {
            Dns.SYSTEM.lookup(hostname)
        } else {
            chosen.lookup(hostname)
        }
    }

    private fun preset(url: String, vararg addresses: String): Service? =
        url.toHttpUrlOrNull()?.let { Service(it, addresses.toList()) }

    private fun build(service: Service, client: OkHttpClient): Dns {
        val builder = DnsOverHttps.Builder()
            .client(client)
            .url(service.url)
            .includeIPv6(true)
        if (service.addresses.isNotEmpty()) {
            builder.bootstrapDnsHosts(service.addresses.map(InetAddress::getByName))
        }
        return builder.build()
    }
}
