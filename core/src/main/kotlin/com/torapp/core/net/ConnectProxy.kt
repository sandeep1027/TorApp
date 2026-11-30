package com.torapp.core.net

import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import kotlin.concurrent.thread

/** Names that only the local network can answer, which a public server cannot. */
fun isLocalName(host: String): Boolean {
    val name = host.trimEnd('.').lowercase()
    if (':' in name) return false
    return '.' !in name ||
        LOCAL_SUFFIXES.any { name.endsWith(it) }
}

private val LOCAL_SUFFIXES = listOf(".local", ".lan", ".localhost", ".home.arpa", ".internal")

/** An address out on the internet, not this device or its own network. */
fun isPublicAddress(address: InetAddress): Boolean {
    if (address.isLoopbackAddress || address.isAnyLocalAddress || address.isLinkLocalAddress ||
        address.isSiteLocalAddress || address.isMulticastAddress
    ) {
        return false
    }
    // fc00::/7 is the IPv6 range for private networks.
    val bytes = address.address
    return !(bytes.size == 16 && (bytes[0].toInt() and 0xfe) == 0xfc)
}

/**
 * A small web proxy on this device, so that a browser looks names up through
 * [resolve] instead of the system. It listens only on the loopback address and
 * refuses to connect to anything [allowed] rejects, which by default is every
 * address that is not public. Traffic is passed through unread and unchanged.
 */
class ConnectProxy(
    private val resolve: (String) -> List<InetAddress>,
    private val allowed: (InetAddress) -> Boolean = ::isPublicAddress,
) : Closeable {
    private val server = ServerSocket(0, BACKLOG, InetAddress.getByName("127.0.0.1"))
    private val open = ConcurrentHashMap.newKeySet<Socket>()
    private val workers = Executors.newCachedThreadPool { task ->
        Thread(task, "dns-relay").apply { isDaemon = true }
    }

    val port: Int get() = server.localPort

    init {
        workers.execute {
            while (!server.isClosed) {
                val client = try {
                    server.accept()
                } catch (_: IOException) {
                    break
                }
                open.add(client)
                runCatching { workers.execute { handle(client) } }
                    .onFailure { drop(client) }
            }
        }
    }

    private fun handle(client: Socket) {
        var remote: Socket? = null
        try {
            client.soTimeout = HEADER_TIMEOUT_MS
            val head = readHead(client.getInputStream()) ?: return
            val lines = head.split("\r\n")
            val parts = lines.first().split(' ')
            if (parts.size != 3) return reply(client, "400 Bad Request")
            val (method, target, version) = parts
            val tunnel = method.equals("CONNECT", ignoreCase = true)
            val address = (if (tunnel) target else authorityOf(target))
                ?: return reply(client, "400 Bad Request")
            val (host, port) = splitAddress(address, if (tunnel) 443 else 80)
                ?: return reply(client, "400 Bad Request")

            val candidates = try {
                if (isLiteral(host)) listOf(InetAddress.getByName(host)) else resolve(host)
            } catch (_: Exception) {
                return reply(client, "502 Bad Gateway")
            }
            val usable = candidates.filter(allowed)
            if (usable.isEmpty()) return reply(client, "403 Forbidden")
            remote = connect(usable, port) ?: return reply(client, "502 Bad Gateway")
            open.add(remote)

            client.soTimeout = IDLE_TIMEOUT_MS
            remote.soTimeout = IDLE_TIMEOUT_MS
            if (tunnel) {
                client.getOutputStream().write(
                    "HTTP/1.1 200 Connection Established\r\n\r\n".toByteArray(Charsets.ISO_8859_1),
                )
            } else {
                // One request per connection, so that the next cannot be for another site.
                val path = "/" + target.substringAfter("://").substringAfter('/', "")
                val headers = lines.drop(1).filter {
                    it.isNotEmpty() &&
                        !it.startsWith("Proxy-", ignoreCase = true) &&
                        !it.startsWith("Connection:", ignoreCase = true)
                }
                val request = (listOf("$method $path $version") + headers + "Connection: close")
                    .joinToString("\r\n", postfix = "\r\n\r\n")
                remote.getOutputStream().write(request.toByteArray(Charsets.ISO_8859_1))
            }
            val up = remote
            val sending = thread(isDaemon = true, name = "dns-relay-up") { copy(client, up) }
            copy(up, client)
            sending.join()
        } catch (_: Exception) {
            // Either side can go away at any moment; there is nobody to tell.
        } finally {
            remote?.let(::drop)
            drop(client)
        }
    }

    private fun copy(from: Socket, to: Socket) {
        try {
            from.getInputStream().copyTo(to.getOutputStream())
            to.shutdownOutput()
        } catch (_: IOException) {
            // Closing both ends stops the copy in the other direction too.
            runCatching { from.close() }
            runCatching { to.close() }
        }
    }

    private fun connect(addresses: List<InetAddress>, port: Int): Socket? {
        for (address in addresses) {
            val socket = Socket()
            try {
                socket.connect(InetSocketAddress(address, port), CONNECT_TIMEOUT_MS)
                return socket
            } catch (_: IOException) {
                runCatching { socket.close() }
            }
        }
        return null
    }

    /** The request line and headers, without reading past them. */
    private fun readHead(input: InputStream): String? {
        val bytes = StringBuilder()
        while (bytes.length < MAX_HEAD) {
            val next = input.read()
            if (next < 0) return null
            bytes.append(next.toChar())
            if (next == '\n'.code && bytes.endsWith("\r\n\r\n")) {
                return bytes.substring(0, bytes.length - 4)
            }
        }
        return null
    }

    private fun authorityOf(target: String): String? {
        if (!target.startsWith("http://", ignoreCase = true)) return null
        return target.substring(7).substringBefore('/').substringAfterLast('@')
    }

    private fun splitAddress(address: String, fallback: Int): Pair<String, Int>? {
        val host: String
        val rest: String
        if (address.startsWith('[')) {
            host = address.substringAfter('[').substringBefore(']')
            rest = address.substringAfter(']', "")
        } else {
            host = address.substringBefore(':')
            rest = address.removePrefix(host)
        }
        val port = if (rest.isEmpty()) fallback else rest.removePrefix(":").toIntOrNull()
        if (host.isEmpty() || port == null || port !in 1..65_535) return null
        return host to port
    }

    private fun isLiteral(host: String): Boolean = ':' in host || IPV4.matches(host)

    private fun reply(client: Socket, status: String) {
        runCatching {
            client.getOutputStream().write(
                "HTTP/1.1 $status\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
                    .toByteArray(Charsets.ISO_8859_1),
            )
        }
    }

    private fun drop(socket: Socket) {
        open.remove(socket)
        runCatching { socket.close() }
    }

    override fun close() {
        runCatching { server.close() }
        open.toList().forEach(::drop)
        workers.shutdown()
    }

    private companion object {
        const val BACKLOG = 50
        const val MAX_HEAD = 32 * 1024
        const val HEADER_TIMEOUT_MS = 30_000
        const val CONNECT_TIMEOUT_MS = 10_000
        const val IDLE_TIMEOUT_MS = 5 * 60_000
        val IPV4 = Regex("\\d{1,3}(\\.\\d{1,3}){3}")
    }
}
