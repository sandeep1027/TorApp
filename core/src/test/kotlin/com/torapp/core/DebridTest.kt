package com.torapp.core

import com.torapp.core.debrid.DebridProvider
import com.torapp.core.debrid.RealDebridClient
import com.torapp.core.debrid.TorBoxClient
import com.torapp.core.net.HttpFetcher
import com.torapp.core.net.HttpResponse
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DebridTest {

    private data class Call(
        val method: String,
        val url: String,
        val body: String,
        val headers: Map<String, String>,
    )

    private class FakeFetcher(
        private val handler: (Call) -> HttpResponse,
    ) : HttpFetcher {
        val calls = mutableListOf<Call>()

        override suspend fun get(url: String, headers: Map<String, String>): HttpResponse {
            val call = Call("GET", url, "", headers)
            calls += call
            return handler(call)
        }

        override suspend fun post(
            url: String,
            body: String,
            contentType: String,
            headers: Map<String, String>,
        ): HttpResponse {
            val call = Call("POST", url, body, headers)
            calls += call
            return handler(call)
        }
    }

    @Test
    fun torBoxAddsAndResolvesLargestVideo() = runTest {
        val fetcher = FakeFetcher { call ->
            when {
                call.url.contains("/torrents/createtorrent") -> HttpResponse(
                    200,
                    """{"success":true,"error":null,"detail":"Torrent Added Successfully","data":{"hash":"abc","torrent_id":42}}""",
                )
                call.url.contains("/torrents/mylist") -> HttpResponse(
                    200,
                    """{"success":true,"error":null,"data":{"id":42,"name":"Sintel","download_state":"completed","download_finished":true,"download_present":true,"files":[{"id":7,"name":"Sintel.mp4","size":1000,"mimetype":"video/mp4"}]}}""",
                )
                call.url.contains("/torrents/requestdl") -> HttpResponse(
                    200,
                    """{"success":true,"data":"https://cdn.example/Sintel.mp4"}""",
                )
                else -> error("Unexpected URL: ${call.url}")
            }
        }

        val result = TorBoxClient(fetcher, "tb-token").resolveMagnet(
            "magnet:?xt=urn:btih:abc",
            pollMillis = 1,
        )

        assertEquals(DebridProvider.TORBOX, result.provider)
        assertEquals("Sintel.mp4", result.file.name)
        assertEquals("https://cdn.example/Sintel.mp4", result.directUrl)
        val add = fetcher.calls.first { it.url.contains("createtorrent") }
        assertEquals("POST", add.method)
        assertTrue(add.body.contains("name=\"magnet\""))
        assertTrue(add.body.contains("magnet:?xt=urn:btih:abc"))
        assertEquals("Bearer tb-token", add.headers["Authorization"])
    }

    @Test
    fun realDebridSelectsFileThenUnrestricts() = runTest {
        var infoCalls = 0
        val fetcher = FakeFetcher { call ->
            when {
                call.url.endsWith("/torrents/addMagnet") -> HttpResponse(
                    201,
                    """{"id":"rd1","uri":"https://api.real-debrid.com/rest/1.0/torrents/rd1"}""",
                )
                call.url.contains("/torrents/info/rd1") -> {
                    infoCalls++
                    if (infoCalls == 1) {
                        HttpResponse(
                            200,
                            """{"id":"rd1","filename":"Sintel","status":"waiting_files_selection","progress":0,"files":[{"id":5,"path":"/Sintel/Sintel.mkv","bytes":2000,"selected":0}]}""",
                        )
                    } else {
                        HttpResponse(
                            200,
                            """{"id":"rd1","filename":"Sintel","status":"downloaded","progress":100,"links":["https://real-debrid.com/d/1"],"files":[{"id":5,"path":"/Sintel/Sintel.mkv","bytes":2000,"selected":1}]}""",
                        )
                    }
                }
                call.url.contains("/torrents/selectFiles/rd1") -> HttpResponse(204, "")
                call.url.endsWith("/unrestrict/link") -> HttpResponse(
                    200,
                    """{"download":"https://cdn.example/Sintel.mkv","filename":"Sintel.mkv","filesize":2000}""",
                )
                else -> error("Unexpected URL: ${call.url}")
            }
        }

        val result = RealDebridClient(fetcher, "rd-token").resolveMagnet(
            "magnet:?xt=urn:btih:def",
            pollMillis = 1,
        )

        assertEquals(DebridProvider.REAL_DEBRID, result.provider)
        assertEquals("https://cdn.example/Sintel.mkv", result.directUrl)
        assertEquals("Sintel.mkv", result.file.name)
        val select = fetcher.calls.first { it.url.contains("selectFiles") }
        assertEquals("POST", select.method)
        assertEquals("files=5", select.body)
        assertEquals("Bearer rd-token", select.headers["Authorization"])
    }
}
