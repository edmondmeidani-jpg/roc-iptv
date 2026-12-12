package com.roc.iptv

import android.util.Base64
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap

/** One subscription, whatever its kind. */
interface Source {
    /** checks the login; returns the expiry text (or "") – throws when the subscription does not open */
    suspend fun login(): String
    suspend fun categories(section: Section): List<Category>
    suspend fun items(section: Section, categoryId: String?): List<Item>
    suspend fun episodes(series: Item): List<Episode>
    /** addresses to try, best first (each try asks again, for one-time links) */
    suspend fun urls(item: Item): List<String>
    suspend fun episodeUrls(series: Item, ep: Episode): List<String>
    suspend fun epg(item: Item): List<Epg> = emptyList()
    suspend fun catchup(item: Item, e: Epg): List<String> = emptyList()
    fun playHeaders(): Map<String, String> = mapOf("User-Agent" to Net.PLAYER_UA)
    /** big picture + story of a film / series (only some servers give it) */
    suspend fun details(item: Item): Details? = null
    /** how many channels / films / series there are */
    suspend fun count(section: Section): Int? = runCatching { items(section, null).size }.getOrNull()
}

object Sources {
    private val cache = HashMap<String, Source>()
    private fun key(p: Playlist) = p.id + p.url + p.user + p.mac
    /** forgets the loaded lists of a subscription, so they are asked again from the server */
    fun drop(p: Playlist) { cache.remove(key(p)); Disk.clear() }
    /** used by the screen pictures: a made-up subscription */
    fun put(p: Playlist, s: Source) { cache[key(p)] = s }
    fun of(p: Playlist, mac: String): Source = cache.getOrPut(key(p)) {
        when (p.kind) {
            Kind.XTREAM -> XtreamSource(p.url, p.user, p.pass)
            Kind.MAC -> StalkerSource(p.url, p.mac.ifBlank { mac })
            Kind.FREE -> FreeSource(p.url)
            Kind.M3U -> xtreamFromLink(p.url)?.let { (b, u, pw) -> XtreamSource(b, u, pw, m3uFallback = p.url) } ?: M3uSource(p.url)
        }
    }

    /** an M3U link of an Xtream panel (get.php?username=…&password=…) opens through the panel's own fast API */
    fun xtreamFromLink(url: String): Triple<String, String, String>? {
        val u = url.trim()
        if (!u.contains("/get.php", true)) return null
        val q = u.substringAfter('?', "")
        fun p(n: String) = q.split('&').firstOrNull { it.startsWith("$n=", true) }?.substringAfter('=')
            ?.let { runCatching { java.net.URLDecoder.decode(it, "UTF-8") }.getOrDefault(it) }.orEmpty()
        val user = p("username"); val pass = p("password")
        return if (user.isBlank() || pass.isBlank()) null else Triple(u.substringBefore("/get.php"), user, pass)
    }

    fun sortByNumber(l: List<Item>) = l.sortedWith(compareBy({ if (it.number > 0) it.number else Int.MAX_VALUE }, { it.name.lowercase() }))
}

/* ======================================================================= Xtream Codes */
class XtreamSource(url: String, private val user: String, private val pass: String, private val m3uFallback: String? = null) : Source {
    private val base = url.trim().trimEnd('/').substringBefore("/player_api.php").substringBefore("/get.php").let {
        if (it.startsWith("http")) it else "http://$it"
    }
    private val api = "$base/player_api.php?username=${Net.enc(user)}&password=${Net.enc(pass)}"
    /** user/password as they go into a stream address */
    private val up = Net.enc(user).replace("+", "%20") + "/" + Net.enc(pass).replace("+", "%20")
    private var tz: TimeZone = TimeZone.getDefault()
    private val all = java.util.concurrent.ConcurrentHashMap<Section, List<Item>>()
    private val catMem = java.util.concurrent.ConcurrentHashMap<Section, List<Category>>()
    private val locks = Section.values().associateWith { Mutex() }
    private val catLocks = Section.values().associateWith { Mutex() }
    private val refreshed = java.util.Collections.synchronizedSet(HashSet<String>())
    private val bg = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val keyBase = "x|$base|$user"
    private var fallback: M3uSource? = null

