package com.roc.iptv

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray

/** What Roc IPTV keeps on the device: the subscriptions, the active one, favourites, recently watched, settings. */
class Store(ctx: Context) {
    val prefs: SharedPreferences = ctx.getSharedPreferences("roc", Context.MODE_PRIVATE)

    var playlists: List<Playlist>
        get() = runCatching { JSONArray(prefs.getString("playlists", "[]")).objects().map { Playlist.from(it) } }.getOrDefault(emptyList())
        set(v) = prefs.edit().putString("playlists", JSONArray(v.map { it.json() }).toString()).apply()

    var activeId: String
        get() = prefs.getString("active", "") ?: ""
        set(v) = prefs.edit().putString("active", v).apply()

    private fun items(key: String): List<Item> = runCatching { JSONArray(prefs.getString(key, "[]")).objects().map { Item.from(it) } }.getOrDefault(emptyList())
    private fun saveItems(key: String, v: List<Item>) = prefs.edit().putString(key, JSONArray(v.map { it.json() }).toString()).apply()

    fun favorites(pid: String) = items("fav_$pid")
    fun isFavorite(pid: String, it: Item) = favorites(pid).any { f -> f.id == it.id && f.section == it.section }
    fun toggleFavorite(pid: String, it: Item): Boolean {
        val l = favorites(pid).toMutableList()
        val had = l.removeAll { f -> f.id == it.id && f.section == it.section }
        if (!had) l.add(0, it)
        saveItems("fav_$pid", l)
        return !had
    }

    fun recent(pid: String) = items("recent_$pid")
    fun addRecent(pid: String, it: Item) {
        val l = recent(pid).filterNot { r -> r.id == it.id && r.section == it.section }.toMutableList()
        l.add(0, it)
        saveItems("recent_$pid", l.take(40))
    }

    /** where a film / episode was stopped, to continue from there */
    fun position(key: String) = prefs.getLong("pos_$key", 0L)
    fun savePosition(key: String, ms: Long) = prefs.edit().putLong("pos_$key", ms).apply()

    var lastChannel: String
        get() = prefs.getString("last_ch", "") ?: ""
        set(v) = prefs.edit().putString("last_ch", v).apply()

    /** play the 6-second intro when the app opens */
    var intro: Boolean
        get() = prefs.getBoolean("intro", true)
        set(v) = prefs.edit().putBoolean("intro", v).apply()

    /** buffer before playing: 0 fast, 1 normal, 2 stable */
    var buffer: Int
        get() = prefs.getInt("buffer", 1)
        set(v) = prefs.edit().putInt("buffer", v).apply()

    /** the MAC address of this device for MAC portals (made once, like a MAG box) */
    val deviceMac: String
        get() {
            prefs.getString("mac", null)?.let { return it }
            val r = java.util.Random()
            val m = "00:1A:79:" + (0 until 3).joinToString(":") { "%02X".format(r.nextInt(256)) }
            prefs.edit().putString("mac", m).apply()
            return m
        }
}
