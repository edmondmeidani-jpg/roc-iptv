package com.roc.iptv

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch

enum class Screen { INTRO, SETUP, HOME, LIVE, MOVIES, SERIES, DETAIL, PLAYER, SEARCH, SETTINGS }

/** The whole app's state: which subscription, which screen, what is playing. */
class AppState(ctx: Context) {
    val store = Store(ctx)
    val engine = Engine(ctx, store)

    var playlists by mutableStateOf(store.playlists)
        private set
    var active by mutableStateOf(store.playlists.firstOrNull { it.id == store.activeId } ?: store.playlists.firstOrNull())
        private set
    private var screenState = mutableStateOf(if (store.intro) Screen.INTRO else if (active == null) Screen.SETUP else Screen.HOME)
    /** changing screen: sound and picture only live on the channel list and the full-screen player –
     *  going anywhere else (films, series, home, settings…) stops whatever was playing */
    var screen: Screen
        get() = screenState.value
        set(v) {
            if (v != Screen.LIVE && v != Screen.PLAYER && engine.current != null) engine.stop()
            screenState.value = v
        }
    fun afterIntro() { back.clear(); screen = if (active == null) Screen.SETUP else Screen.HOME }
    val back = mutableStateListOf<Screen>()

    /** the film / series opened in the details page */
    var detail by mutableStateOf<Item?>(null)
    /** live list the full-screen player moves in with ▲ ▼ */
    var zapList by mutableStateOf<List<Item>>(emptyList())
    var nowItem by mutableStateOf<Item?>(null)
    var nowTitle by mutableStateOf("")
    var expiry by mutableStateOf("")
    var favVersion by mutableStateOf(0)
    /** how many channels, films, series (shown on the home page) */
    val counts = androidx.compose.runtime.mutableStateMapOf<Section, Int>()
    /** grows each time the lists are asked again from the server */
    var reloadTick by mutableStateOf(0)
    /** category the Live page opens on (e.g. favourites, catch-up) */
    var liveStartCat by mutableStateOf<String?>(null)

