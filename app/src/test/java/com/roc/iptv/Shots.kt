package com.roc.iptv

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/** A made-up subscription, only to draw the screens. */
private class FakeSource : Source {
    private val cats = listOf("Shqipëri", "Kosova", "Sport", "Filma 24/7", "Dokumentarë", "Fëmijë", "Muzikë", "Italia", "France", "UK")
    private val names = listOf("Lajme 24 FHD", "Kanali Një HD", "Sport Plus 1 4K", "Sport Plus 2 HD", "Film Max FHD", "Muzika HD", "Fëmijët TV SD", "Dokumentar 1 HD", "Lajme Ekspres FHD", "Kultura TV HD")
    private val live = (0 until 60).map { i ->
        Item("$i", names[i % names.size].let { if (i < names.size) it else it.replace(" ", " ${i / names.size + 1} ") }, Section.LIVE,
            "${i % 3}", number = 101 + i, archiveDays = if (i % 2 == 0) 7 else 0)
    }
    private val films = listOf("Nata e Fundit", "Rruga e Gjatë", "Qyteti i Heshtur", "Kufiri", "Deti i Kaltër", "Ylli i Mëngjesit", "Udhëtimi", "Mali i Zi", "Ura", "Zemra e Qytetit", "Fluturimi", "Vera e Fundit")
    override suspend fun login() = "30.06.2027"
    override suspend fun categories(section: Section) = when (section) {
        Section.LIVE -> cats.mapIndexed { i, c -> Category("${i % 3}".takeIf { i < 3 } ?: "c$i", c, -1) }
        else -> listOf(Category("a", "Aksion"), Category("b", "Komedi"), Category("c", "Drama"), Category("d", "Familjare"))
    }
    override suspend fun items(section: Section, categoryId: String?) = when (section) {
        Section.LIVE -> live.filter { categoryId == null || it.categoryId == categoryId }
        else -> films.mapIndexed { i, n -> Item("f$i", n, section, "a", rating = "${6 + i % 3}.${i % 10}", year = "${2018 + i % 7}") }
    }
    override suspend fun episodes(series: Item) = (1..8).map { Episode("e$it", "Episodi $it", 1, it) }
    override suspend fun urls(item: Item) = emptyList<String>()
    override suspend fun episodeUrls(series: Item, ep: Episode) = emptyList<String>()
    override suspend fun epg(item: Item): List<Epg> {
        val now = System.currentTimeMillis()
        val h = 45 * 60_000L
        val start = now - 26 * 60_000L
        val titles = listOf("Mëngjesi Live", "Edicioni Qendror", "Studio e Hapur", "Dokumentar: Alpet", "Lajmet e Natës", "Debat")
        return titles.mapIndexed { i, t -> Epg(start + (i - 1) * h, start + i * h, t) }
    }
}

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-xhdpi")
class Shots {
    @get:Rule val rule = createComposeRule()

    private fun state(): AppState {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val p = Playlist("demo", "Abonimi im", Kind.XTREAM, "http://demo.example", "demo", "demo")
        Store(ctx).apply { playlists = listOf(p); activeId = p.id }
        Sources.put(p, FakeSource())
        return AppState(ctx)
    }

    private fun shot(name: String) {
        rule.mainClock.advanceTimeBy(1500)
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(1500)
        val bmp = rule.onRoot().captureToImage().asAndroidBitmap()
        val dir = File("build/shots").apply { mkdirs() }
        FileOutputStream(File(dir, "$name.png")).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun open(s: Screen, setup: (AppState) -> Unit = {}) {
        rule.mainClock.autoAdvance = false
        val a = state()
        setup(a)
        a.screen = s
        rule.setContent { Root(a) }
    }

    @Test fun home() { open(Screen.HOME); shot("1-kryefaqja") }

    @Test fun live() {
        open(Screen.LIVE) { a ->
            a.nowItem = Item("0", "Lajme 24 FHD", Section.LIVE, "0", number = 101, archiveDays = 7)
        }
        shot("2-live")
    }

    @Test fun movies() { open(Screen.MOVIES); shot("3-filma") }

    @Test fun setup() {
        rule.mainClock.autoAdvance = false
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        Store(ctx).playlists = emptyList()
        val a = AppState(ctx)
        rule.setContent { Root(a) }
        shot("4-abonimi")
    }
}
