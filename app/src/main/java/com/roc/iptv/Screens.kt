package com.roc.iptv

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun Root(a: AppState) {
    LaunchedEffect(Unit) { a.syncCloud() }
    RocBackground {
        if (a.locked && a.screen != Screen.INTRO) { LockScreen(a); return@RocBackground }
        when (a.screen) {
            Screen.INTRO -> IntroScreen(a)
            Screen.SETUP -> SetupScreen(a)
            Screen.HOME -> HomeScreen(a)
            Screen.LIVE -> LiveScreen(a)
            Screen.MOVIES -> VodScreen(a, Section.MOVIES)
            Screen.SERIES -> VodScreen(a, Section.SERIES)
            Screen.DETAIL -> DetailScreen(a)
            Screen.PLAYER -> PlayerScreen(a)
            Screen.SEARCH -> SearchScreen(a)
            Screen.SETTINGS -> SettingsScreen(a)
        }
        UpdateDialog(a)
    }
}

/** Top line of the design: Home | Live | Movies | Series | [search]  ……  logo */
@Composable
fun TopBar(a: AppState, current: Screen) {
    Row(Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
        listOf(Screen.HOME to L["home"], Screen.LIVE to L["live"], Screen.MOVIES to L["movies"], Screen.SERIES to L["series"]).forEach { (s, label) ->
            var f by remember { mutableStateOf(false) }
            Text2(label, if (s == current) C.gold else if (f) Color.White else C.dim, if (s == current || f) FontWeight.Bold else FontWeight.Medium,
                Modifier.onFocusChanged { f = it.isFocused }.clip(RoundedCornerShape(6.dp)).background(if (f) C.focus else Color.Transparent)
                    .clickable(remember { MutableInteractionSource() }, null) { if (s == Screen.HOME) a.home() else if (s != current) { a.back.clear(); a.back.add(Screen.HOME); a.screen = s } }
                    .padding(horizontal = 8.dp, vertical = 4.dp))
            T("|", 14, C.dim)
        }
        Spacer(Modifier.width(14.dp))
        var sf by remember { mutableStateOf(false) }
        Row(
            Modifier.width(260.dp).height(32.dp).clip(RoundedCornerShape(16.dp)).background(Color(0x22FFFFFF))
                .border(if (sf) 2.dp else 1.dp, if (sf) Color.White else Color(0x77FFFFFF), RoundedCornerShape(16.dp))
                .onFocusChanged { sf = it.isFocused }.clickable(remember { MutableInteractionSource() }, null) { a.go(Screen.SEARCH) }
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) { T("⌕  " + L["search"], 13, C.dim) }
        Spacer(Modifier.weight(1f))
        var gf by remember { mutableStateOf(false) }
        T("⚙", 18, if (gf) Color.White else C.dim, modifier = Modifier.onFocusChanged { gf = it.isFocused }.clip(RoundedCornerShape(6.dp))
            .background(if (gf) C.focus else Color.Transparent).clickable(remember { MutableInteractionSource() }, null) { a.go(Screen.SETTINGS) }.padding(6.dp))
        Spacer(Modifier.width(12.dp))
        Logo()
    }
}

@Composable
private fun Text2(s: String, color: Color, w: FontWeight, m: Modifier) = androidx.compose.material3.Text(s, m, color = color, fontSize = 15.sp, fontWeight = w)

