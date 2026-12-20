package com.ishar.memento

import android.app.Presentation
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.hardware.display.DisplayManager
import android.media.MediaRouter
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.util.LruCache
import android.view.Display
import android.view.Gravity
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.Toast
import java.io.File
import java.util.Locale
import java.util.concurrent.Executors
import java.util.zip.ZipFile
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Satu foto satu layar, utuh di atas latar hitam pekat, layar penuh.
 * Semua kontrol tersembunyi; ketuk untuk menampilkan. Geser atas/bawah pindah foto.
 * Jika ada layar kedua (HDMI atau Miracast), foto dikirim penuh ke TV seperti presentasi.
 */
class ViewerScreen(private val act: MainActivity, private val album: Album) : Screen {
    companion object {
        /** Kontrol hilang sendiri setelah sekian ms. 0 = tetap tampil sampai diketuk lagi. */
        const val AUTO_HIDE_MS = 4000L
        /** Tombol volume atas/bawah memindah foto (berguna untuk presentasi). */
        const val VOLUME_KEYS_MOVE = true
    }

    private val ctx: Context = act
    private val store = act.store
    private val main = Handler(Looper.getMainLooper())
    private val ink = Color.parseColor("#F2EBDC")
    private val gold = Color.parseColor("#D4AF55")
    private val rule = Color.parseColor("#2A2620")

    private val root = FrameLayout(ctx)
    private val top = LinearLayout(ctx)
    private val bottom = LinearLayout(ctx)
    private val pager = PagerScroll(ctx)
    private val attached = HashMap<Int, PhotoView>()
    private val counter = UI.text(ctx, "", 14f, gold, tnum = true)

    override val view: View get() = root
    override val bars: Int get() = Color.BLACK
    override val darkIcons: Boolean get() = false
    override val immersive: Boolean get() = true

    private var names: List<String> = emptyList()
    private var zip: ZipFile? = null
    private var index = 0
    private var released = false
    private var suspended = false
    private var controlsOn = false
    private var pinned = false
    private var current: Zips.Loaded? = null
    private var tv: TvPresentation? = null
    private val hideRun = Runnable { setControls(false) }
    private val rots = store.rotations(album.id)
    private val pending = HashSet<Int>()
    private val fgExec = Executors.newSingleThreadExecutor()
    private val bgExec = Executors.newSingleThreadExecutor()
    private val maxDim: Int

