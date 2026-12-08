package com.roc.iptv

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

object Net {
    /** what players send to stream servers (many servers refuse browsers) */
    const val PLAYER_UA = "VLC/3.0.20 LibVLC/3.0.20"
    const val UA = "Mozilla/5.0 (Linux; Android 12; TV) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Safari/537.36 RocIPTV/1.0"

    val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .followRedirects(true).followSslRedirects(true)
        .retryOnConnectionFailure(true)
        .connectionPool(okhttp3.ConnectionPool(16, 5, TimeUnit.MINUTES))
        .dispatcher(okhttp3.Dispatcher().apply { maxRequests = 32; maxRequestsPerHost = 12 })
        .build()

    /** GET as text, two tries. */
    suspend fun get(url: String, headers: Map<String, String> = emptyMap()): String = withContext(Dispatchers.IO) {
        var last: IOException? = null
        for (t in 0..1) {
            try {
                val b = Request.Builder().url(url).header("User-Agent", headers["User-Agent"] ?: UA)
                headers.forEach { (k, v) -> if (k != "User-Agent") b.header(k, v) }
                client.newCall(b.build()).execute().use { r ->
                    if (!r.isSuccessful) throw IOException("HTTP " + r.code)
                    return@withContext r.body?.string() ?: ""
                }
            } catch (e: IOException) {
                last = e
                delay(600)
            }
        }
        throw last ?: IOException("network")
    }

    /** Reads a (possibly huge) list line by line, never keeping it whole in memory. */
    suspend fun eachLine(url: String, onLine: (String) -> Unit) = withContext(Dispatchers.IO) {
        val r = Request.Builder().url(url).header("User-Agent", UA).build()
        client.newCall(r).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("HTTP " + resp.code)
            val rd = resp.body?.charStream()?.buffered(131_072) ?: return@withContext
            while (true) {
                ensureActive()
                onLine(rd.readLine() ?: break)
            }
        }
    }

    fun enc(s: String): String = java.net.URLEncoder.encode(s, "UTF-8")
}
