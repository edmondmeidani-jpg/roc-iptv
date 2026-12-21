package com.roc.iptv

import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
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
import androidx.compose.runtime.rememberCoroutineScope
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
import kotlinx.coroutines.launch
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

/* ======================================================================= Live: the channel plays across the whole screen */
private const val RECENT = "__recent"
private const val ALL = "__all"
private const val FAV = "__fav"
const val FAVS = FAV
const val CATCHUP = "__catchup"

private fun quality(n: String): String {
    val u = n.uppercase()
    return when {
        "4K" in u || "UHD" in u || "2160" in u -> "4K"
        "FHD" in u || "1080" in u -> "FHD"
        Regex("\\bHD\\b").containsMatchIn(u) || "720" in u -> "HD"
        Regex("\\bSD\\b").containsMatchIn(u) -> "SD"
        else -> ""
    }
}

@Composable
private fun Tag(text: String, bg: Color = Color(0x2EFFFFFF)) {
    Box(Modifier.clip(RoundedCornerShape(50)).background(bg).border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(50)).padding(horizontal = 11.dp, vertical = 5.dp)) {
        T(text, 11, weight = FontWeight.Bold)
    }
}

@Composable
private fun GlassPill(text: String, icon: androidx.compose.ui.graphics.vector.ImageVector, strong: Boolean = false, onClick: () -> Unit) {
    var f by remember { mutableStateOf(false) }
    Row(
        Modifier.onFocusChanged { f = it.isFocused }.clip(RoundedCornerShape(50))
            .background(if (strong) Brush.horizontalGradient(listOf(Color(0xFF8A5CFF), Color(0xFFD054E0))) else Brush.horizontalGradient(listOf(Color(0x24FFFFFF), Color(0x24FFFFFF))))
            .border(if (f) 2.dp else 1.dp, if (f) Color.White else Color(0x30FFFFFF), RoundedCornerShape(50))
            .clickable(remember { MutableInteractionSource() }, null, onClick = onClick).padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        androidx.compose.material3.Icon(icon, null, Modifier.size(16.dp), tint = Color.White)
        Spacer(Modifier.width(8.dp))
        T(text, 13, weight = FontWeight.SemiBold)
    }
}

/** a line like "#### PRIME RAW ####" is only a title inside the list, not a channel */
/** a line like "#### PRIME RAW ####" or "•★–|AL| DOKUMENTAR |AL|–★•" is a title inside the list, not a channel */
fun isHeader(it: Item) = it.name.trim().let { n ->
    n.startsWith("#") || n.startsWith("==") || n.startsWith("--") || n.startsWith("★") || n.startsWith("•") || n.startsWith("*") ||
        n.startsWith("~") || n.startsWith("▬") || n.startsWith("◆") || n.contains("★") || n.contains("###")
}