    private val dm = ctx.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
    private val router = ctx.getSystemService(Context.MEDIA_ROUTER_SERVICE) as MediaRouter
    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) { refreshTv() }
        override fun onDisplayRemoved(displayId: Int) { refreshTv() }
        override fun onDisplayChanged(displayId: Int) { }
    }
    private val routeCallback = object : MediaRouter.SimpleCallback() {
        override fun onRouteSelected(router: MediaRouter, type: Int, info: MediaRouter.RouteInfo) { refreshTv() }
        override fun onRouteUnselected(router: MediaRouter, type: Int, info: MediaRouter.RouteInfo) { refreshTv() }
        override fun onRoutePresentationDisplayChanged(router: MediaRouter, info: MediaRouter.RouteInfo) { refreshTv() }
    }

    private val cache = object : LruCache<Int, Zips.Loaded>(96 * 1024 * 1024) {
        override fun sizeOf(key: Int, value: Zips.Loaded): Int = value.bmp.allocationByteCount
    }

    init {
        val metrics = ctx.resources.displayMetrics
        maxDim = min(3000, (max(metrics.widthPixels, metrics.heightPixels) * 1.25f).toInt())

        root.setBackgroundColor(Color.BLACK)
        root.keepScreenOn = true   // layar tetap menyala selama melihat foto
        root.addView(pager, FrameLayout.LayoutParams(MATCH, MATCH))

        val barBg = Color.parseColor("#E6000000")

        top.orientation = LinearLayout.VERTICAL
        top.setBackgroundColor(barBg)
        val topRow = LinearLayout(ctx)
        topRow.orientation = LinearLayout.HORIZONTAL
        topRow.gravity = Gravity.CENTER_VERTICAL
        topRow.setPadding(ctx.dp(20), ctx.dp(8), ctx.dp(8), ctx.dp(8))
        val titles = LinearLayout(ctx)
        titles.orientation = LinearLayout.VERTICAL
        val name = UI.text(ctx, album.name, 17f, ink, serif = true)
        name.maxLines = 1
        name.ellipsize = TextUtils.TruncateAt.END
        titles.addView(name)
        titles.addView(counter, lp(WRAP, WRAP).also { it.topMargin = ctx.dp(2) })
        topRow.addView(titles, lp(0, WRAP, 1f))
        topRow.addView(UI.button(ctx, "Rotate", Kind.TEXT, fg = ink, sp = 15f) { bump(); rotate() }, lp(WRAP, ctx.dp(48)))
        topRow.addView(UI.button(ctx, "Share", Kind.TEXT, fg = ink, sp = 15f) { bump(); share() }, lp(WRAP, ctx.dp(48)))
        top.addView(topRow)
        top.addView(UI.hairline(ctx, rule))
        root.addView(top, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.TOP))

        bottom.orientation = LinearLayout.VERTICAL
        bottom.setBackgroundColor(barBg)
        bottom.addView(UI.hairline(ctx, rule))
        val botRow = LinearLayout(ctx)
        botRow.orientation = LinearLayout.HORIZONTAL
        val prev = UI.button(ctx, "Previous", Kind.TEXT, fg = ink) { go(index - 1); bump() }
        val next = UI.button(ctx, "Next", Kind.TEXT, fg = ink) { go(index + 1); bump() }
        botRow.addView(prev, lp(0, ctx.dp(60), 1f))
        botRow.addView(View(ctx).also { it.setBackgroundColor(rule) }, lp(ctx.dp(1), MATCH))
        botRow.addView(next, lp(0, ctx.dp(60), 1f))
        bottom.addView(botRow)
        root.addView(bottom, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.BOTTOM))

        top.visibility = View.GONE      // kontrol tersembunyi saat melihat foto
        bottom.visibility = View.GONE

        pager.onPage = { p -> onPage(p) }

        open()

        dm.registerDisplayListener(displayListener, main)
        router.addCallback(MediaRouter.ROUTE_TYPE_LIVE_VIDEO, routeCallback)
        refreshTv()
    }

    // ---------- tampilan ke TV (layar kedua) ----------

    private fun presentationDisplay(): Display? {
        val route = try { router.getSelectedRoute(MediaRouter.ROUTE_TYPE_LIVE_VIDEO) } catch (e: Exception) { null }
        val d = route?.presentationDisplay
        if (d != null) return d
        return dm.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION).firstOrNull()
    }

    private fun refreshTv() {
        if (released) return
        val d = if (suspended) null else presentationDisplay()
        val shown = tv
        if (d == null) {
            shown?.dismissSafely()
            tv = null
            return
        }
        if (shown != null && shown.isShowing && shown.display.displayId == d.displayId) {
            pushToTv()
            return
        }
        shown?.dismissSafely()
        val p = TvPresentation(ctx, d)
        try {
            p.show()
            tv = p
            pushToTv()
        } catch (e: Exception) {
            tv = null
        }
    }

    private fun pushToTv() {
        val c = current ?: return
        tv?.setPhoto(c.bmp, (c.exif + (rots[index] ?: 0)) % 360)
    }

    override fun onSuspend() { suspended = true; refreshTv() }
    override fun onResumeScreen() { suspended = false; refreshTv() }

    // ---------- tombol fisik ----------

    override fun onKey(code: Int): Boolean {
        val next = code == KeyEvent.KEYCODE_DPAD_DOWN || code == KeyEvent.KEYCODE_DPAD_RIGHT ||
            code == KeyEvent.KEYCODE_PAGE_DOWN || (VOLUME_KEYS_MOVE && code == KeyEvent.KEYCODE_VOLUME_DOWN)
        val prev = code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_LEFT ||
            code == KeyEvent.KEYCODE_PAGE_UP || (VOLUME_KEYS_MOVE && code == KeyEvent.KEYCODE_VOLUME_UP)
        if (next) { go(index + 1); return true }
        if (prev) { go(index - 1); return true }
        return false
    }

    // ---------- kontrol ----------

    private fun setControls(on: Boolean) {
        controlsOn = on
        val v = if (on) View.VISIBLE else View.GONE
        top.visibility = v
        bottom.visibility = if (pinned) View.GONE else v
        main.removeCallbacks(hideRun)
        if (on && AUTO_HIDE_MS > 0 && !pinned) main.postDelayed(hideRun, AUTO_HIDE_MS)
    }

    /** Dipanggil saat tombol ditekan: tunda penyembunyian otomatis. */
    private fun bump() { if (controlsOn) setControls(true) }

    private fun open() {
        names = try {
            store.index(album.id).readLines().filter { it.isNotEmpty() }
        } catch (e: Exception) { emptyList() }
        zip = try { ZipFile(store.zip(album.id)) } catch (e: Exception) { null }
        if (names.isEmpty() && zip != null) names = try { Zips.scan(store.zip(album.id)).photos } catch (e: Exception) { emptyList() }
        if (names.isEmpty() || zip == null) {
            showProblem()
            return
        }
        pager.setCount(names.size)
        pager.jumpTo(album.last.coerceIn(0, names.size - 1))
    }

    private fun showProblem() {
        pinned = true
        root.removeView(pager)
        val box = LinearLayout(ctx)
        box.orientation = LinearLayout.VERTICAL
        box.gravity = Gravity.CENTER_VERTICAL
        box.setPadding(ctx.dp(20), 0, ctx.dp(20), 0)
        box.addView(UI.text(ctx, "This album can't be opened", 22f, ink, serif = true))
        val d = UI.text(ctx, "The copy inside Memento is missing or damaged. Go back, then export it, or delete it and add the zip again.", 16f, Color.parseColor("#B5A98F"))
        d.setLineSpacing(0f, 1.2f)
        box.addView(d, lp(MATCH, WRAP).also { it.topMargin = ctx.dp(10) })
        box.addView(UI.button(ctx, "Close album", Kind.GOLD) { act.closeViewer() }, lp(WRAP, WRAP).also { it.topMargin = ctx.dp(24) })
        root.addView(box, 0, FrameLayout.LayoutParams(MATCH, MATCH))
        setControls(true)
    }

    /** Pindah instan ke foto i (tombol, keyboard). */
    private fun go(i: Int) {
        if (names.isEmpty()) return
        pager.jumpNow(i)
    }

    /** Halaman yang terlihat berganti (geser jari, scroll suara, atau tombol). */
    private fun onPage(p: Int) {
        if (names.isEmpty()) return
        index = p.coerceIn(0, names.size - 1)
        album.last = index
        store.update(album)
        counter.text = "${index + 1} / ${names.size}"
        ensurePages(index)
        current = cache.get(index)
        pushToTv()
    }

    /** Pasang foto untuk halaman sekarang dan tetangganya, lepas yang jauh. */
    private fun ensurePages(p: Int) {
        val keep = (p - 1)..(p + 1)
        for (k in attached.keys.filter { it !in keep }) {
            pager.slot(k).removeAllViews()
            attached.remove(k)
        }
        for (q in keep) {
            if (q < 0 || q >= names.size) continue
            if (!attached.containsKey(q)) {
                val v = PhotoView(ctx)
                v.contentDescription = "Photo ${q + 1} of ${names.size}"
                v.onTap = { setControls(!controlsOn) }
                pager.slot(q).addView(v, FrameLayout.LayoutParams(MATCH, MATCH))
                attached[q] = v
            }
            val c = cache.get(q)
            if (c != null) show(c, q) else request(q, q == p)
        }
    }

    private fun show(l: Zips.Loaded, i: Int) {
        attached[i]?.setPhoto(l.bmp, (l.exif + (rots[i] ?: 0)) % 360)
        if (i == index) { current = l; pushToTv() }
    }

    private fun request(i: Int, foreground: Boolean) {
        val z = zip ?: return
        if (i < 0 || i >= names.size || cache.get(i) != null || !pending.add(i)) return
        (if (foreground) fgExec else bgExec).execute {
            val stale = !foreground && abs(i - index) > 2
            val l = if (stale || released) null else try { Zips.decode(z, names[i], maxDim) } catch (t: Throwable) { null }
            main.post {
                pending.remove(i)
                if (released) return@post
                if (l != null) {
                    cache.put(i, l)
                    if (attached.containsKey(i)) show(l, i)
                }
            }
        }
    }

    private fun rotate() {
        if (names.isEmpty()) return
        val n = ((rots[index] ?: 0) + 90) % 360
        if (n == 0) rots.remove(index) else rots[index] = n
        store.saveRotations(album.id, rots)
        cache.get(index)?.let { show(it, index) }
    }

    private fun share() {
        val z = zip ?: return
        if (names.isEmpty()) return
        val name = names[index]
        Thread {
            try {
                val dir = File(ctx.cacheDir, "share")
                dir.deleteRecursively()
                dir.mkdirs()
                val safe = name.replace(Regex("[^A-Za-z0-9._-]"), "_")
                Zips.extract(z, name, File(dir, safe))
                main.post { if (!released) launchShare(safe) }
            } catch (t: Throwable) {
                main.post { Toast.makeText(ctx, "Could not share this photo", Toast.LENGTH_SHORT).show() }
            }
        }.start()
    }

    private fun launchShare(safe: String) {
        val l = safe.lowercase(Locale.ROOT)
        val mime = when { l.endsWith(".png") -> "image/png"; l.endsWith(".webp") -> "image/webp"; else -> "image/jpeg" }
        val uri = Uri.parse("content://${ShareProvider.AUTHORITY}/" + Uri.encode(safe))
        val i = Intent(Intent.ACTION_SEND)
        i.type = mime
        i.putExtra(Intent.EXTRA_STREAM, uri)
        i.clipData = ClipData.newRawUri("", uri)
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        act.skipLockOnce = true
        act.startActivity(Intent.createChooser(i, "Share photo"))
    }

    override fun onBack(): Boolean { act.closeViewer(); return true }

    override fun release() {
        released = true
        main.removeCallbacks(hideRun)
        try { dm.unregisterDisplayListener(displayListener) } catch (e: Exception) { }
        try { router.removeCallback(routeCallback) } catch (e: Exception) { }
        tv?.dismissSafely()
        tv = null
        fgExec.shutdownNow()
        bgExec.shutdownNow()
        attached.clear()
        cache.evictAll()
        try { zip?.close() } catch (e: Exception) { }
        zip = null
    }
}