    private suspend fun arr(action: String, extra: String = ""): JSONArray = withContext(Dispatchers.IO) {
        val t = Net.get("$api&action=$action$extra")
        runCatching { JSONArray(t) }.getOrElse { JSONArray() }
    }

    override suspend fun login(): String {
        val t = try { Net.get(api) } catch (e: Exception) {
            if (m3uFallback != null) { fallback = M3uSource(m3uFallback); return fallback!!.login() }
            throw e
        }
        val o = runCatching { JSONObject(t) }.getOrNull()
        val ui = o?.optJSONObject("user_info")
        if (ui == null || ui.optInt("auth", 1) == 0) {
            if (m3uFallback != null) { fallback = M3uSource(m3uFallback); return fallback!!.login() }
            throw Exception("Login failed")
        }
        val status = ui.optString("status")
        if (status.isNotBlank() && !status.equals("Active", true)) throw Exception("Subscription: $status")
        o.optJSONObject("server_info")?.optString("timezone")?.takeIf { it.isNotBlank() }?.let { tz = TimeZone.getTimeZone(it) }
        val exp = ui.optString("exp_date").toLongOrNull()
        return if (exp != null && exp > 0) SimpleDateFormat("dd.MM.yyyy", Locale.getDefault()).format(exp * 1000) else ""
    }

    override suspend fun categories(section: Section): List<Category> {
        fallback?.let { return it.categories(section) }
        val action = when (section) { Section.LIVE -> "get_live_categories"; Section.MOVIES -> "get_vod_categories"; Section.SERIES -> "get_series_categories" }
        // films and series: the categories at once, the (big) whole list keeps loading behind
        if (section != Section.LIVE && all[section] == null && !Disk.has("$keyBase|$section")) {
            bg.launch { runCatching { loadAll(section) } }
            return rawCats(section, action)
        }
        // the list and the categories are asked at the same time
        val (items, raw) = kotlinx.coroutines.coroutineScope {
            val i = async { loadAll(section) }
            val c = async { rawCats(section, action) }
            i.await() to c.await()
        }
        val counts = items.groupingBy { it.categoryId }.eachCount()
        return raw.map { it.copy(count = counts[it.id] ?: 0) }
    }

    private suspend fun rawCats(section: Section, action: String): List<Category> = catLocks.getValue(section).withLock {
        catMem[section]?.let { return@withLock it }
        val key = "$keyBase|cats|$section"
        val fetch: suspend () -> List<Category> = { arr(action).objects().map { Category(it.optString("category_id"), it.optString("category_name")) } }
        val kept = Disk.cats(key)
        if (kept != null && kept.isNotEmpty()) {
            catMem[section] = kept
            if (refreshed.add("c$section")) bg.launch { runCatching { val f = fetch(); if (f.isNotEmpty()) { catMem[section] = f; Disk.saveCats(key, f) } } }
            return@withLock kept
        }
        val f = fetch()
        catMem[section] = f
        Disk.saveCats(key, f)
        f
    }

    private suspend fun fetchAll(section: Section, extra: String = ""): List<Item> = withContext(Dispatchers.Default) {
        when (section) {
            Section.LIVE -> arr("get_live_streams", extra).objects().mapIndexed { i, o ->
                Item(o.optString("stream_id"), o.optString("name"), Section.LIVE, o.optString("category_id"), o.optString("stream_icon"),
                    o.optInt("num", i + 1), epgId = o.optString("epg_channel_id"),
                    archiveDays = if (o.optInt("tv_archive") == 1) o.optInt("tv_archive_duration", 1) else 0)
            }
            Section.MOVIES -> arr("get_vod_streams", extra).objects().map { o ->
                Item(o.optString("stream_id"), o.optString("name"), Section.MOVIES, o.optString("category_id"), o.optString("stream_icon"),
                    ext = o.optString("container_extension", "mp4"), rating = o.optString("rating"), year = o.optString("year"))
            }
            Section.SERIES -> arr("get_series", extra).objects().map { o ->
                Item(o.optString("series_id"), o.optString("name"), Section.SERIES, o.optString("category_id"), o.optString("cover"),
                    rating = o.optString("rating"), plot = o.optString("plot"), year = o.optString("releaseDate").take(4))
            }
        }
    }

