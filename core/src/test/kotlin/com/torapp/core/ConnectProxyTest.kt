package com.torapp.core

import com.torapp.core.net.ConnectProxy
import com.torapp.core.net.isLocalName
import com.torapp.core.net.isPublicAddress
import java.io.InputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import kotlin.concurrent.thread
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConnectProxyTest {
    private val loopback = InetAddress.getByName("127.0.0.1")

    private fun InputStream.head(): String {
        val text = StringBuilder()
        while (!text.endsWith("\r\n\r\n")) {
            val next = read()
            if (next < 0) break
            text.append(next.toChar())
        }
        return text.toString()
    }

    /** A server that records one request and answers it. */
    private fun server(answer: String, seen: StringBuilder): ServerSocket {
        val server = ServerSocket(0, 1, loopback)
        thread(isDaemon = true) {
            server.accept().use { socket ->
                seen.append(socket.getInputStream().head())
                socket.getOutputStream().write(answer.toByteArray())
            }
        }
        return server
    }

    private fun proxy(asked: MutableList<String> = mutableListOf()) = ConnectProxy(
        resolve = { asked.add(it); listOf(loopback) },
        allowed = { true },
    )

    private fun send(port: Int, request: String): Socket {
        val socket = Socket(loopback, port)
        socket.soTimeout = 5_000
        socket.getOutputStream().write(request.toByteArray())
        return socket
    }

    @Test
    fun tunnelsToTheAddressItResolved() {
        val seen = StringBuilder()
        val asked = mutableListOf<String>()
        server("pong", seen).use { target ->
            proxy(asked).use { relay ->
                send(relay.port, "CONNECT made-up.example:${target.localPort} HTTP/1.1\r\n\r\n").use {
                    assertTrue(it.getInputStream().head().startsWith("HTTP/1.1 200"))
                    it.getOutputStream().write("ping\r\n\r\n".toByteArray())
                    assertEquals("pong", it.getInputStream().readBytes().decodeToString())
                }
            }
        }
        assertEquals(listOf("made-up.example"), asked)
        assertEquals("ping\r\n\r\n", seen.toString())
    }

    @Test
    fun forwardsPlainRequestsOneAtATime() {
        val seen = StringBuilder()
        server("done", seen).use { target ->
            proxy().use { relay ->
                val request = "GET http://made-up.example:${target.localPort}/a?b=1 HTTP/1.1\r\n" +
                    "Host: made-up.example\r\nProxy-Connection: keep-alive\r\n\r\n"
                send(relay.port, request).use {
                    assertEquals("done", it.getInputStream().readBytes().decodeToString())
                }
            }
        }
        assertEquals(
            "GET /a?b=1 HTTP/1.1\r\nHost: made-up.example\r\nConnection: close\r\n\r\n",
            seen.toString(),
        )
    }

    @Test
    fun refusesPrivateAddresses() {
        ConnectProxy(resolve = { listOf(loopback) }).use { relay ->
            listOf("made-up.example:443", "127.0.0.1:80", "192.168.1.1:80", "[::1]:80").forEach { to ->
                send(relay.port, "CONNECT $to HTTP/1.1\r\n\r\n").use {
                    assertTrue(to, it.getInputStream().head().startsWith("HTTP/1.1 403"))
                }
            }
        }
    }

    @Test
    fun saysWhenANameCannotBeFound() {
        ConnectProxy(resolve = { throw java.net.UnknownHostException(it) }).use { relay ->
            send(relay.port, "CONNECT nowhere.example:443 HTTP/1.1\r\n\r\n").use {
                assertTrue(it.getInputStream().head().startsWith("HTTP/1.1 502"))
            }
        }
    }

    @Test
    fun tellsLocalFromPublic() {
        listOf("localhost", "printer", "nas.local", "router.lan").forEach {
            assertTrue(it, isLocalName(it))
        }
        listOf("example.com", "dns.google", "::1").forEach { assertFalse(it, isLocalName(it)) }
        assertTrue(isPublicAddress(InetAddress.getByName("1.1.1.1")))
        listOf("10.0.0.1", "172.16.0.1", "192.168.0.1", "169.254.1.1", "fd00::1", "0.0.0.0")
            .forEach { assertFalse(it, isPublicAddress(InetAddress.getByName(it))) }
    }
}
