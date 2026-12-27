package com.sham.missions

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.media.AudioManager
import android.media.ToneGenerator
import android.net.Uri
import android.opengl.GLSurfaceView
import android.os.Build
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.widget.FrameLayout
import java.util.Locale

class MainActivity : Activity(), GameUi, Host {
    private lateinit var save: Save
    private lateinit var game: Game
    private lateinit var gl: GLSurfaceView
    private lateinit var ui: Ui
    private var tts: TextToSpeech? = null
    private var tone: ToneGenerator? = null
    private var voiceReady = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        save = Save(getSharedPreferences("save", MODE_PRIVATE))
        game = Game(save)
        game.ui = this
        game.onArrive = { runOnUiThread { ui.go(Screen.PLAY); ui.toast("وصلت على ${GOVS[save.current].name}") } }
        tts = TextToSpeech(this) { status ->
            if (status == TextToSpeech.SUCCESS) voiceReady = (tts?.setLanguage(Locale("ar")) ?: -2) >= 0
        }
        tone = try { ToneGenerator(AudioManager.STREAM_MUSIC, 90) } catch (e: RuntimeException) { null }
        volumeControlStream = AudioManager.STREAM_MUSIC
        ui = Ui(this, game, save, this)
        gl = GLSurfaceView(this)
        gl.setEGLContextClientVersion(3)
        gl.preserveEGLContextOnPause = true // حتى ما يعيد التحميل لما ترجع من اليوتيوب
        gl.setRenderer(Gfx(game, assets) { percent, error ->
            runOnUiThread {
                ui.progress = percent
                ui.error = error
                if (error != null) ui.screen = Screen.LOADING
                else if (percent >= 100 && ui.screen == Screen.LOADING) ui.go(if (save.accepted) Screen.MENU else Screen.WELCOME)
            }
        })
        val root = FrameLayout(this)
        root.addView(gl); root.addView(ui)
        setContentView(root)
    }

    override fun dialog(name: String, text: String, done: () -> Unit) {
        game.paused = true
        runOnUiThread { if (ui.screen == Screen.PLAY) ui.say(name, text, done) }
    }

    override fun toast(text: String) = runOnUiThread { ui.toast(text) }

    override fun speak(text: String) {
        if (save.voice && voiceReady) tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "line")
    }

    override fun hush() { tts?.stop() }
    override fun open(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (e: ActivityNotFoundException) {
            ui.toast("ما في تطبيق يفتح الرابط على هالجهاز")
        }
    }
    override fun horn() { tone?.startTone(ToneGenerator.TONE_CDMA_ABBR_ALERT, 500) }
    override fun quit() = finish()
    override fun onGl(f: () -> Unit) = gl.queueEvent { f() }

    @Deprecated("Deprecated in Java")
    @SuppressLint("MissingSuperCall")
    override fun onBackPressed() = ui.onBack()

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus) return
        if (Build.VERSION.SDK_INT >= 30) {
            window.insetsController?.let {
                it.hide(WindowInsets.Type.systemBars())
                it.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        }
    }

    override fun onResume() { super.onResume(); gl.onResume() }
    override fun onPause() { ui.reset(); tts?.stop(); gl.onPause(); super.onPause() }
    override fun onDestroy() { tts?.shutdown(); tone?.release(); super.onDestroy() }
}
