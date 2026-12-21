package com.roc.iptv

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackGroup
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** What to play: `urls` is asked again before every try (one-time links of MAC portals stay fresh). */
class PlayRequest(
    val title: String,
    val headers: Map<String, String>,
    val live: Boolean,
    val posKey: String? = null,
    val startMs: Long = 0,
    val urls: suspend () -> List<String>,
)

/**
 * The player: one ExoPlayer for the whole app. A stream is opened in several ways one after the other
 * (normal / OkHttp / as HLS) on every address it has, each try with a fresh address, until one shows a picture.
 */
@OptIn(UnstableApi::class)
class Engine(private val ctx: Context, private val store: Store) {
    var status by mutableStateOf("")
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var buffering by mutableStateOf(false)
        private set
    var playing by mutableStateOf(false)
        private set
    var current by mutableStateOf<PlayRequest?>(null)
        private set

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var job: Job? = null
    private var tries: List<Pair<String, Int>> = emptyList()
    private var attempt = 0
    private var readyOnce = false
    private var stall: kotlinx.coroutines.Job? = null

    val exo: ExoPlayer by lazy { build() }

    private fun build(): ExoPlayer {
        // enough picture kept ahead so a slow moment of the server does not stop the channel (big RAW / 4K streams too)
        val (min, max, start) = when (store.buffer) { 0 -> Triple(12_000, 40_000, 1_000); 2 -> Triple(35_000, 100_000, 3_000); else -> Triple(25_000, 70_000, 1_500) }
        val load = DefaultLoadControl.Builder().setBufferDurationsMs(min, max, start, start * 2)
            .setTargetBufferBytes(48 * 1024 * 1024).setPrioritizeTimeOverSizeThresholds(true).build()
        val renderers = DefaultRenderersFactory(ctx).setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)
            .setEnableDecoderFallback(true)
        return ExoPlayer.Builder(ctx, renderers).setLoadControl(load)
            .build().apply {
            playWhenReady = true
            trackSelectionParameters = subParams(trackSelectionParameters, store.subLang)
            addListener(object : Player.Listener {
                override fun onPlaybackStateChanged(state: Int) {
                    buffering = state == Player.STATE_BUFFERING
                    if (state == Player.STATE_READY) { readyOnce = true; error = null; status = ""; stall?.cancel() }
                    // a live channel that waits too long after playing: open it again (fresh address)
                    if (state == Player.STATE_BUFFERING && readyOnce && current?.live == true) {
                        stall?.cancel()
                        stall = scope.launch { delay(10_000); if (exo.playbackState == Player.STATE_BUFFERING) next("stall") }
                    }
                    if (state == Player.STATE_ENDED && current?.live == true) next("ended")
                }
                override fun onIsPlayingChanged(isPlaying: Boolean) { playing = isPlaying }
                override fun onPlayerError(e: PlaybackException) { next(e.errorCodeName) }
            })
        }
    }

    fun play(req: PlayRequest) {
        savePosition()
        current = req
        error = null
        readyOnce = false
        attempt = 0
        tries = emptyList()
        exo.stop()
        start(0, fresh = true)
    }

    /** try number `n`: (re)ask the addresses, open with the n-th way */
    private fun start(n: Int, fresh: Boolean) {
        val req = current ?: return
        job?.cancel()
        job = scope.launch {
            status = if (n == 0) "…" else "↻ ${n + 1}"
            val urls = try { req.urls() } catch (e: Exception) { emptyList() }
            if (urls.isEmpty()) { fail("No address"); return@launch }
            // ways per address: normal, OkHttp, as HLS (taken in turns over the addresses)
            val ways = ArrayList<Pair<String, Int>>()
            for (w in 0..2) urls.forEach { u -> ways += u to w }
            tries = ways
            if (n >= ways.size) { fail("Cannot open"); return@launch }
            attempt = n
            val (u, way) = ways[n]
            open(u, way, req)
            // never starts: next way after 10 s
            val t0 = System.currentTimeMillis()
            while (isActive && !readyOnce) {
                delay(250)
                if (System.currentTimeMillis() - t0 > 10_000) { next("timeout"); break }
            }
        }
    }

    private fun open(url: String, way: Int, req: PlayRequest) {
        val h = req.headers
        // a MAC portal keeps its box name; the others try the names of known players, one per way
        val ua = h["User-Agent"]?.takeIf { it.contains("MAG", true) } ?: listOf(Net.PLAYER_UA, "IPTVSmartersPlayer", "Lavf/60.3.100").getOrElse(way) { Net.PLAYER_UA }
        val ds = if (way == 1) OkHttpDataSource.Factory(Net.client).setUserAgent(ua).setDefaultRequestProperties(h - "User-Agent")
        else DefaultHttpDataSource.Factory().setUserAgent(ua).setDefaultRequestProperties(h - "User-Agent")
            .setAllowCrossProtocolRedirects(true).setConnectTimeoutMs(10_000).setReadTimeoutMs(20_000)
        val ext = DefaultExtractorsFactory().setTsExtractorFlags(DefaultTsPayloadReaderFactory.FLAG_ALLOW_NON_IDR_KEYFRAMES)
            .setConstantBitrateSeekingEnabled(true)
        val msf = DefaultMediaSourceFactory(ds, ext)
        val mi = MediaItem.Builder().setUri(Uri.parse(url)).apply {
            val path = url.substringBefore('?').lowercase()
            when {
                way == 2 || path.endsWith(".m3u8") -> setMimeType(MimeTypes.APPLICATION_M3U8)
                path.endsWith(".mpd") -> setMimeType(MimeTypes.APPLICATION_MPD)
            }
            // live at normal speed: no speeding up / slowing down that makes the picture jerk
            if (req.live) setLiveConfiguration(MediaItem.LiveConfiguration.Builder().setMinPlaybackSpeed(1f).setMaxPlaybackSpeed(1f).build())
        }.build()
        exo.setMediaSource(msf.createMediaSource(mi))
        exo.prepare()
        val pos = req.posKey?.let { store.position(it) } ?: 0L
        val at = if (req.startMs > 0) req.startMs else pos
        if (!req.live && at > 5_000) exo.seekTo(at)
        exo.playWhenReady = true
    }

    private fun next(why: String) {
        if (current == null) return
        if (readyOnce && current?.live == true) {
            // was playing and stopped: open again from the start of the list (fresh address)
            readyOnce = false
            start(0, fresh = true)
            return
        }
        val n = attempt + 1
        if (n >= tries.size.coerceAtLeast(1) && tries.isNotEmpty()) { fail(why); return }
        start(n, fresh = true)
    }

    private fun fail(why: String) {
        job?.cancel()
        error = why
        status = ""
    }

    /** subtitles: none unless the viewer picked a language (files marked "default" or "forced" are not turned on by themselves) */
    private fun subParams(p: TrackSelectionParameters, lang: String): TrackSelectionParameters =
        p.buildUpon()
            .setIgnoredTextSelectionFlags(C.SELECTION_FLAG_DEFAULT or C.SELECTION_FLAG_FORCED)
            .setSelectUndeterminedTextLanguage(false)
            .clearOverridesOfType(C.TRACK_TYPE_TEXT)
            .setPreferredTextLanguage(lang.ifBlank { null })
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, lang.isBlank())
            .build()

    /** one subtitle of the film that is playing */
    class Sub(val label: String, val lang: String, val group: TrackGroup, val index: Int, val selected: Boolean)

    fun subtitles(): List<Sub> {
        val out = ArrayList<Sub>()
        for (g in exo.currentTracks.groups) {
            if (g.type != C.TRACK_TYPE_TEXT) continue
            for (i in 0 until g.length) {
                if (!g.isTrackSupported(i)) continue
                val f = g.getTrackFormat(i)
                val lang = f.language.orEmpty()
                val name = f.label?.takeIf { it.isNotBlank() }
                    ?: lang.takeIf { it.isNotBlank() && it != "und" }?.let { java.util.Locale.forLanguageTag(it).getDisplayLanguage(java.util.Locale.getDefault()).replaceFirstChar { c -> c.uppercase() } }
                    ?: "Titra ${out.size + 1}"
                out += Sub(name, lang, g.mediaTrackGroup, i, g.isTrackSelected(i))
            }
        }
        return out
    }

    /** null = no subtitles; remembered for the next films */
    fun chooseSub(s: Sub?) {
        store.subLang = s?.lang?.ifBlank { "und" } ?: ""
        var p = subParams(exo.trackSelectionParameters, store.subLang)
        if (s != null) p = p.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            .setOverrideForType(TrackSelectionOverride(s.group, s.index)).build()
        exo.trackSelectionParameters = p
    }

    fun retry() { current?.let { play(it) } }

    fun savePosition() {
        val r = current ?: return
        val k = r.posKey ?: return
        if (!r.live && exo.duration > 0) {
            val p = exo.currentPosition
            store.savePosition(k, if (exo.duration - p < 60_000) 0 else p)
        }
    }

    fun stop() {
        savePosition()
        job?.cancel()
        current = null
        exo.stop()
        exo.clearMediaItems()
        error = null
        status = ""
    }

    fun release() { stop(); exo.release() }
}