    /** kept list at once (and a fresh one asked quietly), else asked from the server */
    private suspend fun loadAll(section: Section): List<Item> = locks.getValue(section).withLock {
        all[section]?.let { return@withLock it }
        val key = "$keyBase|$section"
        val kept = Disk.items(key)
        if (kept != null && kept.second < Disk.FRESH && kept.first.isNotEmpty()) {
            all[section] = kept.first
            if (refreshed.add("i$section")) bg.launch { runCatching { val f = fetchAll(section); if (f.isNotEmpty()) { all[section] = f; Disk.saveItems(key, f) } } }
            return@withLock kept.first
        }
        val l = fetchAll(section)
        all[section] = l
        if (l.isNotEmpty()) Disk.saveItems(key, l)
        l
    }

    override suspend fun items(section: Section, categoryId: String?): List<Item> {
        fallback?.let { return it.items(section, categoryId) }
        // first time, nothing kept yet: one category comes straight from the server (much faster than the whole list),
        // and the whole list is loaded quietly behind
        if (categoryId != null && all[section] == null && !Disk.has("$keyBase|$section")) {
            bg.launch { runCatching { loadAll(section) } }
            return runCatching { fetchAll(section, "&category_id=" + Net.enc(categoryId)).filter { it.categoryId == categoryId } }.getOrNull()
                ?.takeIf { it.isNotEmpty() } ?: loadAll(section).filter { it.categoryId == categoryId }
        }
        val l = loadAll(section)
        return if (categoryId == null) l else l.filter { it.categoryId == categoryId }
    }

    private val detailMem = java.util.concurrent.ConcurrentHashMap<String, Details>()
    override suspend fun details(item: Item): Details? {
        if (fallback != null || item.section == Section.LIVE) return null
        detailMem[item.section.name + item.id]?.let { return it }
        val url = if (item.section == Section.MOVIES) "$api&action=get_vod_info&vod_id=${item.id}" else "$api&action=get_series_info&series_id=${item.id}"
        val o = runCatching { JSONObject(Net.get(url)) }.getOrNull() ?: return null
        val info = o.optJSONObject("info") ?: return null
        fun pic(v: Any?): String = when (v) {
            is org.json.JSONArray -> (0 until v.length()).map { v.optString(it) }.firstOrNull { it.startsWith("http") }.orEmpty()
            is String -> v.takeIf { it.startsWith("http") }.orEmpty()
            else -> ""
        }
        val d = Details(
            backdrop = pic(info.opt("backdrop_path")),
            poster = listOf(info.optString("movie_image"), info.optString("cover_big"), info.optString("cover")).firstOrNull { it.startsWith("http") }.orEmpty(),
            plot = listOf(info.optString("plot"), info.optString("description")).firstOrNull { it.isNotBlank() && it != "null" }.orEmpty(),
            genre = info.optString("genre").takeIf { it != "null" }.orEmpty(),
            duration = info.optString("duration").takeIf { it != "null" && it != "00:00:00" }.orEmpty(),
            year = listOf(info.optString("releasedate"), info.optString("releaseDate")).firstOrNull { it.length >= 4 }?.take(4).orEmpty(),
            rating = info.optString("rating").takeIf { it != "null" && it != "0" }.orEmpty(),
        )
        detailMem[item.section.name + item.id] = d
        return d
    }

    override suspend fun episodes(series: Item): List<Episode> {
        fallback?.let { return it.episodes(series) }
        val o = runCatching { JSONObject(Net.get("$api&action=get_series_info&series_id=${series.id}")) }.getOrNull() ?: return emptyList()
        val eps = o.optJSONObject("episodes") ?: return emptyList()
        val out = ArrayList<Episode>()
        eps.keys().forEach { season ->
            eps.optJSONArray(season).objects().forEach { e ->
                val info = e.optJSONObject("info")
                out += Episode(e.optString("id"), e.optString("title"), season.toIntOrNull() ?: e.optInt("season"), e.optInt("episode_num"),
                    e.optString("container_extension", "mp4"), plot = info?.optString("plot").orEmpty(), image = info?.optString("movie_image").orEmpty())
            }
        }
        return out.sortedWith(compareBy({ it.season }, { it.number }))
    }

