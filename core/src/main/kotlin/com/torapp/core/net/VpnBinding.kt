package com.torapp.core.net

/** The torrent library's network settings that keep traffic on certain addresses. */
data class InterfaceSettings(val listen: String, val outgoing: String)

private const val TORRENT_PORT = 6881

/** Where the library listens when nothing restricts it. */
val ANY_INTERFACE = InterfaceSettings("0.0.0.0:$TORRENT_PORT,[::]:$TORRENT_PORT", "")

/**
 * Settings that keep torrent traffic on [addresses], those of a VPN. With no
 * usable address nothing is listened on and outgoing connections are tied to
 * the device itself, so nothing can leave it.
 */
fun interfaceSettings(addresses: List<String>): InterfaceSettings {
    // Link-local addresses (fe80::) need a zone and cannot reach the internet.
    val usable = addresses.map { it.substringBefore('%').trim() }
        .filter { it.isNotEmpty() && !it.startsWith("fe80", ignoreCase = true) }
        .distinct()
    if (usable.isEmpty()) return InterfaceSettings(listen = "", outgoing = "127.0.0.1")
    return InterfaceSettings(
        listen = usable.joinToString(",") {
            if (':' in it) "[$it]:$TORRENT_PORT" else "$it:$TORRENT_PORT"
        },
        outgoing = usable.joinToString(","),
    )
}
