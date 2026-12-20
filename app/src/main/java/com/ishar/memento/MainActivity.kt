package com.ishar.memento

import android.app.Activity
import android.content.Intent
import android.content.pm.ActivityInfo
import android.os.Bundle
import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout

interface Screen {
    val view: View
    val bars: Int
    val darkIcons: Boolean
    /** Sembunyikan status bar dan tombol navigasi sistem (layar penuh). */
    val immersive: Boolean get() = false
    /** Izinkan layar berputar (landscape) saat layar ini tampil, mis. viewer untuk mirroring ke TV. */
    val allowRotate: Boolean get() = false
    fun onBack(): Boolean = false
    /** Tombol fisik (volume, D-pad, Page Up/Down). Return true jika dipakai. */
    fun onKey(code: Int): Boolean = false
    /** Aplikasi disembunyikan atau terkunci: hentikan tampilan ke TV. */
    fun onSuspend() {}
    fun onResumeScreen() {}
    fun release() {}
}

class MainActivity : Activity() {
    companion object {
        /** Kunci ulang jika aplikasi di latar belakang lebih lama dari ini. */
        const val RELOCK_AFTER_MS = 60_000L
        /**
         * Sembunyikan isi layar di daftar aplikasi terbaru. FLAG_SECURE hanya dipasang
         * saat aplikasi tidak tampil, jadi mirroring/cast ke TV dan screenshot tetap jalan
         * selama aplikasi dipakai.
         */
        const val SECURE_WHEN_HIDDEN = true
    }

    lateinit var store: AlbumStore
    lateinit var pins: PinStore
    var skipLockOnce = false

    private lateinit var host: FrameLayout
    private var content: Screen? = null
    private var albums: AlbumsScreen? = null
    private var lock: PinScreen? = null
    private var unlocked = false
    private var stoppedAt = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Theme.init(this)
        store = AlbumStore(this)
        pins = PinStore(this)
        host = FrameLayout(this)
        host.setBackgroundColor(Theme.p.paper)
        setContentView(host)
        showLock(if (pins.isSet()) PinScreen.Mode.UNLOCK else PinScreen.Mode.CREATE)
    }

    private fun showLock(mode: PinScreen.Mode) {
        content?.onSuspend()
        lock?.let { host.removeView(it.view) }
        val s = PinScreen(this, pins, mode) { onUnlocked() }
        lock = s
        host.addView(s.view)
        applyBars()
    }

    private fun onUnlocked() {
        unlocked = true
        lock?.let { host.removeView(it.view) }
        lock = null
        if (content == null) {
            val a = AlbumsScreen(this)
            albums = a
            setContent(a)
        } else {
            applyBars()
            content?.onResumeScreen()
        }
    }

    private fun setContent(s: Screen) {
        val old = content
        old?.let { host.removeView(it.view) }
        content = s
        host.addView(s.view, 0)
        if (old != null && old !== s) old.release()
        applyBars()
    }

    private fun applyBars() {
        val s = content
        if (lock != null || s == null) setBars(Theme.p.paper, !Theme.night, false) else setBars(s.bars, s.darkIcons, s.immersive)
        requestedOrientation = if (lock == null && s != null && s.allowRotate) ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR
        else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
    }

    @Suppress("DEPRECATION")
    private fun setBars(color: Int, darkIcons: Boolean, immersive: Boolean) {
        window.statusBarColor = color
        window.navigationBarColor = color
        var f = 0
        if (darkIcons) f = f or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        if (immersive) {
            f = f or View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        }
        window.decorView.systemUiVisibility = f
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) applyBars()
    }

    fun openViewer(a: Album) { setContent(ViewerScreen(this, a)) }

    fun closeViewer() {
        val a = albums ?: return
        setContent(a)
        a.refresh()
    }

    override fun onResume() {
        super.onResume()
        window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }

    override fun onPause() {
        if (SECURE_WHEN_HIDDEN) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        super.onPause()
    }

    override fun onStop() {
        super.onStop()
        stoppedAt = SystemClock.elapsedRealtime()
        content?.onSuspend()
    }

    override fun onStart() {
        super.onStart()
        val away = SystemClock.elapsedRealtime() - stoppedAt
        if (unlocked && lock == null && !skipLockOnce && stoppedAt > 0 && away > RELOCK_AFTER_MS) {
            unlocked = false
            showLock(PinScreen.Mode.UNLOCK)
        }
        skipLockOnce = false
        if (lock == null) content?.onResumeScreen()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (lock == null && event.repeatCount == 0 && content?.onKey(keyCode) == true) return true
        return super.onKeyDown(keyCode, event)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        albums?.onResult(requestCode, resultCode, data)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (lock != null) { moveTaskToBack(true); return }
        if (content?.onBack() == true) return
        super.onBackPressed()
    }
}