    override suspend fun urls(item: Item): List<String> {
        fallback?.let { return it.urls(item) }
        return when (item.section) {
            Section.LIVE -> listOf("$base/live/$up/${item.id}.ts", "$base/live/$up/${item.id}.m3u8", "$base/$up/${item.id}")
            Section.MOVIES -> listOf("$base/movie/$up/${item.id}.${item.ext.ifBlank { "mp4" }}")
            Section.SERIES -> emptyList()
        }
    }

    override suspend fun episodeUrls(series: Item, ep: Episode): List<String> {
        fallback?.let { return it.episodeUrls(series, ep) }
        return listOf("$base/series/$up/${ep.id}.${ep.ext.ifBlank { "mp4" }}")
    }

    override suspend fun epg(item: Item): List<Epg> {
        if (fallback != null || item.section != Section.LIVE) return emptyList()
        val o = runCatching { JSONObject(Net.get("$api&action=get_short_epg&stream_id=${item.id}&limit=12")) }.getOrNull() ?: return emptyList()
        fun b64(s: String) = runCatching { String(Base64.decode(s, Base64.DEFAULT)) }.getOrDefault(s)
        return o.optJSONArray("epg_listings").objects().mapNotNull { e ->
            val s = e.optLong("start_timestamp") * 1000; val en = e.optLong("stop_timestamp") * 1000
            if (s <= 0 || en <= s) null else Epg(s, en, b64(e.optString("title")), b64(e.optString("description")))
        }.sortedBy { it.start }
    }

    override suspend fun catchup(item: Item, e: Epg): List<String> {
        if (fallback != null) return emptyList()
        val f = SimpleDateFormat("yyyy-MM-dd:HH-mm", Locale.US).apply { timeZone = tz }
        val dur = ((e.end - e.start) / 60000).coerceAtLeast(1)
        val start = f.format(e.start)
        return listOf(
            "$base/timeshift/$up/$dur/$start/${item.id}.ts",
            "$base/timeshift.php?username=${Net.enc(user)}&password=${Net.enc(pass)}&stream=${item.id}&start=$start&duration=$dur",
        )
    }
}

/* ======================================================================= M3U playlist */
class M3uSource(private val url: String) : Source {
    private var all: List<Item>? = null
    private var cats: Map<Section, List<Category>> = emptyMap()
    private val lock = Mutex()

    private val bg = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile private var refreshing = false

    private fun catsOf(items: List<Item>): Map<Section, List<Category>> {
        val m = LinkedHashMap<Section, LinkedHashMap<String, Int>>()
        items.forEach { val x = m.getOrPut(it.section) { LinkedHashMap() }; x[it.categoryId] = (x[it.categoryId] ?: 0) + 1 }
        return m.mapValues { (_, v) -> v.map { (id, n) -> Category(id, id.substringAfter('|'), n) } }
    }

    private suspend fun load(): List<Item> = lock.withLock {
        all?.let { return@withLock it }
        val key = "m|" + url.trim()
        val kept = Disk.items(key)
        if (kept != null && kept.second < Disk.FRESH && kept.first.isNotEmpty()) {
            all = kept.first; cats = catsOf(kept.first)
            if (!refreshing) { refreshing = true; bg.launch { runCatching { val f = fetch(); all = f; cats = catsOf(f); Disk.saveItems(key, f) } } }
            return@withLock kept.first
        }
        val f = fetch()
        all = f; cats = catsOf(f)
        Disk.saveItems(key, f)
        f
    }

