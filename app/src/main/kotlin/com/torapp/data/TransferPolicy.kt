package com.torapp.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager

/** Network/charging gates for torrent traffic. */
object TransferPolicy {
    fun denyReason(
        context: Context,
        wifiOnly: Boolean,
        chargingOnly: Boolean,
    ): String? {
        if (wifiOnly) {
            val manager = context.getSystemService(ConnectivityManager::class.java)
            val capabilities = manager?.getNetworkCapabilities(manager.activeNetwork)
            val onWifiOrEthernet = capabilities?.let {
                it.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                    it.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
            } ?: false
            if (!onWifiOrEthernet) return "Waiting for Wi-Fi"
        }
        if (chargingOnly) {
            val battery = context.getSystemService(BatteryManager::class.java)
            if (battery?.isCharging != true) return "Waiting for charger"
        }
        return null
    }
}