/* ======================================================================= Home: 4 big 3D orbs */
@Composable
fun HomeScreen(a: AppState) {
    val p = a.active ?: return
    var err by remember(p.id) { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val now = rememberNow()
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
    LaunchedEffect(p.id, a.reloadTick) {
        val src = a.source ?: return@LaunchedEffect
        busy = true; err = null
        try { a.expiry = src.login(); a.prefetch() } catch (e: Exception) { err = L["loginFail"] + " (" + (e.message ?: "") + ")" }
        busy = false
    }
    Box(Modifier.fillMaxSize()) {
        /* ---- top line */
        Row(Modifier.fillMaxWidth().padding(start = 44.dp, end = 44.dp, top = 26.dp), verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(R.drawable.roc_logo), null, Modifier.size(72.dp))
            Spacer(Modifier.width(26.dp))
            Column(Modifier.width(250.dp).height(66.dp).glass(RoundedCornerShape(16.dp)).padding(horizontal = 14.dp, vertical = 7.dp)) {
                T(Dates.day(now), 12, weight = FontWeight.SemiBold)
                T(Dates.greeting(now) + (if (busy) " · " + L["refreshing"] else ""), 10, Color(0x99FFFFFF))
                Spacer(Modifier.weight(1f))
                T(Dates.time(now), 20, weight = FontWeight.Light)
            }
            Spacer(Modifier.width(28.dp))
            val days = Dates.daysLeft(a.expiry)
            if (a.expiry.isNotBlank()) Column(Modifier.width(190.dp)) {
                T(L["expiresIn"], 12, Color(0xB3FFFFFF))
                Spacer(Modifier.height(9.dp))
                Box(Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)).background(Color(0x1FFFFFFF))) {
                    Box(Modifier.fillMaxWidth(((days ?: 365).toFloat() / 365f).coerceIn(0.03f, 1f)).fillMaxHeight()
                        .background(Brush.horizontalGradient(listOf(Color(0xFF22E1FF), Color(0xFF9B5CFF), Color(0xFFFF4FB8)))))
                }
                Spacer(Modifier.height(8.dp))
                T(if (days != null) "$days ${L["days"]}" else a.expiry, 15, weight = FontWeight.Bold, modifier = Modifier.align(Alignment.End))
            }
            Spacer(Modifier.weight(1f))
            SmallOrb(Ico.user) { a.go(Screen.SETTINGS) }
            Spacer(Modifier.width(12.dp))
            SmallOrb(Ico.refresh) { a.refresh() }
            Spacer(Modifier.width(12.dp))
            SmallOrb(Ico.search) { a.go(Screen.SEARCH) }
        }
        /* ---- the 4 big orbs */
        Row(Modifier.align(Alignment.Center).padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(70.dp)) {
            fun n(sec: Section, w: String) = a.counts[sec]?.let { String.format(java.util.Locale.FRANCE, "%,d", it).replace('\u202F', ' ').replace('\u00A0', ' ') + " " + L[w] } ?: ""
            BigOrb(L["liveTv"], Ico.tv, Modifier.focusRequester(first), n(Section.LIVE, "nChannels")) { a.openLive() }
            BigOrb(L["movies"], Ico.film, sub = n(Section.MOVIES, "nMovies")) { a.go(Screen.MOVIES) }
            BigOrb(L["series"], Ico.reel, sub = n(Section.SERIES, "nSeries")) { a.go(Screen.SERIES) }
            BigOrb(L["catchup"], Ico.replay) { a.openLive(CATCHUP) }
        }
        err?.let { T(it, 13, C.live, lines = 2, modifier = Modifier.align(Alignment.Center).padding(top = 330.dp)) }
        /* ---- bottom */
        Column(Modifier.align(Alignment.BottomStart).padding(start = 44.dp, bottom = 30.dp).glass(RoundedCornerShape(14.dp)).padding(horizontal = 14.dp, vertical = 9.dp)) {
            InfoLine("MAC", a.store.deviceMac)
            InfoLine(L["subscription"], p.name)
            if (a.expiry.isNotBlank()) InfoLine(L["expires"], a.expiry)
            a.licence?.let { InfoLine("Roc IPTV", licenceText(it)) }
        }
        Row(Modifier.align(Alignment.BottomEnd).padding(end = 44.dp, bottom = 30.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OrbPill(L["fav"], Ico.heart) { a.openLive(FAVS) }
            OrbPill(L["changeSub"], Ico.list) { a.go(Screen.SETTINGS) }
            OrbPill(L["settings"], Ico.gear) { a.go(Screen.SETTINGS) }
        }
    }
}

@Composable
private fun InfoLine(k: String, v: String) {
    Row(Modifier.padding(vertical = 1.dp)) {
        T(k, 10, Color(0x99FFFFFF), modifier = Modifier.width(80.dp))
        T(v, 10, weight = FontWeight.SemiBold)
    }
}