    fun refresh() {
        counts.clear()
        active?.let { Sources.drop(it) }
        reloadTick++
    }
    private val bg = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main)
    /** loads the channel list (and then films, series) in the background, so every page opens at once */
    fun prefetch() {
        val src = source ?: return
        bg.launch {
            runCatching { src.categories(Section.LIVE) }
            runCatching { src.count(Section.LIVE)?.let { counts[Section.LIVE] = it } }
            runCatching { src.categories(Section.MOVIES) }
            runCatching { src.categories(Section.SERIES) }
        }
        bg.launch { runCatching { src.count(Section.MOVIES)?.let { counts[Section.MOVIES] = it } } }
        bg.launch { runCatching { src.count(Section.SERIES)?.let { counts[Section.SERIES] = it } } }
    }
    /** licence of this TV (null = not known yet) */
    var licence by mutableStateOf(store.licence)
    val locked: Boolean get() = licence?.let { !it.ok && !(it.until > System.currentTimeMillis()) } ?: false

    /** asks the cloud: is this TV allowed, and which playlists were added from the phone */
    suspend fun syncCloud() {
        val mac = store.deviceMac; val key = store.deviceKey
        runCatching { Cloud.check(mac, key, BuildConfig.VERSION_NAME) }.onSuccess { licence = it; store.licence = it }
        val remote = runCatching { Cloud.playlists(mac, key) }.getOrNull() ?: return
        val local = store.playlists
        val keep = local.filter { !it.id.startsWith("c") || remote.any { r -> r.id == it.id } }
        val added = remote.filter { r -> local.none { it.id == r.id } }
        val merged = keep.map { l -> remote.firstOrNull { it.id == l.id } ?: l } + added
        if (merged != local) {
            store.playlists = merged
            playlists = merged
            val pick = added.lastOrNull() ?: merged.firstOrNull { it.id == active?.id } ?: merged.firstOrNull()
            if (pick?.id != active?.id || added.isNotEmpty()) {
                active = pick; store.activeId = pick?.id ?: ""
                reloadTick++
            }
            if (screen == Screen.SETUP && active != null) { back.clear(); screen = Screen.HOME }
            if (active == null && screen != Screen.INTRO) { back.clear(); screen = Screen.SETUP }
        }
    }
    /** activation code: null when it worked, else the reason */
    suspend fun redeem(code: String): String? = try {
        val l = Cloud.redeem(store.deviceMac, store.deviceKey, code.trim())
        licence = l; store.licence = l; null
    } catch (e: Exception) {
        when {
            e.message?.contains("already used") == true -> L["codeUsed"]
            e.message?.contains("not found") == true -> L["codeBad"]
            else -> L["codeErr"] + " (" + (e.message ?: "") + ")"
        }
    }

    /** free, public channels of a country (iptv-org lists) as a playlist */
    fun addFree(country: String, title: String) {
        val p = Playlist("free_$country", "${L["free"]} · $title", Kind.FREE, country, "", "", "")
        if (playlists.none { it.id == p.id }) addPlaylist(p) else use(playlists.first { it.id == p.id })
    }

    /** where the person was in Movies / Series (category, scroll, last film opened), so coming back lands on the same place */
    class VodSpot(val cat: String, val index: Int = 0, val offset: Int = 0, val lastId: String? = null)
    val vodSpot = HashMap<Section, VodSpot>()

    /** where the person was in Live (category + scroll), so coming back from full screen lands on the same channel */
    class LiveSpot(val cat: String, val index: Int, val offset: Int)
    var liveSpot: LiveSpot? = null
    var liveCat: String? = null

    fun openLive(cat: String? = null) { liveStartCat = cat; go(Screen.LIVE) }

    val source: Source? get() { reloadTick; return active?.let { Sources.of(it, store.deviceMac) } }

    fun go(s: Screen) {
        if (s != screen) { back.add(screen); screen = s }
    }
    fun goBack(): Boolean {
        if (back.isEmpty()) return false
        val target = back.last()
        if (screen == Screen.PLAYER && !(target == Screen.LIVE && engine.current?.live == true)) engine.stop()
        screen = back.removeAt(back.size - 1)
        return true
    }
    fun home() { back.clear(); screen = Screen.HOME }

    /** the playlist being changed on the setup screen (null = adding a new one) */
    var editing by mutableStateOf<Playlist?>(null)
    fun startEdit(p: Playlist) { editing = p; go(Screen.SETUP) }
    fun updatePlaylist(old: Playlist, p: Playlist) {
        Sources.drop(old)
        val l = if (playlists.any { it.id == old.id }) playlists.map { if (it.id == old.id) p else it } else playlists + p
        store.playlists = l
        playlists = l
        editing = null
        use(p)
    }
    fun addPlaylist(p: Playlist) {
        val l = playlists.filterNot { it.id == p.id } + p
        store.playlists = l
        playlists = l
        use(p)
    }
    fun removePlaylist(p: Playlist) {
        val l = playlists.filterNot { it.id == p.id }
        store.playlists = l
        playlists = l
        if (active?.id == p.id) { active = l.firstOrNull(); store.activeId = active?.id ?: "" }
        if (active == null) { back.clear(); screen = Screen.SETUP }
    }
    fun use(p: Playlist) {
        vodSpot.clear(); liveSpot = null; liveCat = null
        active = p
        store.activeId = p.id
        back.clear()
        screen = Screen.HOME
    }

    fun isFav(it: Item) = active?.let { p -> store.isFavorite(p.id, it) } ?: false
    fun toggleFav(it: Item): Boolean {
        val p = active ?: return false
        val r = store.toggleFavorite(p.id, it)
        favVersion++
        return r
    }

    /** opens a live channel / film / episode full screen */
    fun playItem(item: Item, list: List<Item> = emptyList(), fullScreen: Boolean = true) {
        val src = source ?: return
        val p = active ?: return
        nowItem = item
        nowTitle = item.name
        if (list.isNotEmpty()) zapList = list
        store.addRecent(p.id, item)
        if (item.section == Section.LIVE) store.lastChannel = item.id
        engine.play(PlayRequest(item.name, src.playHeaders(), item.section == Section.LIVE, posKey = if (item.section == Section.LIVE) null else p.id + ":" + item.id) {
            src.urls(item)
        })
        if (fullScreen) go(Screen.PLAYER)
    }

    fun playEpisode(series: Item, ep: Episode) {
        val src = source ?: return
        val p = active ?: return
        nowItem = series
        nowTitle = "${series.name} · S${ep.season} E${ep.number}"
        store.addRecent(p.id, series)
        engine.play(PlayRequest(nowTitle, src.playHeaders(), false, posKey = p.id + ":" + series.id + ":" + ep.id) { src.episodeUrls(series, ep) })
        go(Screen.PLAYER)
    }

    fun playCatchup(item: Item, e: Epg) {
        val src = source ?: return
        nowItem = item
        nowTitle = "${item.name} · ${e.title}"
        engine.play(PlayRequest(nowTitle, src.playHeaders(), false) { src.catchup(item, e) })
        go(Screen.PLAYER)
    }

    /** ▲ ▼ in the full-screen player */
    fun zap(step: Int) {
        val l = zapList
        val cur = nowItem ?: return
        if (l.isEmpty()) return
        val i = l.indexOfFirst { it.id == cur.id }
        val n = l[((if (i < 0) 0 else i) + step + l.size) % l.size]
        playItem(n, fullScreen = false)
    }
}