    private suspend fun fetch(): List<Item> = run {
        withContext(Dispatchers.IO) {
            val items = ArrayList<Item>()
            val catSets = HashMap<Section, LinkedHashMap<String, Int>>()
            var info: String? = null
            var grp: String? = null
            var first = true
            fun attr(inf: String, n: String): String {
                val k = "$n=\""; val i = inf.indexOf(k, ignoreCase = true)
                if (i < 0) return ""
                val e = inf.indexOf('"', i + k.length)
                return if (e < 0) "" else inf.substring(i + k.length, e)
            }
            Net.eachLine(url.trim()) { raw ->
                val line = raw.trim()
                if (first && line.isNotEmpty()) { first = false; if (line.startsWith("<")) throw IllegalStateException("Not a playlist") }
                when {
                    line.startsWith("#EXTINF", true) -> { info = line; grp = null }
                    line.startsWith("#EXTGRP:", true) -> grp = line.substringAfter(':').trim()
                    line.isEmpty() || line.startsWith("#") -> Unit
                    else -> {
                        val inf = info ?: ""
                        var cut = -1; var q = false
                        for (k in inf.indices) { val c = inf[k]; if (c == '"') q = !q else if (c == ',' && !q) { cut = k; break } }
                        val name = (if (cut >= 0) inf.substring(cut + 1) else "").trim().ifBlank { "Channel ${items.size + 1}" }
                        val group = attr(inf, "group-title").ifBlank { grp.orEmpty() }.ifBlank { "—" }
                        val low = line.lowercase()
                        val sec = when { low.contains("/movie/") -> Section.MOVIES; low.contains("/series/") -> Section.SERIES; else -> Section.LIVE }
                        val catId = sec.name + "|" + group
                        val m = catSets.getOrPut(sec) { LinkedHashMap() }
                        m[catId] = (m[catId] ?: 0) + 1
                        items += Item("m" + Integer.toHexString(line.hashCode()) + Integer.toHexString(name.hashCode()), name, sec, catId, attr(inf, "tvg-logo"),
                            attr(inf, "tvg-chno").toIntOrNull() ?: (items.size + 1), url = line, epgId = attr(inf, "tvg-id"))
                        info = null
                    }
                }
            }
            if (items.isEmpty()) throw IllegalStateException("Empty playlist")
            items
        }
    }

    override suspend fun login(): String { load(); return "" }
    override suspend fun categories(section: Section): List<Category> { load(); return cats[section].orEmpty() }
    override suspend fun items(section: Section, categoryId: String?) = load().filter { it.section == section && (categoryId == null || it.categoryId == categoryId) }
    override suspend fun episodes(series: Item) = listOf(Episode(series.id, series.name, 1, 1, url = series.url))
    override suspend fun urls(item: Item) = listOf(item.url)
    override suspend fun episodeUrls(series: Item, ep: Episode) = listOf(ep.url.ifBlank { series.url })
}

/* ======================================================================= MAC portal (Stalker / Ministra) */
class StalkerSource(url: String, private val mac: String) : Source {
    private val root: String = url.trim().let { if (it.startsWith("http")) it else "http://$it" }.trimEnd('/')
    /** the portal addresses a MAG box tries, in this order */
    private val endpoints: List<String> = run {
        val origin = Regex("^(https?://[^/]+)").find(root)?.value ?: root
        val list = ArrayList<String>()
        if (root.contains("stalker_portal")) list += root.substringBefore("stalker_portal") + "stalker_portal/server/load.php"
        if (root.endsWith(".php")) list += root
        list += root.removeSuffix("/c") + "/portal.php"
        list += "$origin/portal.php"
        list += "$origin/stalker_portal/server/load.php"
        list += "$origin/c/portal.php"
        list.distinct()
    }
    @Volatile private var endpoint: String? = null
    @Volatile private var token = ""
    private val auth = Mutex()
    private val tmpLink = ConcurrentHashMap<String, Boolean>()
    @Volatile private var live: List<Item>? = null
    private val liveLock = Mutex()
    private val genreLock = Mutex()
    @Volatile private var genres: List<Category>? = null
    @Volatile private var refreshing = false
    private val keyBase = "s|$url|$mac"
    private val bg = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var watchdog: Job? = null