/** Layar TV: foto utuh sebesar mungkin di latar hitam, tanpa kontrol apa pun. */
class TvPresentation(ctx: Context, display: Display) : Presentation(ctx, display) {
    private val fit = FitView(context)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(fit)
    }

    fun setPhoto(b: Bitmap?, rotation: Int) { fit.setImage(b, rotation) }

    fun dismissSafely() { try { dismiss() } catch (e: Exception) { } }
}

class FitView(ctx: Context) : View(ctx) {
    private var bmp: Bitmap? = null
    private var rot = 0
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)

    init { setBackgroundColor(Color.BLACK) }

    fun setImage(b: Bitmap?, rotation: Int) { bmp = b; rot = rotation; invalidate() }

    override fun onDraw(c: Canvas) {
        val b = bmp ?: return
        val cw = if (rot % 180 == 0) b.width else b.height
        val ch = if (rot % 180 == 0) b.height else b.width
        val f = min(width.toFloat() / cw, height.toFloat() / ch)
        c.save()
        c.translate(width / 2f, height / 2f)
        c.scale(f, f)
        c.rotate(rot.toFloat())
        c.translate(-b.width / 2f, -b.height / 2f)
        c.drawBitmap(b, 0f, 0f, paint)
        c.restore()
    }
}

/**
 * Satu foto utuh (contain) dengan pinch zoom dan geser saat di-zoom.
 * Geseran vertikal saat tidak di-zoom diteruskan ke PagerScroll (ScrollView) di induknya.
 */