@Composable
private fun HomeTile(icon: String, title: String, sub: String, bg: Brush, modifier: Modifier, onClick: () -> Unit) {
    var f by remember { mutableStateOf(false) }
    Box(
        modifier.height(170.dp).scale(if (f) 1.04f else 1f).clip(RoundedCornerShape(16.dp)).background(bg)
            .border(if (f) 3.dp else 1.dp, if (f) Color.White else Color(0x44FFFFFF), RoundedCornerShape(16.dp))
            .onFocusChanged { f = it.isFocused }.clickable(remember { MutableInteractionSource() }, null, onClick = onClick).padding(20.dp),
    ) {
        T(icon, 40, modifier = Modifier.align(Alignment.TopStart))
        Column(Modifier.align(Alignment.BottomStart)) {
            T(title, 24, weight = FontWeight.Bold)
            if (sub.isNotBlank()) T(sub, 13, Color(0xDDFFFFFF))
        }
    }
}

@Composable
fun SmallCard(it: Item, onClick: () -> Unit) {
    var f by remember { mutableStateOf(false) }
    Column(
        Modifier.width(150.dp).clip(RoundedCornerShape(10.dp)).background(if (f) C.focus else Color(0x22FFFFFF))
            .border(if (f) 2.dp else 0.dp, if (f) Color.White else Color.Transparent, RoundedCornerShape(10.dp))
            .onFocusChanged { f = it.isFocused }.clickable(remember { MutableInteractionSource() }, null, onClick = onClick).padding(8.dp),
    ) {
        Box(Modifier.fillMaxWidth().height(if (it.section == Section.LIVE) 70.dp else 180.dp).clip(RoundedCornerShape(8.dp)).background(Color(0x33000000)), contentAlignment = Alignment.Center) {
            if (it.logo.isNotBlank()) AsyncImage(it.logo, null, Modifier.fillMaxSize().padding(if (it.section == Section.LIVE) 10.dp else 0.dp),
                contentScale = if (it.section == Section.LIVE) androidx.compose.ui.layout.ContentScale.Fit else androidx.compose.ui.layout.ContentScale.Crop)
            else T(it.name.take(2).uppercase(), 22, C.dim, FontWeight.Bold)
        }
        Spacer(Modifier.height(6.dp))
        T(it.name, 12)
    }
}

/* ======================================================================= Add a subscription */
@Composable
fun Field(label: String, value: String, onChange: (String) -> Unit, password: Boolean = false, modifier: Modifier = Modifier) {
    var f by remember { mutableStateOf(false) }
    Column(modifier) {
        T(label, 12, C.dim)
        Spacer(Modifier.height(4.dp))
        BasicTextField(
            value, onChange, singleLine = true,
            textStyle = TextStyle(color = C.text, fontSize = 15.sp),
            cursorBrush = Brush.verticalGradient(listOf(Color.White, Color.White)),
            visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
            keyboardOptions = KeyboardOptions(keyboardType = if (password) KeyboardType.Password else KeyboardType.Uri),
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(Color(0x26FFFFFF))
                .border(if (f) 2.dp else 1.dp, if (f) Color.White else Color(0x44FFFFFF), RoundedCornerShape(8.dp))
                .onFocusChanged { f = it.isFocused }.padding(horizontal = 12.dp, vertical = 11.dp),
        )
    }
}