    private val ua = "Mozilla/5.0 (QtEmbedded; U; Linux; C) AppleWebKit/533.3 (KHTML, like Gecko) MAG200 stbapp ver: 2 rev: 250 Safari/533.3"
    private fun headers(): Map<String, String> {
        val h = linkedMapOf(
            "User-Agent" to ua,
            "X-User-Agent" to "Model: MAG250; Link: WiFi",
            "Cookie" to "mac=${Net.enc(mac)}; stb_lang=en; timezone=${Net.enc(TimeZone.getDefault().id)}",
            "Referer" to "$root/",
        )
        if (token.isNotEmpty()) h["Authorization"] = "Bearer $token"
        return h
    }
    /** to the stream server only the box name and the mac cookie, like a MAG box */
    override fun playHeaders() = headers() - "Authorization"

    private suspend fun ensureAuth() = auth.withLock {
        if (endpoint != null && token.isNotEmpty()) return@withLock
        var lastErr: Exception? = null
        for (e in listOfNotNull(endpoint) + endpoints) {
            try {
                token = ""
                val t = Net.get("$e?type=stb&action=handshake&token=&JsHttpRequest=1-xml", headers())
                val tk = runCatching { JSONObject(t).optJSONObject("js")?.optString("token") }.getOrNull()
                if (tk.isNullOrBlank()) continue
                token = tk; endpoint = e
                runCatching {
                    Net.get("$e?type=stb&action=get_profile&hd=1&ver=ImageDescription%3A%200.2.18-r23-250%3B&num_banks=2&sn=&stb_type=MAG250" +
                        "&image_version=218&video_out=hdmi&auth_second_step=1&hw_version=1.7-BD-00&not_valid_token=0&client_type=STB" +
                        "&timestamp=${System.currentTimeMillis() / 1000}&api_signature=262&JsHttpRequest=1-xml", headers())
                }
                return@withLock
            } catch (ex: Exception) { lastErr = ex }
        }
        throw lastErr ?: Exception("Portal does not answer")
    }

    private suspend fun call(q: String): JSONObject {
        ensureAuth()
        startWatchdog()
        val txt = runCatching { Net.get("$endpoint?$q&JsHttpRequest=1-xml", headers()) }.getOrNull()
        // the session ends after a while: then the answer is "Authorization failed", an error or no "js" at all
        val ok = txt != null && !txt.contains("Authorization failed", true) && runCatching { JSONObject(txt).has("js") }.getOrDefault(false)
        if (ok) return JSONObject(txt!!)
        token = ""
        ensureAuth()
        return runCatching { JSONObject(Net.get("$endpoint?$q&JsHttpRequest=1-xml", headers())) }.getOrElse { JSONObject() }
    }

    override suspend fun count(section: Section): Int? {
        if (section == Section.LIVE) return loadLive().count { !it.name.trim().startsWith("#") }
        val type = if (section == Section.MOVIES) "vod" else "series"
        return call("type=$type&action=get_ordered_list&category=*&sortby=added&p=1").optJSONObject("js")?.optInt("total_items", -1)?.takeIf { it >= 0 }
    }

    /** like a MAG box: tell the portal every minute that the box is on, so the session and its links stay valid */
    private fun startWatchdog() {
        if (watchdog?.isActive == true) return
        watchdog = bg.launch {
            while (true) {
                delay(60_000)
                val ep = endpoint ?: continue
                if (token.isEmpty()) continue
                runCatching { Net.get("$ep?type=watchdog&action=get_events&cur_play_type=1&event_active_id=0&init=0&JsHttpRequest=1-xml", headers()) }
            }
        }
    }

    override suspend fun login(): String {
        ensureAuth()
        val o = call("type=account_info&action=get_main_info").optJSONObject("js")
        return o?.optString("phone").orEmpty().ifBlank { o?.optString("end_date").orEmpty() }
    }

