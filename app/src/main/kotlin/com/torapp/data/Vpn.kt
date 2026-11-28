package com.torapp.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.util.Log

/** The VPN this app's traffic goes through, or null when it does not use one. */
fun vpnNetwork(context: Context): Network? {
    val manager = context.getSystemService(ConnectivityManager::class.java) ?: return null
    // The active network is per app: a VPN that excludes TorApp is not returned.
    val network = manager.activeNetwork ?: return null
    val capabilities = manager.getNetworkCapabilities(network) ?: return null
    return network.takeIf { capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN) }
}

/** The device's own addresses on that VPN; empty when there is none. */
fun vpnAddresses(context: Context): List<String> {
    val network = vpnNetwork(context) ?: return emptyList()
    val manager = context.getSystemService(ConnectivityManager::class.java) ?: return emptyList()
    return manager.getLinkProperties(network)?.usableAddresses().orEmpty()
}

private fun LinkProperties.usableAddresses(): List<String> = linkAddresses
    .filterNot { it.address.isLinkLocalAddress || it.address.isLoopbackAddress }
    .mapNotNull { it.address.hostAddress }
    .sorted()

/** Calls back as soon as a VPN connects, drops or changes its address. */
class VpnMonitor(private val context: Context) {
    private val manager = context.getSystemService(ConnectivityManager::class.java)
    private var callback: ConnectivityManager.NetworkCallback? = null

    /**
     * [onChange] receives the VPN addresses, empty without a VPN, and only when
     * they differ from the ones before.
     */
    fun start(onChange: (List<String>) -> Unit) {
        if (callback != null) return
        var reported = vpnAddresses(context)
        // The callbacks arrive on one thread, in order. Their own arguments are
        // used, because asking the manager from inside them can give old answers.
        val created = object : ConnectivityManager.NetworkCallback() {
            private var vpn: Boolean? = null
            private var addresses: List<String>? = null

            private fun report(next: List<String>) {
                if (next == reported) return
                reported = next
                onChange(next)
            }

            private fun update() {
                when (vpn) {
                    false -> report(emptyList())
                    true -> addresses?.let(::report)
                    null -> Unit
                }
            }

            override fun onAvailable(network: Network) {
                vpn = null
                addresses = null
            }

            override fun onCapabilitiesChanged(
                network: Network,
                networkCapabilities: NetworkCapabilities,
            ) {
                vpn = networkCapabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
                update()
            }

            override fun onLinkPropertiesChanged(
                network: Network,
                linkProperties: LinkProperties,
            ) {
                addresses = linkProperties.usableAddresses()
                update()
            }

            override fun onLost(network: Network) {
                vpn = false
                update()
            }
        }
        runCatching { manager?.registerDefaultNetworkCallback(created) }
            .onSuccess { callback = created }
            .onFailure { Log.w("TorAppVpn", "cannot watch the network", it) }
    }

    fun stop() {
        callback?.let { runCatching { manager?.unregisterNetworkCallback(it) } }
        callback = null
    }
}