@Composable
fun SetupScreen(a: AppState) {
    val ed = a.editing
    var kind by remember { mutableStateOf(ed?.kind?.takeIf { it != Kind.FREE } ?: Kind.XTREAM) }
    var name by remember { mutableStateOf(ed?.name ?: "") }
    var url by remember { mutableStateOf(ed?.url ?: "") }
    var user by remember { mutableStateOf(ed?.user ?: "") }
    var pass by remember { mutableStateOf(ed?.pass ?: "") }
    var mac by remember { mutableStateOf(ed?.mac?.ifBlank { null } ?: a.store.deviceMac) }
    DisposableEffect(Unit) { onDispose { a.editing = null } }
    var msg by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    // playlists added from the phone (QR code) come in by themselves
    LaunchedEffect(Unit) { while (true) { delay(5_000); a.syncCloud() } }
    Row(Modifier.fillMaxSize().padding(horizontal = 40.dp, vertical = 26.dp)) {
        Column(Modifier.weight(0.42f).fillMaxHeight(), verticalArrangement = Arrangement.Top) {
            Logo()
            Spacer(Modifier.height(14.dp))
            T(L["welcome"], 24, weight = FontWeight.Bold, lines = 2)
            Spacer(Modifier.height(6.dp))
            T(L["onlyPlayer"], 13, C.dim, lines = 3)
            Spacer(Modifier.height(12.dp))
            T(L["deviceMac"] + ": " + a.store.deviceMac, 13, C.gold)
            a.licence?.let { T(licenceText(it), 12, C.dim) }
            Spacer(Modifier.height(16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                QrCode(Cloud.panelLink(a.store.deviceMac, a.store.deviceKey), 116.dp)
                Spacer(Modifier.width(14.dp))
                T(L["scanQr"], 12, Color(0xD9FFFFFF), lines = 4, modifier = Modifier.width(150.dp))
            }
        }
        Column(Modifier.weight(0.58f).fillMaxHeight().clip(RoundedCornerShape(16.dp)).background(C.panel).padding(22.dp)) {
            if (ed != null) { T(L["editTitle"] + " · " + ed.name, 16, C.gold, weight = FontWeight.Bold); Spacer(Modifier.height(10.dp)) }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf(Kind.XTREAM to "Xtream Codes", Kind.M3U to "M3U", Kind.MAC to "MAC Portal").forEach { (k, l) ->
                    Pill(l, strong = kind == k) { kind = k; msg = null }
                }
            }
            Spacer(Modifier.height(14.dp))
            Field(L["name"], name, { name = it })
            Spacer(Modifier.height(10.dp))
            when (kind) {
                Kind.XTREAM -> {
                    Field(L["server"], url, { url = it })
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Field(L["user"], user, { user = it }, modifier = Modifier.weight(1f))
                        Field(L["pass"], pass, { pass = it }, password = true, modifier = Modifier.weight(1f))
                    }
                }
                Kind.M3U -> Field(L["m3uUrl"], url, { url = it })
                Kind.MAC -> {
                    Field(L["portal"], url, { url = it })
                    Spacer(Modifier.height(10.dp))
                    Field(L["mac"], mac, { mac = it.uppercase() })
                }
                Kind.FREE -> {}
            }
            Spacer(Modifier.height(16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Pill(if (busy) L["checking"] else L["save"]) {
                    if (busy || url.isBlank()) return@Pill
                    busy = true; msg = null
                    val p = Playlist(ed?.id ?: System.currentTimeMillis().toString(), name.ifBlank { url.substringAfter("//").substringBefore("/").substringBefore(":") },
                        kind, url.trim(), user.trim(), pass.trim(), if (kind == Kind.MAC) mac.trim() else "")
                    scope.launch {
                        try {
                            if (ed != null) Sources.drop(ed)
                            a.expiry = Sources.of(p, a.store.deviceMac).login()
                            if (ed != null) a.updatePlaylist(ed, p) else a.addPlaylist(p)
                        } catch (e: Exception) {
                            msg = L["loginFail"] + " (" + (e.message ?: "") + ")"
                        }
                        busy = false
                    }
                }
                if (a.playlists.isNotEmpty()) { Spacer(Modifier.width(10.dp)); Pill(L["back"], strong = false) { a.editing = null; a.goBack() || run { a.home(); true } } }
            }
            msg?.let { Spacer(Modifier.height(10.dp)); T(it, 13, C.live, lines = 3) }
            Spacer(Modifier.height(16.dp))
            FreeButtons(a)
        }
    }
}

