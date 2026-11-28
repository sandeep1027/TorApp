package com.torapp.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import com.torapp.R
import com.torapp.i18n.str

/** Network/charging gates for torrent traffic. */
object TransferPolicy {
    /**
     * The reasons are stored with queued downloads and compared later, so they
     * stay in English and are translated only when shown.
     */
    fun display(reason: String): String = when (reason) {
        WAITING_WIFI -> str(R.string.waiting_wifi)
        WAITING_CHARGER -> str(R.string.waiting_charger)
        WAITING_VPN -> str(R.string.waiting_vpn)
        else -> reason
    }

    private const val WAITING_WIFI = "Waiting for Wi-Fi"
    private const val WAITING_CHARGER = "Waiting for charger"
    const val WAITING_VPN = "Waiting for VPN"

    fun denyReason(
        context: Context,
        wifiOnly: Boolean,
        chargingOnly: Boolean,
        vpnOnly: Boolean,
    ): String? {
        if (vpnOnly && vpnNetwork(context) == null) return WAITING_VPN
        if (wifiOnly) {
            val manager = context.getSystemService(ConnectivityManager::class.java)
            val capabilities = manager?.getNetworkCapabilities(manager.activeNetwork)
            val onWifiOrEthernet = capabilities?.let {
                it.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                    it.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
            } ?: false
            if (!onWifiOrEthernet) return WAITING_WIFI
        }
        if (chargingOnly) {
            val battery = context.getSystemService(BatteryManager::class.java)
            if (battery?.isCharging != true) return WAITING_CHARGER
        }
        return null
    }
}
