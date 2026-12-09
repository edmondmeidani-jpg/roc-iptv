package com.roc.iptv

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

/** Licence of this TV (7-day trial, then the owner activates it) and the playlists added from the phone (QR code). */
data class Licence(val ok: Boolean, val trial: Boolean, val daysLeft: Int, val until: Long)

object Cloud {
    private const val URL = "https://irtbjnfcryheqnezqycd.supabase.co"
    private const val KEY = "sb_publishable_iTNQhlpyWdOdh1oQvXgDoA_JqFI3z7P"
    const val PANEL = "https://edmondmeidani-jpg.github.io/mbook/rocpanel/"

    fun panelLink(mac: String, key: String) = PANEL + "?m=" + Net.enc(mac) + "&k=" + Net.enc(key)

    private suspend fun rpc(fn: String, body: JSONObject): String = withContext(Dispatchers.IO) {
        val req = Request.Builder().url("$URL/rest/v1/rpc/$fn")
            .header("apikey", KEY).header("Content-Type", "application/json")
            .post(body.toString().toRequestBody("application/json".toMediaType())).build()
        Net.client.newCall(req).execute().use { r ->
            val t = r.body?.string().orEmpty()
            if (!r.isSuccessful) throw IllegalStateException(runCatching { JSONObject(t).optString("message") }.getOrNull()?.takeIf { it.isNotBlank() } ?: "cloud ${r.code}")
            t
        }
    }

    suspend fun check(mac: String, key: String, version: String): Licence {
        val o = JSONObject(rpc("roc_check", JSONObject().put("p_mac", mac).put("p_key", key).put("p_version", version)))
        val until = runCatching { java.time.OffsetDateTime.parse(o.optString("until")).toInstant().toEpochMilli() }.getOrDefault(0L)
        return Licence(o.optBoolean("ok", true), o.optBoolean("trial", true), o.optInt("days_left", 0), until)
    }

    private fun licence(o: JSONObject): Licence {
        val until = runCatching { java.time.OffsetDateTime.parse(o.optString("until")).toInstant().toEpochMilli() }.getOrDefault(0L)
        return Licence(o.optBoolean("ok", true), o.optBoolean("trial", true), o.optInt("days_left", 0), until)
    }

    /** activation code bought from the seller */
    suspend fun redeem(mac: String, key: String, code: String): Licence =
        licence(JSONObject(rpc("roc_redeem", JSONObject().put("p_mac", mac).put("p_key", key).put("p_code", code))))

    suspend fun playlists(mac: String, key: String): List<Playlist> {
        val a = JSONArray(rpc("roc_get_playlists", JSONObject().put("p_mac", mac).put("p_key", key)))
        return (0 until a.length()).map { i ->
            val o = a.getJSONObject(i)
            val kind = runCatching { Kind.valueOf(o.optString("kind")) }.getOrDefault(Kind.XTREAM)
            val url = o.optString("url")
            Playlist("c" + o.optLong("id"), o.optString("name").ifBlank { url.substringAfter("//").substringBefore("/").substringBefore(":") },
                kind, url, o.optString("username"), o.optString("password"), if (kind == Kind.MAC) o.optString("portal_mac").ifBlank { mac } else "")
        }
    }
}
