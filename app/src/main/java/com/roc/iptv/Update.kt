package com.roc.iptv

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File

/** New versions come from the GitHub releases of the app; they install over the old one, nothing is deleted. */
object Updater {
    private const val REPO = "edmondmeidani-jpg/roc-iptv"
    class Info(val build: Int, val url: String)

    suspend fun check(): Info? = withContext(Dispatchers.IO) {
        runCatching {
            val j = org.json.JSONObject(Net.get("https://api.github.com/repos/$REPO/releases/latest", mapOf("Accept" to "application/vnd.github+json")))
            val b = Regex("\\d+").find(j.getString("tag_name"))?.value?.toIntOrNull() ?: return@runCatching null
            if (BuildConfig.BUILD_NO <= 0 || b <= BuildConfig.BUILD_NO) return@runCatching null
            val assets = j.getJSONArray("assets")
            var url: String? = null
            for (i in 0 until assets.length()) assets.getJSONObject(i).let { if (it.getString("name").endsWith(".apk")) url = it.getString("browser_download_url") }
            url?.let { Info(b, it) }
        }.getOrNull()
    }

    suspend fun download(ctx: Context, info: Info, progress: (Float) -> Unit): File = withContext(Dispatchers.IO) {
        val dir = File(ctx.cacheDir, "updates").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
        val f = File(dir, "Roc-IPTV-${info.build}.apk")
        Net.client.newCall(Request.Builder().url(info.url).header("User-Agent", Net.UA).build()).execute().use { r ->
            if (!r.isSuccessful) throw java.io.IOException("HTTP " + r.code)
            val body = r.body ?: throw java.io.IOException("empty")
            val total = body.contentLength().toFloat()
            var done = 0L
            body.byteStream().use { inp -> f.outputStream().use { out ->
                val buf = ByteArray(64 * 1024)
                while (true) { val n = inp.read(buf); if (n < 0) break; out.write(buf, 0, n); done += n; if (total > 0) progress(done / total) }
            } }
        }
        f
    }

    /** false when the TV first has to allow installs from Roc IPTV (the settings page is opened) */
    fun install(ctx: Context, f: File): Boolean {
        if (Build.VERSION.SDK_INT >= 26 && !ctx.packageManager.canRequestPackageInstalls()) {
            val ok = runCatching { ctx.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + ctx.packageName)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
            if (ok) return false
        }
        val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)
        ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
        return true
    }
}

/** The "new version" window on top of the app. */
@Composable
fun UpdateDialog(a: AppState) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var info by remember { mutableStateOf<Updater.Info?>(null) }
    var shown by remember { mutableStateOf(true) }
    var prog by remember { mutableStateOf(-1f) }
    var msg by remember { mutableStateOf("") }
    var file by remember { mutableStateOf<File?>(null) }
    LaunchedEffect(Unit) { delay(5000); info = Updater.check() }
    val i = info ?: return
    if (!shown || a.screen == Screen.PLAYER || a.screen == Screen.INTRO) return
    val focus = remember { FocusRequester() }
    LaunchedEffect(i) { delay(150); runCatching { focus.requestFocus() } }
    androidx.activity.compose.BackHandler { shown = false }
    fun go() {
        file?.let { if (!Updater.install(ctx, it)) msg = L["updPerm"]; return }
        if (prog >= 0f) return
        prog = 0f; msg = ""
        scope.launch {
            try { val f = Updater.download(ctx, i) { p -> prog = p }; file = f; prog = 1f; if (!Updater.install(ctx, f)) msg = L["updPerm"] }
            catch (e: Exception) { prog = -1f; msg = L["updFail"] }
        }
    }
    Box(Modifier.fillMaxSize().background(Color(0xB3000000)), contentAlignment = Alignment.Center) {
        Column(Modifier.width(460.dp).clip(RoundedCornerShape(18.dp)).background(Color(0xF0181230)).padding(24.dp)) {
            T("⬆  " + L["updTitle"], 18, Color.White, FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            T(L["updText"].format(i.build), 13, Color(0xD9FFFFFF), lines = 4)
            Spacer(Modifier.height(14.dp))
            if (prog >= 0f) {
                Box(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(Color(0x33FFFFFF))) {
                    Box(Modifier.fillMaxWidth(prog.coerceIn(0f, 1f)).fillMaxHeight().background(C.gold))
                }
                Spacer(Modifier.height(6.dp))
                T(if (prog < 1f) L["updDl"] + " " + (prog * 100).toInt() + "%" else L["updReady"], 12, Color(0xB3FFFFFF))
                Spacer(Modifier.height(10.dp))
            }
            if (msg.isNotBlank()) { T(msg, 12, C.gold, lines = 3); Spacer(Modifier.height(10.dp)) }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Pill(if (file != null) L["updInstall"] else L["updNow"], Modifier.focusRequester(focus)) { go() }
                Pill(L["updLater"], strong = false) { shown = false }
            }
        }
    }
}
