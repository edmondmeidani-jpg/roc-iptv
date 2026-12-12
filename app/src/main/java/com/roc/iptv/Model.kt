package com.roc.iptv

import org.json.JSONArray
import org.json.JSONObject

/** The three kinds of subscription Roc IPTV opens. It is only a player: no channels come with it. */
enum class Kind { XTREAM, M3U, MAC, FREE }

data class Playlist(
    val id: String,
    val name: String,
    val kind: Kind,
    val url: String,
    val user: String = "",
    val pass: String = "",
    val mac: String = "",
) {
    fun json(): JSONObject = JSONObject().put("id", id).put("name", name).put("kind", kind.name)
        .put("url", url).put("user", user).put("pass", pass).put("mac", mac)

    companion object {
        fun from(o: JSONObject) = Playlist(
            o.optString("id"), o.optString("name"), runCatching { Kind.valueOf(o.optString("kind")) }.getOrDefault(Kind.XTREAM),
            o.optString("url"), o.optString("user"), o.optString("pass"), o.optString("mac"),
        )
    }
}

enum class Section { LIVE, MOVIES, SERIES }

data class Category(val id: String, val name: String, val count: Int = -1)

/** A live channel, a film or a series. `cmd` is what the provider needs to make the address (MAC), `url` a direct address. */
data class Item(
    val id: String,
    val name: String,
    val section: Section,
    val categoryId: String,
    val logo: String = "",
    val number: Int = 0,
    val url: String = "",
    val cmd: String = "",
    val ext: String = "",
    val epgId: String = "",
    val archiveDays: Int = 0,
    val rating: String = "",
    val year: String = "",
    val plot: String = "",
) {
    fun json(): JSONObject = JSONObject().put("id", id).put("name", name).put("section", section.name).put("cat", categoryId)
        .put("logo", logo).put("num", number).put("url", url).put("cmd", cmd).put("ext", ext).put("epg", epgId).put("arc", archiveDays)
        .put("rt", rating).put("yr", year).put("pl", plot)

    companion object {
        fun from(o: JSONObject) = Item(
            o.optString("id"), o.optString("name"), runCatching { Section.valueOf(o.optString("section")) }.getOrDefault(Section.LIVE),
            o.optString("cat"), o.optString("logo"), o.optInt("num"), o.optString("url"), o.optString("cmd"), o.optString("ext"),
            o.optString("epg"), o.optInt("arc"), o.optString("rt"), o.optString("yr"), o.optString("pl"),
        )
    }
}

data class Episode(val id: String, val title: String, val season: Int, val number: Int, val ext: String = "", val cmd: String = "", val url: String = "", val plot: String = "", val image: String = "")

/** One programme of the TV guide. Times in milliseconds. */
data class Epg(val start: Long, val end: Long, val title: String, val desc: String = "", val ref: String = "") {
    val now get() = System.currentTimeMillis().let { it in start until end }
}

fun JSONArray?.objects(): List<JSONObject> = if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }

/** extra facts of one film / series from the server (big background picture, story, genre, length) */
data class Details(val backdrop: String = "", val poster: String = "", val plot: String = "", val genre: String = "", val duration: String = "", val year: String = "", val rating: String = "")
