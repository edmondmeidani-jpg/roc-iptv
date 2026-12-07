package com.roc.iptv

import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val hm = SimpleDateFormat("hh:mm a", Locale.US)
private fun Epg.span() = hm.format(Date(start)) + " - " + hm.format(Date(end))

/** The video surface, bound to the one player of the app. */
@Composable
fun Video(a: AppState, modifier: Modifier) {
    AndroidView(
        factory = { ctx ->
            PlayerView(ctx).apply {
                useController = false
                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                setShutterBackgroundColor(android.graphics.Color.BLACK)
                setKeepContentOnPlayerReset(true)
                isFocusable = false
                player = a.engine.exo
            }
        },
        update = { if (it.player !== a.engine.exo) it.player = a.engine.exo },
        onRelease = { it.player = null },
        modifier = modifier,
    )
}

@Composable
fun Busy(text: String = L["loading"]) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(14.dp)) {
        CircularProgressIndicator(Modifier.size(18.dp), color = C.gold, strokeWidth = 2.dp)
        Spacer(Modifier.width(10.dp))
        T(text, 13, C.dim)
    }
}

/* ======================================================================= Live: 3 columns like the design */
private const val RECENT = "__recent"
private const val ALL = "__all"
private const val FAV = "__fav"

@Composable
fun LiveScreen(a: AppState) {
    val p = a.active ?: return
    val src = a.source ?: return
    var cats by remember(p.id) { mutableStateOf<List<Category>?>(null) }
    var allItems by remember(p.id) { mutableStateOf<List<Item>>(emptyList()) }
    var err by remember(p.id) { mutableStateOf<String?>(null) }
    var cat by remember(p.id) { mutableStateOf(ALL) }
    var list by remember(p.id) { mutableStateOf<List<Item>?>(null) }
    var sel by remember(p.id) { mutableStateOf<Item?>(a.nowItem?.takeIf { it.section == Section.LIVE }) }
    var epg by remember { mutableStateOf<List<Epg>?>(null) }
    var archive by remember { mutableStateOf(false) }
    val catFocus = remember { FocusRequester() }

    LaunchedEffect(p.id) {
        try {
            val c = src.categories(Section.LIVE)
            val all = src.items(Section.LIVE, null)
            allItems = all
            val counts = withContext(Dispatchers.Default) { all.groupingBy { it.categoryId }.eachCount() }
            cats = c.map { it.copy(count = counts[it.id] ?: it.count) }
        } catch (e: Exception) { err = L["loginFail"] + " (" + (e.message ?: "") + ")"; cats = emptyList() }
        runCatching { catFocus.requestFocus() }
    }
    LaunchedEffect(cat, cats, a.favVersion) {
        if (cats == null) return@LaunchedEffect
        list = when (cat) {
            RECENT -> a.store.recent(p.id).filter { it.section == Section.LIVE }
            FAV -> a.store.favorites(p.id).filter { it.section == Section.LIVE }
            ALL -> allItems
            else -> try { src.items(Section.LIVE, cat) } catch (e: Exception) { emptyList() }
        }
    }
    LaunchedEffect(sel?.id) {
        epg = null; archive = false
        val s = sel ?: return@LaunchedEffect
        delay(250)
        epg = try { src.epg(s) } catch (e: Exception) { emptyList() }
    }

    Column(Modifier.fillMaxSize()) {
        TopBar(a, Screen.LIVE)
        Row(Modifier.fillMaxSize().padding(start = 14.dp, end = 14.dp, bottom = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            /* ---- categories */
            Column(Modifier.weight(0.25f).fillMaxHeight().clip(RoundedCornerShape(12.dp)).background(C.panel).padding(vertical = 6.dp)) {
                val c = cats
                if (c == null) Busy() else {
                    val rows = listOf(Category(RECENT, L["recent"], a.store.recent(p.id).count { it.section == Section.LIVE }),
                        Category(ALL, L["all"], allItems.size), Category(FAV, L["fav"], a.store.favorites(p.id).count { it.section == Section.LIVE })) + c
                    LazyColumn {
                        itemsIndexed(rows, key = { _, it -> it.id }) { i, it ->
                            TvRow(Modifier.then(if (i == 1) Modifier.focusRequester(catFocus) else Modifier), selected = it.id == cat, onClick = { cat = it.id }) { f ->
                                T(it.name, 13, if (f || it.id == cat) Color.White else C.text, if (it.id == cat) FontWeight.SemiBold else FontWeight.Normal, Modifier.weight(1f))
                                if (it.count >= 0) T(it.count.toString(), 12, C.dim)
                            }
                        }
                    }
                }
                err?.let { T(it, 12, C.live, lines = 3, modifier = Modifier.padding(10.dp)) }
            }
            /* ---- channels */
            Column(Modifier.weight(0.33f).fillMaxHeight().clip(RoundedCornerShape(12.dp)).background(C.panel).padding(vertical = 6.dp)) {
                val l = list
                when {
                    l == null -> Busy()
                    l.isEmpty() -> T(L["noResults"], 13, C.dim, modifier = Modifier.padding(14.dp))
                    else -> {
                        val st = rememberLazyListState(l.indexOfFirst { it.id == sel?.id }.coerceAtLeast(0))
                        LazyColumn(state = st) {
                            itemsIndexed(l, key = { i, it -> it.id + "#" + i }) { i, it ->
                                TvRow(selected = it.id == sel?.id, height = 50.dp, onClick = {
                                    if (sel?.id == it.id && a.engine.current != null) { a.zapList = l; a.go(Screen.PLAYER) }
                                    else { sel = it; a.playItem(it, l, fullScreen = false) }
                                }) { f ->
                                    T((if (it.number > 0) it.number else i + 1).toString(), 12, C.dim, modifier = Modifier.width(40.dp))
                                    Box(Modifier.size(40.dp, 30.dp), contentAlignment = Alignment.Center) {
                                        if (it.logo.isNotBlank()) AsyncImage(it.logo, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                                    }
                                    Spacer(Modifier.width(10.dp))
                                    T(it.name, 13, if (it.id == sel?.id) C.gold else Color.White, if (f) FontWeight.SemiBold else FontWeight.Normal, Modifier.weight(1f))
                                    if (a.isFav(it)) T("★", 12, C.gold)
                                    if (it.id == sel?.id && a.engine.playing) { Spacer(Modifier.width(6.dp)); LiveDot() }
                                }
                            }
                        }
                    }
                }
            }
            /* ---- preview + guide */
            Column(Modifier.weight(0.42f).fillMaxHeight()) {
                Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(12.dp)).background(Color.Black), contentAlignment = Alignment.Center) {
                    if (sel != null) Video(a, Modifier.fillMaxSize()) else Logo()
                    PlayerBadges(a)
                }
                Spacer(Modifier.height(10.dp))
                Column(Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(12.dp)).background(C.panel).padding(12.dp)) {
                    val s = sel
                    T(s?.name ?: "", 16, weight = FontWeight.Bold)
                    Spacer(Modifier.height(6.dp))
                    val e = epg
                    Column(Modifier.weight(1f)) {
                        when {
                            s == null -> {}
                            e == null -> Busy()
                            e.isEmpty() -> T(L["noEpg"], 13, C.dim)
                            else -> {
                                val now = System.currentTimeMillis()
                                val shown = if (archive) e.filter { it.end <= now }.reversed() else e.filter { it.end > now }
                                if (shown.isEmpty()) T(L["noEpg"], 13, C.dim)
                                LazyColumn {
                                    items(shown, key = { it.start.toString() + it.title }) { g ->
                                        val color = if (g.now) C.gold else Color.White
                                        if (archive) TvRow(height = 34.dp, onClick = { a.playCatchup(s, g) }) {
                                            T(g.span() + "  " + g.title, 13, color, modifier = Modifier.weight(1f))
                                        } else Row(Modifier.padding(vertical = 3.dp)) {
                                            T(g.span() + "  ", 13, color, if (g.now) FontWeight.SemiBold else FontWeight.Normal)
                                            T(g.title, 13, color, if (g.now) FontWeight.SemiBold else FontWeight.Normal, Modifier.weight(1f))
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (s != null) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        if (s.archiveDays > 0) { Pill(if (archive) L["now"] else L["catchup"]) { archive = !archive }; Spacer(Modifier.width(10.dp)) }
                        val fav = remember(s.id, a.favVersion) { a.isFav(s) }
                        Pill(if (fav) L["remFav"] else L["addFav"]) { a.toggleFav(s) }
                    }
                }
            }
        }
    }
}

/** buffering ring and error over the video */
@Composable
fun PlayerBadges(a: AppState) {
    val e = a.engine
    if (e.error != null) Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(Color(0xCC000000)).padding(14.dp)) {
        T(L["error"], 15, C.live, FontWeight.Bold)
        T(e.error ?: "", 11, C.dim, lines = 2)
        Spacer(Modifier.height(8.dp))
        Pill(L["retry"]) { e.retry() }
    } else if (e.buffering || (e.current != null && !e.playing && e.status.isNotBlank())) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator(Modifier.size(34.dp), color = C.gold, strokeWidth = 3.dp)
            if (e.status.isNotBlank()) { Spacer(Modifier.height(6.dp)); T(e.status, 11, C.dim) }
        }
    }
}

/* ======================================================================= Movies / Series */
@Composable
fun VodScreen(a: AppState, section: Section) {
    val p = a.active ?: return
    val src = a.source ?: return
    var cats by remember(p.id, section) { mutableStateOf<List<Category>?>(null) }
    var cat by remember(p.id, section) { mutableStateOf(ALL) }
    var list by remember(p.id, section) { mutableStateOf<List<Item>?>(null) }
    var err by remember(p.id, section) { mutableStateOf<String?>(null) }
    val catFocus = remember { FocusRequester() }
    LaunchedEffect(p.id, section) {
        cats = try { src.categories(section) } catch (e: Exception) { err = e.message; emptyList() }
        runCatching { catFocus.requestFocus() }
    }
    LaunchedEffect(cat, cats, a.favVersion) {
        if (cats == null) return@LaunchedEffect
        list = null
        list = try {
            when (cat) {
                RECENT -> a.store.recent(p.id).filter { it.section == section }
                FAV -> a.store.favorites(p.id).filter { it.section == section }
                ALL -> src.items(section, null)
                else -> src.items(section, cat)
            }
        } catch (e: Exception) { err = e.message; emptyList() }
    }
    Column(Modifier.fillMaxSize()) {
        TopBar(a, if (section == Section.MOVIES) Screen.MOVIES else Screen.SERIES)
        Row(Modifier.fillMaxSize().padding(start = 14.dp, end = 14.dp, bottom = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(0.24f).fillMaxHeight().clip(RoundedCornerShape(12.dp)).background(C.panel).padding(vertical = 6.dp)) {
                val c = cats
                if (c == null) Busy() else {
                    val rows = listOf(Category(RECENT, L["recent"]), Category(ALL, L["all"]), Category(FAV, L["fav"])) + c
                    LazyColumn {
                        itemsIndexed(rows, key = { _, it -> it.id }) { i, it ->
                            TvRow(Modifier.then(if (i == 1) Modifier.focusRequester(catFocus) else Modifier), selected = it.id == cat, onClick = { cat = it.id }) { _ ->
                                T(it.name, 13, Color.White, if (it.id == cat) FontWeight.SemiBold else FontWeight.Normal, Modifier.weight(1f))
                                if (it.count >= 0) T(it.count.toString(), 12, C.dim)
                            }
                        }
                    }
                }
                err?.let { T(it, 12, C.live, lines = 3, modifier = Modifier.padding(10.dp)) }
            }
            Box(Modifier.weight(0.76f).fillMaxHeight()) {
                val l = list
                when {
                    l == null -> Busy()
                    l.isEmpty() -> T(L["noResults"], 14, C.dim, modifier = Modifier.padding(14.dp))
                    else -> PosterGrid(l) { a.detail = it; a.go(Screen.DETAIL) }
                }
            }
        }
    }
}

@Composable
fun PosterGrid(l: List<Item>, onClick: (Item) -> Unit) {
    LazyVerticalGrid(GridCells.Adaptive(132.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        items(l, key = { it.section.name + it.id }) { Poster(it) { onClick(it) } }
    }
}

@Composable
fun Poster(it: Item, onClick: () -> Unit) {
    var f by remember { mutableStateOf(false) }
    Column(
        Modifier.scale(if (f) 1.06f else 1f).clip(RoundedCornerShape(10.dp)).background(if (f) C.focus else Color(0x1FFFFFFF))
            .border(if (f) 2.dp else 0.dp, if (f) Color.White else Color.Transparent, RoundedCornerShape(10.dp))
            .onFocusChanged { f = it.isFocused }.clickable(remember { MutableInteractionSource() }, null, onClick = onClick).padding(5.dp),
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(RoundedCornerShape(8.dp)).background(Brush.verticalGradient(listOf(Color(0x334A3B8C), Color(0x55000000)))), contentAlignment = Alignment.Center) {
            T(it.name.take(2).uppercase(), 26, C.dim, FontWeight.Bold)
            if (it.logo.isNotBlank()) AsyncImage(it.logo, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            if (it.rating.isNotBlank() && it.rating != "0") T("★ " + it.rating.take(3), 11, C.gold, FontWeight.Bold,
                Modifier.align(Alignment.TopEnd).padding(4.dp).clip(RoundedCornerShape(5.dp)).background(Color(0xAA000000)).padding(horizontal = 5.dp, vertical = 1.dp))
        }
        Spacer(Modifier.height(5.dp))
        T(it.name, 12, if (f) Color.White else C.text, lines = 2)
    }
}

/* ======================================================================= Film / series details */
@Composable
fun DetailScreen(a: AppState) {
    val it = a.detail ?: run { a.goBack(); return }
    val src = a.source ?: return
    val p = a.active ?: return
    var eps by remember(it.id) { mutableStateOf<List<Episode>?>(null) }
    var season by remember(it.id) { mutableStateOf(1) }
    val playFocus = remember { FocusRequester() }
    LaunchedEffect(it.id) {
        runCatching { playFocus.requestFocus() }
        if (it.section == Section.SERIES) {
            eps = try { src.episodes(it) } catch (e: Exception) { emptyList() }
            eps?.minOfOrNull { e -> e.season }?.let { s -> season = s }
        }
    }
    val pos = remember(it.id, a.screen) { a.store.position(p.id + ":" + it.id) }
    Box(Modifier.fillMaxSize()) {
        if (it.logo.isNotBlank()) AsyncImage(it.logo, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alpha = 0.18f)
        Row(Modifier.fillMaxSize().padding(36.dp)) {
            Box(Modifier.width(220.dp).aspectRatio(2f / 3f).clip(RoundedCornerShape(14.dp)).background(Color(0x33000000)), contentAlignment = Alignment.Center) {
                T(it.name.take(2).uppercase(), 40, C.dim, FontWeight.Bold)
                if (it.logo.isNotBlank()) AsyncImage(it.logo, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            }
            Spacer(Modifier.width(30.dp))
            Column(Modifier.weight(1f)) {
                T(it.name, 30, weight = FontWeight.Bold, lines = 2)
                Spacer(Modifier.height(6.dp))
                T(listOf(it.year, if (it.rating.isNotBlank() && it.rating != "0") "★ " + it.rating else "").filter { s -> s.isNotBlank() }.joinToString("   "), 14, C.gold)
                Spacer(Modifier.height(10.dp))
                if (it.plot.isNotBlank()) T(it.plot, 14, C.dim, lines = 5)
                Spacer(Modifier.height(18.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (it.section == Section.MOVIES) {
                        Pill(if (pos > 5_000) L["resume"] else "▶  " + L["play"], Modifier.focusRequester(playFocus)) { a.playItem(it) }
                    } else {
                        val first = eps?.filter { e -> e.season == season }?.minByOrNull { e -> e.number }
                        Pill("▶  " + L["play"], Modifier.focusRequester(playFocus)) { first?.let { e -> a.playEpisode(it, e) } }
                    }
                    val fav = remember(it.id, a.favVersion) { a.isFav(it) }
                    Pill(if (fav) "★  " + L["remFav"] else "☆  " + L["addFav"], strong = false) { a.toggleFav(it) }
                }
                if (it.section == Section.SERIES) {
                    Spacer(Modifier.height(18.dp))
                    val e = eps
                    if (e == null) Busy() else {
                        val seasons = e.map { x -> x.season }.distinct().sorted()
                        androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(seasons) { s -> Pill(L["season"] + " " + s, strong = s == season) { season = s } }
                        }
                        Spacer(Modifier.height(10.dp))
                        LazyColumn(Modifier.weight(1f)) {
                            items(e.filter { x -> x.season == season }.sortedBy { x -> x.number }, key = { x -> x.id + x.season }) { ep ->
                                TvRow(height = 48.dp, onClick = { a.playEpisode(it, ep) }) { _ ->
                                    T("${L["episode"]} ${ep.number}", 13, C.gold, FontWeight.SemiBold, Modifier.width(100.dp))
                                    T(ep.title, 13, Color.White, modifier = Modifier.weight(1f))
                                    if (a.store.position(p.id + ":" + it.id + ":" + ep.id) > 5_000) T("●", 10, C.accent2)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/* ======================================================================= Full-screen player */
@Composable
fun PlayerScreen(a: AppState) {
    val e = a.engine
    val req = e.current
    val live = req?.live == true
    var overlay by remember { mutableStateOf(true) }
    var touch by remember { mutableStateOf(0) }
    var epg by remember { mutableStateOf<List<Epg>>(emptyList()) }
    var pos by remember { mutableStateOf(0L to 0L) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    LaunchedEffect(touch) { overlay = true; delay(4_500); overlay = false }
    LaunchedEffect(a.nowItem?.id, live) {
        epg = emptyList()
        val it = a.nowItem ?: return@LaunchedEffect
        if (live) epg = try { a.source?.epg(it).orEmpty() } catch (x: Exception) { emptyList() }
    }
    LaunchedEffect(req) {
        while (true) { pos = e.exo.currentPosition to e.exo.duration.coerceAtLeast(0); delay(1_000) }
    }
    DisposableEffect(Unit) { onDispose { e.savePosition() } }

    Box(
        Modifier.fillMaxSize().background(Color.Black).focusRequester(focus).focusable()
            .onPreviewKeyEvent { k ->
                if (k.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (k.nativeKeyEvent.keyCode) {
                    KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_CHANNEL_UP -> { if (live) a.zap(-1); touch++; true }
                    KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_CHANNEL_DOWN -> { if (live) a.zap(1); touch++; true }
                    KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_MEDIA_REWIND -> { if (!live) e.exo.seekTo((e.exo.currentPosition - 10_000).coerceAtLeast(0)); touch++; true }
                    KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> { if (!live) e.exo.seekTo(e.exo.currentPosition + 10_000); touch++; true }
                    KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                        if (e.error != null) e.retry()
                        else if (!live && overlay) { if (e.exo.isPlaying) e.exo.pause() else e.exo.play() }
                        touch++; true
                    }
                    else -> false
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Video(a, Modifier.fillMaxSize())
        PlayerBadges(a)
        if (overlay) Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xE6120F24))))
                .padding(horizontal = 36.dp, vertical = 24.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (live) { LiveDot(); Spacer(Modifier.width(8.dp)) }
                a.nowItem?.logo?.takeIf { it.isNotBlank() && live }?.let { AsyncImage(it, null, Modifier.size(54.dp, 36.dp), contentScale = ContentScale.Fit); Spacer(Modifier.width(10.dp)) }
                T(a.nowTitle, 20, weight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Logo()
            }
            if (live) {
                val now = epg.firstOrNull { it.now }
                val next = epg.firstOrNull { now != null && it.start >= now.end }
                Spacer(Modifier.height(6.dp))
                now?.let {
                    T(it.span() + "  " + it.title, 14, C.gold, FontWeight.SemiBold)
                    val f = ((System.currentTimeMillis() - it.start).toFloat() / (it.end - it.start).coerceAtLeast(1)).coerceIn(0f, 1f)
                    Spacer(Modifier.height(5.dp))
                    ProgressLine(f)
                }
                next?.let { Spacer(Modifier.height(5.dp)); T(it.span() + "  " + it.title, 13, C.dim) }
                Spacer(Modifier.height(6.dp))
                T("▲ ▼  " + L["channels"], 11, C.dim)
            } else {
                val (p, d) = pos
                Spacer(Modifier.height(8.dp))
                ProgressLine(if (d > 0) p.toFloat() / d else 0f)
                Spacer(Modifier.height(4.dp))
                Row {
                    T(clock(p), 12, C.dim, modifier = Modifier.weight(1f))
                    T(if (e.playing) "❚❚" else "▶", 12, Color.White)
                    T(clock(d), 12, C.dim, modifier = Modifier.weight(1f).padding(start = 0.dp), lines = 1)
                }
            }
        }
    }
}

@Composable
private fun ProgressLine(f: Float) {
    Box(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(Color(0x33FFFFFF))) {
        Box(Modifier.fillMaxWidth(f).fillMaxHeight().background(Brush.horizontalGradient(listOf(C.accent, C.gold))))
    }
}

private fun clock(ms: Long): String {
    val s = ms / 1000
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%02d:%02d".format(s / 60, s % 60)
}

/* ======================================================================= Search */
@Composable
fun SearchScreen(a: AppState) {
    val src = a.source ?: return
    var q by remember { mutableStateOf("") }
    var res by remember { mutableStateOf<List<Item>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    LaunchedEffect(q) {
        if (q.trim().length < 2) { res = emptyList(); return@LaunchedEffect }
        delay(350)
        busy = true
        val w = q.trim().lowercase()
        res = try {
            val all = listOf(Section.LIVE, Section.MOVIES, Section.SERIES).flatMap { s -> runCatching { src.items(s, null) }.getOrDefault(emptyList()) }
            withContext(Dispatchers.Default) { all.filter { it.name.lowercase().contains(w) }.take(200) }
        } catch (e: Exception) { emptyList() }
        busy = false
    }
    Column(Modifier.fillMaxSize()) {
        TopBar(a, Screen.SEARCH)
        Column(Modifier.fillMaxSize().padding(horizontal = 30.dp)) {
            var f by remember { mutableStateOf(false) }
            BasicTextField(
                q, { q = it }, singleLine = true,
                textStyle = TextStyle(color = C.text, fontSize = 18.sp),
                cursorBrush = Brush.verticalGradient(listOf(Color.White, Color.White)),
                modifier = Modifier.fillMaxWidth().focusRequester(focus).clip(RoundedCornerShape(22.dp)).background(Color(0x26FFFFFF))
                    .border(if (f) 2.dp else 1.dp, if (f) Color.White else Color(0x55FFFFFF), RoundedCornerShape(22.dp))
                    .onFocusChanged { f = it.isFocused }.padding(horizontal = 18.dp, vertical = 12.dp),
                decorationBox = { inner -> if (q.isEmpty()) T(L["search"], 18, C.dim); inner() },
            )
            Spacer(Modifier.height(12.dp))
            if (busy) Busy()
            else if (q.trim().length >= 2 && res.isEmpty()) T(L["noResults"], 14, C.dim)
            PosterGrid(res) { it ->
                if (it.section == Section.LIVE) a.playItem(it, res.filter { r -> r.section == Section.LIVE })
                else { a.detail = it; a.go(Screen.DETAIL) }
            }
        }
    }
}