    override suspend fun categories(section: Section): List<Category> = when (section) {
        Section.LIVE -> {
            val (l, g) = kotlinx.coroutines.coroutineScope {
                val i = async { loadLive() }
                val c = async { liveGenres() }
                i.await() to c.await()
            }
            val counts = l.groupingBy { it.categoryId }.eachCount()
            g.map { it.copy(count = counts[it.id] ?: 0) }
        }
        Section.MOVIES -> call("type=vod&action=get_categories").optJSONArray("js").objects().filter { it.optString("id") != "*" }
            .map { Category(it.optString("id"), it.optString("title")) }
        Section.SERIES -> call("type=series&action=get_categories").optJSONArray("js").objects().filter { it.optString("id") != "*" }
            .map { Category(it.optString("id"), it.optString("title")) }
    }

    private suspend fun fetchGenres() = call("type=itv&action=get_genres").optJSONArray("js").objects().filter { it.optString("id") != "*" }
        .map { Category(it.optString("id"), it.optString("title")) }

    private suspend fun liveGenres(): List<Category> = genreLock.withLock {
        genres?.let { return@withLock it }
        val key = "$keyBase|genres"
        Disk.cats(key)?.takeIf { it.isNotEmpty() }?.let { kept ->
            genres = kept
            bg.launch { runCatching { val f = fetchGenres(); if (f.isNotEmpty()) { genres = f; Disk.saveCats(key, f) } } }
            return@withLock kept
        }
        val f = fetchGenres()
        genres = f
        Disk.saveCats(key, f)
        f
    }

    private suspend fun fetchLive(): List<Item> {
        val data = call("type=itv&action=get_all_channels").optJSONObject("js")?.optJSONArray("data").objects()
        return data.map { o ->
            fun on(k: String) = o.optString(k) == "1" || o.optInt(k, 0) == 1
            val tmp = on("use_http_tmp_link") || on("use_load_balancing")
            tmpLink[o.optString("id")] = tmp
            Item(o.optString("id"), o.optString("name"), Section.LIVE, o.optString("tv_genre_id"), o.optString("logo"),
                o.optInt("number"), cmd = o.optString("cmd"), ext = if (tmp) "tmp" else "direct",
                archiveDays = if (on("tv_archive")) o.optInt("tv_archive_duration", 168).let { d -> if (d > 30) d / 24 else d }.coerceIn(1, 30) else 0)
        }.sortedBy { if (it.number > 0) it.number else Int.MAX_VALUE }
    }

    /** one request at a time; the kept list opens at once and a fresh one is asked quietly */
    private suspend fun loadLive(): List<Item> = liveLock.withLock {
        live?.let { return@withLock it }
        val key = "$keyBase|live"
        val kept = Disk.items(key)
        if (kept != null && kept.second < Disk.FRESH && kept.first.isNotEmpty()) {
            kept.first.forEach { tmpLink[it.id] = it.ext != "direct" }
            live = kept.first
            if (!refreshing) { refreshing = true; bg.launch { runCatching { val f = fetchLive(); if (f.isNotEmpty()) { live = f; Disk.saveItems(key, f) } } } }
            return@withLock kept.first
        }
        val l = fetchLive()
        live = l
        if (l.isNotEmpty()) Disk.saveItems(key, l)
        l
    }

    override suspend fun items(section: Section, categoryId: String?): List<Item> = when (section) {
        Section.LIVE -> loadLive().let { l -> if (categoryId == null) l else l.filter { it.categoryId == categoryId } }
        else -> {
            val type = if (section == Section.MOVIES) "vod" else "series"
            val cat = categoryId ?: "*"
            fun conv(o: JSONObject) = Item(o.optString("id"), o.optString("name"), section, cat, o.optString("screenshot_uri"), cmd = o.optString("cmd"),
                rating = o.optString("rating_imdb"), year = o.optString("year"), plot = o.optString("description"))
            fun q(page: Int) = "type=$type&action=get_ordered_list&category=${Net.enc(cat)}&genre=${Net.enc(cat)}&sortby=added&p=$page"
            // the first page says how many there are; the next pages are asked all at the same time
            val first = call(q(1)).optJSONObject("js")
            if (first == null) emptyList() else {
                val out = ArrayList<Item>()
                first.optJSONArray("data").objects().forEach { out += conv(it) }
                val total = first.optInt("total_items", 0)
                val per = first.optInt("max_page_items", 14).coerceAtLeast(1)
                val pages = minOf(10, (total + per - 1) / per)
                if (pages > 1) {
                    val rest = kotlinx.coroutines.coroutineScope {
                        (2..pages).map { pg -> async { runCatching { call(q(pg)).optJSONObject("js")?.optJSONArray("data").objects() }.getOrDefault(emptyList()) } }.map { it.await() }
                    }
                    rest.forEach { l -> l.forEach { out += conv(it) } }
                }
                out
            }
        }
    }

