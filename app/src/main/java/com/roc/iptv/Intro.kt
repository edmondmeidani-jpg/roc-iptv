package com.roc.iptv

import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.datasource.RawResourceDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.delay

/** The 6-second Roc IPTV intro. OK or Back skips it. The subscription opens meanwhile. */
@Composable
fun IntroScreen(a: AppState) {
    val ctx = LocalContext.current
    val done = remember { booleanArrayOf(false) }
    val finish = { if (!done[0]) { done[0] = true; a.afterIntro() } }
    val player = remember {
        ExoPlayer.Builder(ctx).build().apply {
            setMediaItem(MediaItem.fromUri(RawResourceDataSource.buildRawResourceUri(R.raw.intro)))
            playWhenReady = true
            prepare()
        }
    }
    DisposableEffect(Unit) {
        val l = object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) { if (state == Player.STATE_ENDED) finish() }
            override fun onPlayerError(error: androidx.media3.common.PlaybackException) { finish() }
        }
        player.addListener(l)
        onDispose { player.removeListener(l); player.release() }
    }
    // open the subscription while the intro plays, so the home page is ready at once
    LaunchedEffect(Unit) {
        val src = a.source ?: return@LaunchedEffect
        runCatching { a.expiry = src.login() }
    }
    // go to the home page just before the last picture, so no black screen is ever seen
    LaunchedEffect(Unit) {
        val t0 = System.currentTimeMillis()
        while (!done[0]) {
            val d = player.duration
            if (d > 0 && player.currentPosition >= d - 250) { finish(); break }
            if (System.currentTimeMillis() - t0 > 7_500) { finish(); break }
            delay(50)
        }
    }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    BackHandler { finish() }
    Box(
        Modifier.fillMaxSize().focusRequester(focus).focusable()
            .onPreviewKeyEvent { k ->
                if (k.type == KeyEventType.KeyDown && k.nativeKeyEvent.keyCode in listOf(KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)) { finish(); true } else false
            },
    ) {
        AndroidView(
            factory = { c ->
                PlayerView(c).apply {
                    useController = false
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                    setShutterBackgroundColor(android.graphics.Color.TRANSPARENT)
                    setKeepContentOnPlayerReset(true)
                    isFocusable = false
                    this.player = player
                }
            },
            onRelease = { it.player = null },
            modifier = Modifier.fillMaxSize(),
        )
    }
}