class PhotoView(ctx: Context) : View(ctx) {
    var onTap: (() -> Unit)? = null

    private var bmp: Bitmap? = null
    private var rot = 0
    private var zoom = 1f
    private var ox = 0f
    private var oy = 0f
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val slop = ViewConfiguration.get(ctx).scaledTouchSlop

    private var sx = 0f
    private var sy = 0f
    private var lx = 0f
    private var ly = 0f
    private var t0 = 0L
    private var moved = false
    private var multi = false

    init { isClickable = true }

    private val scale = ScaleGestureDetector(ctx, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(d: ScaleGestureDetector): Boolean {
            val old = zoom
            zoom = (zoom * d.scaleFactor).coerceIn(1f, 6f)
            val fx = d.focusX - width / 2f
            val fy = d.focusY - height / 2f
            val r = zoom / old
            ox = fx - (fx - ox) * r
            oy = fy - (fy - oy) * r
            clamp()
            invalidate()
            return true
        }
    })

    fun setPhoto(b: Bitmap?, rotation: Int) {
        bmp = b
        rot = rotation
        zoom = 1f
        ox = 0f
        oy = 0f
        invalidate()
    }

    private fun cw(b: Bitmap) = if (rot % 180 == 0) b.width else b.height
    private fun ch(b: Bitmap) = if (rot % 180 == 0) b.height else b.width
    private fun fit(b: Bitmap) = min(width.toFloat() / cw(b), height.toFloat() / ch(b))

    private fun clamp() {
        val b = bmp ?: return
        val f = fit(b) * zoom
        val mx = max(0f, (cw(b) * f - width) / 2f)
        val my = max(0f, (ch(b) * f - height) / 2f)
        ox = ox.coerceIn(-mx, mx)
        oy = oy.coerceIn(-my, my)
    }

    override fun onDraw(c: Canvas) {
        val b = bmp ?: return
        val f = fit(b) * zoom
        c.save()
        c.translate(width / 2f + ox, height / 2f + oy)
        c.scale(f, f)
        c.rotate(rot.toFloat())
        c.translate(-b.width / 2f, -b.height / 2f)
        c.drawBitmap(b, 0f, 0f, paint)
        c.restore()
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) { clamp() }

    override fun performClick(): Boolean {
        super.performClick()
        onTap?.invoke()
        return true
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        scale.onTouchEvent(e)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                sx = e.x; sy = e.y; lx = e.x; ly = e.y
                t0 = e.eventTime
                moved = false
                multi = false
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                multi = true
                moved = true
                parent?.requestDisallowInterceptTouchEvent(true)
            }
            MotionEvent.ACTION_MOVE -> {
                if (e.pointerCount == 1 && !scale.isInProgress) {
                    if (abs(e.x - sx) > slop || abs(e.y - sy) > slop) moved = true
                    if (zoom > 1.001f) {
                        parent?.requestDisallowInterceptTouchEvent(true)
                        ox += e.x - lx
                        oy += e.y - ly
                        clamp()
                        invalidate()
                    }
                    lx = e.x; ly = e.y
                }
            }
            MotionEvent.ACTION_POINTER_UP -> {
                val i = if (e.actionIndex == 0) 1 else 0
                lx = e.getX(i); ly = e.getY(i)
            }
            MotionEvent.ACTION_UP -> {
                if (!multi && !moved && e.eventTime - t0 < 400) performClick()
                parent?.requestDisallowInterceptTouchEvent(false)
            }
            MotionEvent.ACTION_CANCEL -> parent?.requestDisallowInterceptTouchEvent(false)
        }
        return true
    }
}
