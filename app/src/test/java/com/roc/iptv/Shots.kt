package com.roc.iptv

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import org.robolectric.Robolectric
import org.robolectric.shadows.ShadowLooper
import java.util.concurrent.TimeUnit
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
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
    private val ctx get() = ApplicationProvider.getApplicationContext<android.content.Context>()

    private fun state(): AppState {
        val p = Playlist("demo", "Abonimi im", Kind.XTREAM, "http://demo.example", "demo", "demo")
        Store(ctx).apply { playlists = listOf(p); activeId = p.id }
        Sources.put(p, FakeSource())
        return AppState(ctx)
    }

    private fun draw(name: String, a: AppState) {
        val act = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        act.setContent { Root(a) }
        repeat(40) {
            ShadowLooper.idleMainLooper(150, TimeUnit.MILLISECONDS)
            Thread.sleep(40)
            act.window.decorView.invalidate()
        }
        println("SHOT $name expiry='${a.expiry}' screen=${a.screen} now=${a.nowItem?.name}")
        val v = act.window.decorView
        val bmp = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(bmp))
        val dir = File("build/shots").apply { mkdirs() }
        FileOutputStream(File(dir, "$name.png")).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun home() { draw("1-kryefaqja", state()) }

    @Test fun live() {
        val a = state()
        a.nowItem = Item("0", "Lajme 24 FHD", Section.LIVE, "0", number = 101, archiveDays = 7)
        a.screen = Screen.LIVE
        draw("2-live", a)
    }

    @Test fun movies() { val a = state(); a.screen = Screen.MOVIES; draw("3-filma", a) }

    @Test fun setup() {
        Store(ctx).playlists = emptyList()
        draw("4-abonimi", AppState(ctx))
    }
}
