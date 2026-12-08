package com.roc.iptv

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.runtime.remember

class MainActivity : ComponentActivity() {
    private lateinit var app: AppState

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        Disk.dir = java.io.File(filesDir, "lists").apply { mkdirs() }
        app = AppState(applicationContext)
        setContent {
            val a = remember { app }
            BackHandler { if (!a.goBack()) finish() }
            Root(a)
        }
    }

    override fun onStop() {
        super.onStop()
        app.engine.savePosition()
        app.engine.exo.pause()
    }

    override fun onStart() {
        super.onStart()
        if (app.screen == Screen.PLAYER || app.screen == Screen.LIVE) app.engine.exo.play()
    }

    override fun onDestroy() {
        super.onDestroy()
        if (isFinishing) app.engine.release()
    }
}