/* ======================================================================= Settings */
@Composable
fun SettingsScreen(a: AppState) {
    Column(Modifier.fillMaxSize()) {
        TopBar(a, Screen.SETTINGS)
        Row(Modifier.fillMaxSize().padding(horizontal = 30.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            Column(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(14.dp)).background(C.panel).padding(14.dp)) {
                T(L["playlists"], 17, weight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                LazyColumn(Modifier.weight(1f)) {
                    items(a.playlists, key = { it.id }) { p ->
                        TvRow(selected = p.id == a.active?.id, height = 56.dp, onClick = { a.use(p) }) {
                            Column(Modifier.weight(1f)) {
                                T(p.name, 14, weight = FontWeight.SemiBold)
                                T(p.kind.name + " · " + p.url.substringAfter("//").substringBefore("/"), 11, C.dim)
                            }
                            if (p.id == a.active?.id) T("✓", 16, C.gold)
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Pill("+ " + L["add"]) { a.go(Screen.SETUP) }
                    a.active?.takeIf { it.kind != Kind.FREE }?.let { p -> Pill("✎ " + L["edit"], strong = false) { a.startEdit(p) } }
                    a.active?.let { p -> Pill(L["remove"] + " “" + p.name + "”", strong = false) { a.removePlaylist(p) } }
                }
            }
            Column(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(14.dp)).background(C.panel).padding(14.dp)) {
                T(L["buffer"], 17, weight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                var b by remember { mutableStateOf(a.store.buffer) }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    listOf(0 to L["fast"], 1 to L["normal"], 2 to L["stable"]).forEach { (v, l) -> Pill(l, strong = b == v) { b = v; a.store.buffer = v } }
                }
                Spacer(Modifier.height(14.dp))
                CodeBox(a)
                Spacer(Modifier.height(14.dp))
                FreeButtons(a)
                Spacer(Modifier.height(14.dp))
                T(L["intro"], 17, weight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                var intro by remember { mutableStateOf(a.store.intro) }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Pill(L["on"], strong = intro) { intro = true; a.store.intro = true }
                    Pill(L["off"], strong = !intro) { intro = false; a.store.intro = false }
                }
                Spacer(Modifier.height(18.dp))
                T(L["deviceMac"], 14, C.dim)
                T(a.store.deviceMac, 18, C.gold, FontWeight.Bold)
                Spacer(Modifier.height(18.dp))
                T("Roc IPTV 1.0", 13, C.dim)
                T(L["onlyPlayer"], 12, C.dim, lines = 2)
            }
        }
    }
}


fun licenceText(l: Licence): String =
    if (l.trial) L["trialLeft"].replace("%d", l.daysLeft.toString())
    else L["activeUntil"].replace("%s", java.text.SimpleDateFormat("dd.MM.yyyy", java.util.Locale.US).format(java.util.Date(l.until)))

/** the app is closed: trial over (or blocked) – the owner activates it from the panel */
@Composable
fun LockScreen(a: AppState) {
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { a.engine.stop() }
    LaunchedEffect(Unit) { while (true) { delay(20_000); a.syncCloud() } }
    Row(Modifier.fillMaxSize().padding(horizontal = 60.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(R.drawable.roc_logo_h), null, Modifier.height(46.dp))
            Spacer(Modifier.height(22.dp))
            T(L["lockTitle"], 26, weight = FontWeight.Bold, lines = 2)
            Spacer(Modifier.height(8.dp))
            T(L["lockText"], 14, C.dim, lines = 4)
            Spacer(Modifier.height(16.dp))
            T("MAC: " + a.store.deviceMac, 18, C.gold, FontWeight.Bold)
            Spacer(Modifier.height(18.dp))
            Pill(if (busy) L["checking"] else L["checkAgain"]) {
                if (busy) return@Pill
                busy = true
                scope.launch { a.syncCloud(); busy = false }
            }
            Spacer(Modifier.height(18.dp))
            CodeBox(a)
        }
        Spacer(Modifier.width(30.dp))
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            QrCode(Cloud.panelLink(a.store.deviceMac, a.store.deviceKey), 170.dp)
            Spacer(Modifier.height(10.dp))
            T(L["scanQr"], 12, C.dim, lines = 3, modifier = Modifier.width(200.dp))
        }
    }
}


/** box to type the activation code bought from the seller */
@Composable
fun CodeBox(a: AppState) {
    var code by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    Column {
        T(L["codeTitle"], 14, weight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Field("", code, { code = it.uppercase().take(20) }, modifier = Modifier.width(220.dp))
            Spacer(Modifier.width(10.dp))
            Pill(if (busy) L["checking"] else L["activate"]) {
                if (busy || code.isBlank()) return@Pill
                busy = true; msg = null
                scope.launch { msg = a.redeem(code) ?: L["codeOk"]; busy = false; if (!a.locked) code = "" }
            }
        }
        msg?.let { Spacer(Modifier.height(6.dp)); T(it, 12, if (it == L["codeOk"]) Color(0xFF7CF2B0) else C.live, lines = 2) }
    }
}

/** buttons that add the free, legal channels / films / series of a country */
@Composable
fun FreeButtons(a: AppState) {
    T(L["freeTitle"], 14, weight = FontWeight.Bold)
    T(L["freeText"], 11, C.dim, lines = 2)
    Spacer(Modifier.height(6.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("al" to "Shqipëri", "xk" to "Kosovë", "fr" to "France", "it" to "Italia", "de" to "Deutschland").forEach { (c, n) ->
            Pill(n, strong = false) { a.addFree(c, n) }
        }
    }
}
