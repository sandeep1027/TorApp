package com.torapp.data

import com.torapp.core.net.HttpFetcher
import com.torapp.core.net.HttpResponse
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

class OkHttpHttpFetcher(
    private val client: OkHttpClient = defaultClient(),
) : HttpFetcher {

    override suspend fun get(url: String, headers: Map<String, String>): HttpResponse =
        execute(
            Request.Builder()
                .url(url)
                .apply { headers.forEach { (key, value) -> header(key, value) } }
                .build(),
        )

    override suspend fun post(
        url: String,
        body: String,
        contentType: String,
        headers: Map<String, String>,
    ): HttpResponse = execute(
        Request.Builder()
            .url(url)
            .post(body.toRequestBody(contentType.toMediaType()))
            .apply { headers.forEach { (key, value) -> header(key, value) } }
            .build(),
    )

    private suspend fun execute(request: Request): HttpResponse =
        suspendCancellableCoroutine { continuation ->
            val call = client.newCall(request)
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: java.io.IOException) {
                    if (continuation.isActive) continuation.resumeWithException(e)
                }

                override fun onResponse(call: Call, response: Response) {
                    response.use { res ->
                        val body = try {
                            res.body?.string().orEmpty()
                        } catch (e: Exception) {
                            if (continuation.isActive) continuation.resumeWithException(e)
                            return
                        }
                        val headerMap = res.headers.toMultimap()
                            .mapValues { (_, values) -> values.firstOrNull().orEmpty() }
                            .mapKeys { (key, _) -> key.lowercase() }
                        if (continuation.isActive) {
                            continuation.resume(HttpResponse(res.code, body, headerMap))
                        }
                    }
                }
            })
        }

    companion object {
        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .dns(AppDns)
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .callTimeout(35, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }
}