@Composable
fun LiveScreen(a: AppState) {
    val p = a.active ?: return
    val src = a.source ?: return
    val now = rememberNow()
    var cats by remember(p.id, a.reloadTick) { mutableStateOf<List<Category>?>(null) }
    var allItems by remember(p.id, a.reloadTick) { mutableStateOf<List<Item>>(emptyList()) }
    var err by remember(p.id) { mutableStateOf<String?>(null) }
    var cat by remember(p.id) { mutableStateOf(a.liveStartCat ?: a.liveCat ?: ALL) }
    LaunchedEffect(cat) { a.liveCat = cat; a.liveStartCat = null }
    var list by remember(p.id) { mutableStateOf<List<Item>?>(null) }
    var sel by remember(p.id) { mutableStateOf(a.nowItem?.takeIf { it.section == Section.LIVE }) }
    var epg by remember { mutableStateOf<List<Epg>?>(null) }
    var archive by remember { mutableStateOf(false) }
    val catFocus = remember { FocusRequester() }
    val chFocus = remember { FocusRequester() }

    LaunchedEffect(p.id, a.reloadTick) {
        try {
            val c = src.categories(Section.LIVE)
            val all = src.items(Section.LIVE, null)
            allItems = all
            val counts = withContext(Dispatchers.Default) { all.groupingBy { it.categoryId }.eachCount() }
            cats = c.map { it.copy(count = counts[it.id] ?: it.count) }
        } catch (e: Exception) { err = L["loginFail"] + " (" + (e.message ?: "") + ")"; cats = emptyList() }
    }
    LaunchedEffect(cat, cats, a.favVersion) {
        if (cats == null) return@LaunchedEffect
        list = when (cat) {
            RECENT -> a.store.recent(p.id).filter { it.section == Section.LIVE }
            FAV -> a.store.favorites(p.id).filter { it.section == Section.LIVE }
            CATCHUP -> allItems.filter { it.archiveDays > 0 && !isHeader(it) }
            ALL -> allItems
            else -> try { src.items(Section.LIVE, cat) } catch (e: Exception) { emptyList() }
        }
    }
    var placed by remember { mutableStateOf(false) }
    LaunchedEffect(list) {
        if (placed || list == null) return@LaunchedEffect
        placed = true
        delay(60)
        runCatching { if (sel != null && list!!.any { it.id == sel?.id }) chFocus.requestFocus() else catFocus.requestFocus() }
    }
    LaunchedEffect(sel?.id) {
        epg = null; archive = false
        val s = sel ?: return@LaunchedEffect
        delay(250)
        epg = try { src.epg(s) } catch (e: Exception) { emptyList() }
    }
    androidx.activity.compose.BackHandler(enabled = archive) { archive = false }

    Column(Modifier.fillMaxSize()) {
        TopBar(a, Screen.LIVE)
        Row(Modifier.fillMaxSize().padding(start = 12.dp, end = 12.dp, bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            /* ---- 1: categories */
            Column(Modifier.weight(0.27f).fillMaxHeight().glass(RoundedCornerShape(14.dp)).background(Color(0x33100C24)).padding(vertical = 4.dp)) {
                val c = cats
                if (c == null) Busy() else {
                    val rows = listOf(
                        Category(RECENT, L["recent"], a.store.recent(p.id).count { it.section == Section.LIVE }),
                        Category(ALL, L["all"], allItems.count { !isHeader(it) }),
                        Category(FAV, L["fav"], a.store.favorites(p.id).count { it.section == Section.LIVE }),
                        Category(CATCHUP, L["catchup"], allItems.count { it.archiveDays > 0 && !isHeader(it) }),
                    ) + c
                    val catSt = remember { androidx.compose.foundation.lazy.LazyListState((rows.indexOfFirst { it.id == cat } - 3).coerceAtLeast(0)) }
                    LazyColumn(state = catSt) {
                        itemsIndexed(rows, key = { _, it -> it.id }) { i, it ->
                            TvRow(if (i == 1) Modifier.focusRequester(catFocus) else Modifier, selected = it.id == cat, height = 36.dp, onClick = { cat = it.id }) { f ->
                                T(it.name, 12, if (f || it.id == cat) Color.White else Color(0xD9FFFFFF), if (it.id == cat) FontWeight.SemiBold else FontWeight.Normal, Modifier.weight(1f))
                                if (it.count >= 0) T(it.count.toString(), 11, Color(0x99FFFFFF))
                            }
                        }
                    }
                }
                err?.let { T(it, 11, C.live, lines = 3, modifier = Modifier.padding(10.dp)) }
            }
            /* ---- 2: channels */
            Column(Modifier.weight(0.33f).fillMaxHeight().glass(RoundedCornerShape(14.dp)).background(Color(0x33100C24)).padding(vertical = 4.dp)) {
                val l = list
                when {
                    l == null -> Busy()
                    l.isEmpty() -> T(L["noResults"], 12, Color(0x99FFFFFF), modifier = Modifier.padding(12.dp))
                    else -> {
                        val st = remember(l) {
                            val sp = a.liveSpot
                            val at = l.indexOfFirst { it.id == sel?.id }
                            if (sp != null && sp.cat == cat && sp.index < l.size && (at < 0 || at in sp.index..sp.index + 12)) androidx.compose.foundation.lazy.LazyListState(sp.index, sp.offset)
                            else androidx.compose.foundation.lazy.LazyListState((at - 4).coerceAtLeast(0))
                        }
                        DisposableEffect(st, cat) { onDispose { a.liveSpot = AppState.LiveSpot(cat, st.firstVisibleItemIndex, st.firstVisibleItemScrollOffset) } }
                        val numbers = remember(l) { var n = 0; l.map { if (isHeader(it)) 0 else { n++; n } } }
                        LazyColumn(state = st) {
                            itemsIndexed(l, key = { i, it -> it.id + "#" + i }) { i, it ->
                                if (isHeader(it)) {
                                    Box(Modifier.fillMaxWidth().height(30.dp).padding(horizontal = 14.dp), contentAlignment = Alignment.CenterStart) {
                                        T(it.name.trim('#', ' ', '=', '-', '★'), 11, C.gold, FontWeight.Bold)
                                    }
                                } else TvRow(if (it.id == sel?.id) Modifier.focusRequester(chFocus) else Modifier, selected = it.id == sel?.id, height = 40.dp, onClick = {
                                    if (sel?.id == it.id && a.engine.current != null) { a.zapList = l.filterNot(::isHeader); a.go(Screen.PLAYER) }
                                    else { sel = it; a.playItem(it, l.filterNot(::isHeader), fullScreen = false) }
                                }) { f ->
                                    T((if (it.number > 0) it.number else numbers[i]).toString(), 11, Color(0x99FFFFFF), modifier = Modifier.width(34.dp))
                                    Box(Modifier.size(34.dp, 24.dp), contentAlignment = Alignment.Center) {
                                        if (it.logo.isNotBlank()) AsyncImage(it.logo, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    T(it.name, 12, if (it.id == sel?.id) C.gold else Color.White, if (f) FontWeight.SemiBold else FontWeight.Normal, Modifier.weight(1f))
                                    if (a.isFav(it)) T("♥", 11, C.live)
                                    if (it.id == sel?.id && a.engine.playing) { Spacer(Modifier.width(6.dp)); LiveDot() }
                                }
                            }
                        }
                    }
                }
            }
            /* ---- 3: picture + guide */
            Column(Modifier.weight(0.40f).fillMaxHeight()) {
                Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(14.dp)).background(Color.Black)
                    .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
                    if (sel != null) Video(a, Modifier.fillMaxSize())
                    else Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(R.drawable.roc_mark), null, Modifier.size(54.dp))
                        Spacer(Modifier.height(6.dp)); T(L["hintOk"], 11, Color(0x99FFFFFF))
                    }
                    PlayerBadges(a)
                }
                Spacer(Modifier.height(8.dp))
                Column(Modifier.fillMaxWidth().weight(1f).glass(RoundedCornerShape(14.dp)).background(Color(0x33100C24)).padding(10.dp)) {
                    val s = sel
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        T(s?.name ?: "", 14, weight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        s?.let { quality(it.name).takeIf { q -> q.isNotBlank() }?.let { q -> T(q, 10, C.gold, FontWeight.Bold) } }
                    }
                    Spacer(Modifier.height(4.dp))
                    Column(Modifier.weight(1f)) {
                        val e = epg
                        when {
                            s == null -> {}
                            e == null -> Busy()
                            else -> {
                                val shown = if (archive) e.filter { it.end <= now }.reversed() else e.filter { it.end > now }
                                if (shown.isEmpty()) T(L["noEpg"], 12, Color(0x99FFFFFF))
                                LazyColumn {
                                    items(shown, key = { it.start.toString() + it.title }) { g ->
                                        val color = if (g.now) C.gold else Color.White
                                        if (archive) TvRow(height = 32.dp, onClick = { archive = false; a.playCatchup(s, g) }) {
                                            T(g.span() + "  " + g.title, 11, color, modifier = Modifier.weight(1f))
                                        } else Row(Modifier.padding(vertical = 3.dp)) {
                                            T(g.span(), 11, color, if (g.now) FontWeight.SemiBold else FontWeight.Normal, Modifier.width(132.dp))
                                            T(g.title, 11, color, if (g.now) FontWeight.SemiBold else FontWeight.Normal, Modifier.weight(1f))
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (s != null) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        if (s.archiveDays > 0) { SmallPill(if (archive) L["now"] else L["catchup"]) { archive = !archive }; Spacer(Modifier.width(8.dp)) }
                        val fav = remember(s.id, a.favVersion) { a.isFav(s) }
                        SmallPill(if (fav) L["remFav"] else L["addFav"]) { a.toggleFav(s) }
                    }
                }
            }
        }
    }
}

/** small purple button of the guide (Catch Up, Add to Favorite) */
@Composable
private fun SmallPill(text: String, onClick: () -> Unit) {
    var f by remember { mutableStateOf(false) }
    Box(
        Modifier.onFocusChanged { f = it.isFocused }.clip(RoundedCornerShape(8.dp))
            .background(Brush.horizontalGradient(listOf(Color(0xFF6C3BD1), Color(0xFF9A48C8))))
            .border(if (f) 2.dp else 1.dp, if (f) Color.White else Color(0x40FFFFFF), RoundedCornerShape(8.dp))
            .clickable(remember { MutableInteractionSource() }, null, onClick = onClick).padding(horizontal = 14.dp, vertical = 7.dp),
    ) { T(text, 11, weight = FontWeight.SemiBold) }
}

@Composable
private fun Key(t: String) {
    Box(Modifier.clip(RoundedCornerShape(6.dp)).background(Color(0x24FFFFFF)).border(1.dp, Color(0x30FFFFFF), RoundedCornerShape(6.dp)).padding(horizontal = 7.dp, vertical = 2.dp)) {
        T(t, 10, weight = FontWeight.Bold)
    }
}

@Composable
private fun Chip(c: Category, on: Boolean, onClick: () -> Unit) {
    var f by remember { mutableStateOf(false) }
    Row(
        Modifier.onFocusChanged { f = it.isFocused }.clip(RoundedCornerShape(50))
            .background(if (on) Color.White else if (f) Color(0x33FFFFFF) else Color.Transparent)
            .border(if (f) 2.dp else 0.dp, if (f) Color.White else Color.Transparent, RoundedCornerShape(50))
            .clickable(remember { MutableInteractionSource() }, null, onClick = onClick).padding(horizontal = 14.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        T(c.name, 14, if (on) Color(0xFF0B0A18) else if (f) Color.White else Color(0x99FFFFFF), if (on || f) FontWeight.Bold else FontWeight.Medium)
        if (c.count >= 0) { Spacer(Modifier.width(5.dp)); T(c.count.toString(), 11, if (on) Color(0x800B0A18) else Color(0x66FFFFFF)) }
    }
}

/** one channel of the bottom line: a 3D card that turns white and rises when the remote is on it */
@Composable
private fun ChannelCard(it: Item, i: Int, playing: Boolean, modifier: Modifier, fav: Boolean, onMenu: () -> Unit, onClick: () -> Unit) {
    var f by remember { mutableStateOf(false) }
    val lift by androidx.compose.animation.core.animateDpAsState(if (f) (-12).dp else 0.dp, label = "lift")
    val shape = RoundedCornerShape(22.dp)
    Box(
        modifier.offset(y = lift).width(176.dp).height(132.dp).scale(if (f) 1.07f else 1f)
            .drawBehind {
                // thick lower edge = 3D depth
                drawRoundRect(if (f) Color(0xFFA79FD0) else Color(0xFF120F22), topLeft = androidx.compose.ui.geometry.Offset(0f, 7.dp.toPx()), size = this.size,
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(22.dp.toPx()))
            }
            .clip(shape)
            .background(if (f) Brush.verticalGradient(listOf(Color.White, Color(0xFFE6E1F7))) else Brush.verticalGradient(listOf(Color(0xFF3A3360), Color(0xFF211C3A))))
            .border(if (playing && !f) 1.5.dp else 0.dp, if (playing && !f) C.gold else Color.Transparent, shape)
            .onFocusChanged { s -> f = s.isFocused }
            .onPreviewKeyEvent { k ->
                if (k.type == KeyEventType.KeyDown && k.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_MENU) { onMenu(); true } else false
            }
            .clickable(remember { MutableInteractionSource() }, null, onClick = onClick)
            .padding(14.dp),
    ) {
        // light on top
        Box(Modifier.fillMaxWidth().height(40.dp).offset(y = (-14).dp).background(Brush.verticalGradient(listOf(Color(if (f) 0x00FFFFFF else 0x24FFFFFF), Color.Transparent))))
        val dark = if (f) Color(0xFF0B0A18) else Color.White
        Row(Modifier.fillMaxWidth()) {
            Box(Modifier.size(46.dp).clip(RoundedCornerShape(14.dp)).background(Brush.verticalGradient(listOf(Color.White, Color(0xFFDCD7EE)))), contentAlignment = Alignment.Center) {
                if (it.logo.isNotBlank()) AsyncImage(it.logo, null, Modifier.fillMaxSize().padding(5.dp), contentScale = ContentScale.Fit)
                else T(it.name.take(2).uppercase(), 12, Color(0xFF3A2A8A), FontWeight.Black)
            }
            Spacer(Modifier.weight(1f))
            Column(horizontalAlignment = Alignment.End) {
                T((if (it.number > 0) it.number else i + 1).toString(), 11, dark.copy(alpha = .5f), FontWeight.SemiBold)
                if (fav) T("♥", 12, C.live)
            }
        }
        Column(Modifier.align(Alignment.BottomStart)) {
            T(it.name, 14, dark, FontWeight.SemiBold)
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (playing) { LiveDot(); Spacer(Modifier.width(5.dp)); T(L["playing"], 11, dark.copy(alpha = .6f)) }
                else quality(it.name).takeIf { q -> q.isNotBlank() }?.let { q -> T(q, 11, dark.copy(alpha = .55f), FontWeight.Bold) }
            }
        }
    }
}

/** buffering / error in the middle of the screen */
@Composable
fun androidx.compose.foundation.layout.BoxScope.PlayerBadgesCentered(a: AppState) {
    Box(Modifier.align(Alignment.Center)) { PlayerBadges(a) }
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
    val spot = a.vodSpot[section]
    var cat by remember(p.id, section) { mutableStateOf(spot?.cat ?: ALL) }
    var list by remember(p.id, section) { mutableStateOf<List<Item>?>(null) }
    var err by remember(p.id, section) { mutableStateOf<String?>(null) }
    val catFocus = remember { FocusRequester() }
    LaunchedEffect(p.id, section) {
        val c = try { src.categories(section) } catch (e: Exception) { err = e.message; emptyList() }
        if (spot == null && cat == ALL && c.isNotEmpty()) cat = c.first().id
        cats = c
        // coming back from a film: the film itself gets the focus (in the grid), else the category list
        if (spot?.lastId == null) runCatching { catFocus.requestFocus() }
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
                    val catState = rememberLazyListState((rows.indexOfFirst { it.id == cat } - 3).coerceAtLeast(0))
                    LazyColumn(state = catState) {
                        itemsIndexed(rows, key = { _, it -> it.id }) { i, it ->
                            TvRow(Modifier.then(if (i == 1) Modifier.focusRequester(catFocus) else Modifier), selected = it.id == cat, onClick = { if (cat != it.id) { cat = it.id; a.vodSpot[section] = AppState.VodSpot(it.id) } }) { _ ->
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
                    else -> {
                        val here = a.vodSpot[section]?.takeIf { s -> s.cat == cat }
                        val gs = remember(cat) { LazyGridState(here?.index ?: 0, here?.offset ?: 0) }
                        PosterGrid(l, gs, here?.lastId) {
                            a.vodSpot[section] = AppState.VodSpot(cat, gs.firstVisibleItemIndex, gs.firstVisibleItemScrollOffset, it.id)
                            a.detail = it; a.go(Screen.DETAIL)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PosterGrid(l: List<Item>, state: LazyGridState = rememberLazyGridState(), focusId: String? = null, onClick: (Item) -> Unit) {
    LazyVerticalGrid(GridCells.Adaptive(132.dp), state = state, horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        items(l, key = { it.section.name + it.id }) {
            if (it.id == focusId) {
                // the film opened last time: focus goes back on it
                val fr = remember { FocusRequester() }
                Poster(it, Modifier.focusRequester(fr)) { onClick(it) }
                LaunchedEffect(Unit) { runCatching { fr.requestFocus() } }
            } else Poster(it) { onClick(it) }
        }
    }
}

@Composable
fun Poster(it: Item, modifier: Modifier = Modifier, onClick: () -> Unit) {
    var f by remember { mutableStateOf(false) }
    Column(
        modifier.scale(if (f) 1.06f else 1f).clip(RoundedCornerShape(10.dp)).background(if (f) C.focus else Color(0x1FFFFFFF))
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
    var det by remember(it.id) { mutableStateOf<Details?>(null) }
    LaunchedEffect(it.id) { det = runCatching { src.details(it) }.getOrNull() }
    val poster = it.logo.ifBlank { det?.poster.orEmpty() }
    val wide = det?.backdrop.orEmpty()
    Box(Modifier.fillMaxSize().background(Color(0xFF0B0716))) {
        // the film's own picture fills the background: the wide scene picture when the server has one, else the poster
        val bg = wide.ifBlank { poster }
        if (bg.isNotBlank()) AsyncImage(bg, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alpha = if (wide.isNotBlank()) 0.9f else 0.55f)
        // dark on the left and at the bottom so the words stay easy to read
        Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Brush.horizontalGradient(
            0f to Color(0xF20B0716), 0.45f to Color(0xB30B0716), 1f to Color(0x330B0716))))
        Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Brush.verticalGradient(
            0.55f to Color.Transparent, 1f to Color(0xE60B0716))))
        Row(Modifier.fillMaxSize().padding(36.dp)) {
            Box(Modifier.width(220.dp).aspectRatio(2f / 3f).clip(RoundedCornerShape(14.dp)).background(Color(0x33000000)), contentAlignment = Alignment.Center) {
                T(it.name.take(2).uppercase(), 40, C.dim, FontWeight.Bold)
                if (poster.isNotBlank()) AsyncImage(poster, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            }
            Spacer(Modifier.width(30.dp))
            Column(Modifier.weight(1f)) {
                T(it.name, 30, weight = FontWeight.Bold, lines = 2)
                Spacer(Modifier.height(6.dp))
                val rating = it.rating.takeIf { r -> r.isNotBlank() && r != "0" } ?: det?.rating.orEmpty()
                T(listOf(it.year.ifBlank { det?.year.orEmpty() }, if (rating.isNotBlank()) "★ $rating" else "", det?.duration.orEmpty(), det?.genre.orEmpty())
                    .filter { s -> s.isNotBlank() }.joinToString("   ·   "), 14, C.gold, lines = 1)
                Spacer(Modifier.height(10.dp))
                val plot = it.plot.ifBlank { det?.plot.orEmpty() }
                if (plot.isNotBlank()) T(plot, 15, Color(0xFFE6E0F2), lines = 5)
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
    var showList by remember { mutableStateOf(false) }
    var showSubs by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    androidx.activity.compose.BackHandler(enabled = showList) { showList = false; runCatching { focus.requestFocus() } }
    androidx.activity.compose.BackHandler(enabled = showSubs) { showSubs = false; runCatching { focus.requestFocus() } }
    LaunchedEffect(touch) { overlay = true; delay(4_500); overlay = false }
    LaunchedEffect(a.nowItem?.id, live) {
        epg = emptyList()
        val it = a.nowItem ?: return@LaunchedEffect
        if (live) epg = try { a.source?.epg(it).orEmpty() } catch (x: Exception) { emptyList() }
    }
    var buffered by remember { mutableStateOf(0L) }
    var res by remember { mutableStateOf("") }
    LaunchedEffect(req) {
        while (true) {
            pos = e.exo.currentPosition to e.exo.duration.coerceAtLeast(0)
            buffered = e.exo.totalBufferedDuration
            res = e.exo.videoFormat?.let { f ->
                val h = minOf(f.width, f.height).takeIf { it > 0 }?.let { "${it}p" } ?: ""
                val fps = f.frameRate.takeIf { it > 0 }?.let { " · ${Math.round(it)}fps" } ?: ""
                val mb = f.bitrate.takeIf { it > 0 }?.let { " · " + String.format(java.util.Locale.US, "%.1f Mbps", it / 1_000_000f) } ?: ""
                h + fps + mb
            } ?: ""
            delay(1_000)
        }
    }
    DisposableEffect(Unit) { onDispose { e.savePosition() } }

    Box(
        Modifier.fillMaxSize().background(Color.Black).focusRequester(focus).focusable()
            .onPreviewKeyEvent { k ->
                if (k.type != KeyEventType.KeyDown || showList || showSubs) return@onPreviewKeyEvent false
                when (k.nativeKeyEvent.keyCode) {
                    KeyEvent.KEYCODE_CAPTIONS, KeyEvent.KEYCODE_MENU -> { if (!live) showSubs = true; touch++; true }
                    KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_CHANNEL_UP -> { if (live) a.zap(-1); touch++; true }
                    KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_CHANNEL_DOWN -> { if (live) a.zap(1) else showSubs = true; touch++; true }
                    KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_MEDIA_REWIND -> { if (!live) e.exo.seekTo((e.exo.currentPosition - 10_000).coerceAtLeast(0)); touch++; true }
                    KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> { if (!live) e.exo.seekTo(e.exo.currentPosition + 10_000); touch++; true }
                    KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                        if (live && a.zapList.isNotEmpty()) showList = true
                        else if (e.error != null) e.retry()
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
        if (showList) ChannelPanel(a, Modifier.align(Alignment.CenterStart)) { ch, list ->
            a.playItem(ch, list, fullScreen = false)
            showList = false
            runCatching { focus.requestFocus() }
        }
        if (showSubs) SubtitlePanel(a, Modifier.align(Alignment.CenterEnd)) { showSubs = false; runCatching { focus.requestFocus() } }
        if (overlay && !showSubs) Column(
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
            // thin line: how strong the signal of the channel is (how much picture is already loaded ahead)
            if (live) {
                val f = (buffered / 15_000f).coerceIn(0f, 1f)
                val col = when { f > .6f -> Color(0xFF3EE08F); f > .25f -> Color(0xFFFFC14D); else -> Color(0xFFFF4D6D) }
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.width(180.dp).height(3.dp).clip(RoundedCornerShape(2.dp)).background(Color(0x33FFFFFF))) {
                        Box(Modifier.fillMaxWidth(f.coerceAtLeast(.04f)).fillMaxHeight().background(col))
                    }
                    Spacer(Modifier.width(10.dp))
                    T(L["signal"] + " " + (when { f > .6f -> L["sigGood"]; f > .25f -> L["sigMid"]; else -> L["sigLow"] }) + (if (res.isNotBlank()) "  ·  $res" else ""), 11, Color(0xB3FFFFFF))
                }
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
                Spacer(Modifier.height(6.dp))
                T("▼  " + L["subs"], 11, C.dim)
            }
        }
    }
}

/** Subtitles of the film: none, or a language the viewer picks (remembered for the next films). */
@Composable
fun SubtitlePanel(a: AppState, modifier: Modifier, close: () -> Unit) {
    val e = a.engine
    val subs = remember { e.subtitles() }
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
    Column(
        modifier.padding(24.dp).width(340.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xF0151A33))
            .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(12.dp)).padding(10.dp),
    ) {
        T(L["subs"], 17, weight = FontWeight.Bold, modifier = Modifier.padding(8.dp))
        val none = subs.none { it.selected }
        TvRow(Modifier.focusRequester(first), selected = none, onClick = { e.chooseSub(null); close() }) {
            T((if (none) "✓  " else "     ") + L["subsOff"], 15, modifier = Modifier.weight(1f))
        }
        if (subs.isEmpty()) T(L["subsNone"], 13, C.dim, modifier = Modifier.padding(10.dp), lines = 3)
        Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
            subs.forEach { s ->
                TvRow(selected = s.selected, onClick = { e.chooseSub(s); close() }) {
                    T((if (s.selected) "✓  " else "     ") + s.label, 15, modifier = Modifier.weight(1f))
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


/**
 * The channel list over the picture (OK in full screen): pick a channel with the remote.
 * ▶ (right) opens the categories / countries next to it, ◀ goes back to the channels.
 */
@Composable
private fun ChannelPanel(a: AppState, modifier: Modifier, onPick: (Item, List<Item>) -> Unit) {
    val src = a.source
    var list by remember { mutableStateOf(a.zapList.filterNot(::isHeader)) }
    var title by remember { mutableStateOf(L["hintLr"]) }
    var cats by remember { mutableStateOf<List<Category>>(emptyList()) }
    var showCats by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val cur = list.indexOfFirst { it.id == a.nowItem?.id }
    val st = rememberLazyListState((cur - 4).coerceAtLeast(0))
    val chFocus = remember { FocusRequester() }
    val catFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(50); runCatching { chFocus.requestFocus() } }
    LaunchedEffect(Unit) {
        val c = runCatching { src?.categories(Section.LIVE).orEmpty() }.getOrDefault(emptyList())
        cats = listOf(Category("__all", L["all"]), Category("__fav", L["fav"])) + c
    }
    LaunchedEffect(showCats) { if (showCats) { delay(60); runCatching { catFocus.requestFocus() } } }
    Row(modifier.padding(start = 16.dp).fillMaxHeight().padding(vertical = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        /* ---- channels */
        Column(
            Modifier.width(330.dp).fillMaxHeight().clip(RoundedCornerShape(16.dp)).background(Color(0xE6120E24))
                .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(16.dp)).padding(vertical = 8.dp)
                .onPreviewKeyEvent { k ->
                    if (k.type == KeyEventType.KeyDown && !showCats && k.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) { showCats = true; true } else false
                },
        ) {
            Row(Modifier.padding(horizontal = 14.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                T(title, 14, weight = FontWeight.Bold, modifier = Modifier.weight(1f))
                T((if (cur >= 0) "${cur + 1} / " else "") + list.size, 11, Color(0x99FFFFFF))
            }
            T("▶  " + L["hintUp"], 10, Color(0x80FFFFFF), modifier = Modifier.padding(start = 14.dp, bottom = 4.dp))
            if (loading) Busy()
            else if (list.isEmpty()) T(L["noResults"], 12, Color(0x99FFFFFF), modifier = Modifier.padding(14.dp))
            else LazyColumn(state = st) {
                itemsIndexed(list, key = { i, it -> it.id + "#" + i }) { i, it ->
                    val on = it.id == a.nowItem?.id
                    TvRow(if (i == cur.coerceAtLeast(0)) Modifier.focusRequester(chFocus) else Modifier, selected = on, height = 40.dp, onClick = { onPick(it, list) }) { f ->
                        T((if (it.number > 0) it.number else i + 1).toString(), 11, Color(0x99FFFFFF), modifier = Modifier.width(40.dp))
                        Box(Modifier.size(34.dp, 24.dp), contentAlignment = Alignment.Center) {
                            if (it.logo.isNotBlank()) AsyncImage(it.logo, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                        }
                        Spacer(Modifier.width(8.dp))
                        T(it.name, 12, if (on) C.gold else Color.White, if (f) FontWeight.SemiBold else FontWeight.Normal, Modifier.weight(1f))
                        if (on) LiveDot()
                    }
                }
            }
        }
        /* ---- categories / countries */
        if (showCats) Column(
            Modifier.width(260.dp).fillMaxHeight().clip(RoundedCornerShape(16.dp)).background(Color(0xE6120E24))
                .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(16.dp)).padding(vertical = 8.dp)
                .onPreviewKeyEvent { k ->
                    if (k.type == KeyEventType.KeyDown && k.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
                        showCats = false; scope.launch { delay(40); runCatching { chFocus.requestFocus() } }; true
                    } else false
                },
        ) {
            T(L["hintUp"], 14, weight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp))
            if (cats.isEmpty()) Busy()
            LazyColumn {
                itemsIndexed(cats, key = { _, c -> c.id }) { i, c ->
                    TvRow(if (i == 0) Modifier.focusRequester(catFocus) else Modifier, selected = c.name == title, height = 36.dp, onClick = {
                        showCats = false
                        title = c.name
                        loading = true
                        scope.launch {
                            val p = a.active
                            list = when (c.id) {
                                "__all" -> runCatching { src?.items(Section.LIVE, null).orEmpty() }.getOrDefault(emptyList())
                                "__fav" -> p?.let { a.store.favorites(it.id).filter { x -> x.section == Section.LIVE } }.orEmpty()
                                else -> runCatching { src?.items(Section.LIVE, c.id).orEmpty() }.getOrDefault(emptyList())
                            }.filterNot(::isHeader)
                            loading = false
                            runCatching { st.scrollToItem(0) }
                            delay(60); runCatching { chFocus.requestFocus() }
                        }
                    }) { f ->
                        T(c.name, 12, if (f) Color.White else Color(0xD9FFFFFF), if (f) FontWeight.SemiBold else FontWeight.Normal, Modifier.weight(1f))
                        if (c.count > 0) T(c.count.toString(), 10, Color(0x80FFFFFF))
                    }
                }
            }
        }
    }
}