    override suspend fun episodes(series: Item): List<Episode> {
        val d = call("type=series&action=get_ordered_list&movie_id=${Net.enc(series.id)}&season_id=0&episode_id=0&p=1").optJSONObject("js")?.optJSONArray("data").objects()
        val out = ArrayList<Episode>()
        d.forEachIndexed { si, s ->
            val season = Regex("\\d+").find(s.optString("name"))?.value?.toIntOrNull() ?: (si + 1)
            val eps = s.optJSONArray("series")
            if (eps != null) for (k in 0 until eps.length()) {
                val n = eps.optInt(k)
                out += Episode("${s.optString("id")}:$n", "Episode $n", season, n, cmd = s.optString("cmd"))
            }
        }
        return out
    }

    private fun clean(c: String) = c.trim().removePrefix("ffmpeg ").removePrefix("auto ").removePrefix("ffrt ").trim()
    private fun playable(c: String) = c.startsWith("http") && !c.contains("localhost") && !c.endsWith("stream=") && !c.contains("stream=&")

    private suspend fun link(type: String, cmd: String, series: String = "", relogin: Boolean = true): String {
        val q = "type=$type&action=create_link&cmd=" + Net.enc(cmd) + "&series=$series&forced_storage=undefined&disable_ad=0&download=0&force_ch_link_check=0"
        var c = clean(call(q).optJSONObject("js")?.optString("cmd").orEmpty())
        if (!playable(c) && relogin) { token = ""; c = clean(call(q).optJSONObject("js")?.optString("cmd").orEmpty()) }
        return c
    }

    /** like a MAG box: the channel's own address when the portal does not ask for a temporary link, else a fresh portal link */
    override suspend fun urls(item: Item): List<String> {
        val type = if (item.section == Section.LIVE) "itv" else "vod"
        val direct = clean(item.cmd).takeIf { playable(it) }
        if (item.section == Section.LIVE && direct != null && tmpLink[item.id] == false) {
            val alt = runCatching { link(type, item.cmd, relogin = false) }.getOrNull()?.takeIf { playable(it) && it != direct }
            return listOfNotNull(direct, alt)
        }
        val made = runCatching { link(type, item.cmd) }.getOrElse { if (direct == null) throw it; "" }
        return when {
            playable(made) && direct != null && made != direct -> listOf(made, direct)
            playable(made) -> listOf(made)
            direct != null -> listOf(direct)
            else -> listOfNotNull(made.takeIf { it.isNotBlank() })
        }
    }

    override suspend fun episodeUrls(series: Item, ep: Episode): List<String> =
        listOf(link("vod", ep.cmd, ep.number.toString())).filter { it.isNotBlank() }

    override suspend fun epg(item: Item): List<Epg> {
        if (item.section != Section.LIVE) return emptyList()
        return call("type=itv&action=get_short_epg&ch_id=${item.id}&size=10").optJSONArray("js").objects().mapNotNull { e ->
            val s = e.optLong("start_timestamp") * 1000; val en = e.optLong("stop_timestamp") * 1000
            if (s <= 0 || en <= s) null else Epg(s, en, e.optString("name"), e.optString("descr"), e.optString("id"))
        }.sortedBy { it.start }
    }

    override suspend fun catchup(item: Item, e: Epg): List<String> {
        if (e.ref.isBlank()) return emptyList()
        return listOf(link("tv_archive", "auto /media/${e.ref}.mpg")).filter { it.isNotBlank() }
    }
}
