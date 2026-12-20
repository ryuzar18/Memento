package com.ishar.memento

import android.content.Context
import android.view.InputDevice
import android.view.MotionEvent
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView

/**
 * Daftar vertikal satu foto per halaman, dibuat dari ScrollView standar Android.
 * Karena memakai ScrollView asli, geseran jari DAN perintah suara "scroll down/up"
 * (Voice Access) berjalan lewat kode framework dan selalu berhenti tepat di satu foto.
 */
class PagerScroll(ctx: Context) : ScrollView(ctx) {
    /** Dipanggil setiap halaman yang terlihat berganti. */
    var onPage: ((Int) -> Unit)? = null

    private val col = LinearLayout(ctx)
    private var pageH = 0
    private var count = 0
    private var page = -1
    private var pendingJump = -1
    private var downPage = 0
    private var flung = false
    private var lastWheel = 0L

    init {
        isVerticalScrollBarEnabled = false
        overScrollMode = OVER_SCROLL_NEVER
        col.orientation = LinearLayout.VERTICAL
        addView(col, FrameLayout.LayoutParams(MATCH, WRAP))
    }

    fun slot(i: Int): FrameLayout = col.getChildAt(i) as FrameLayout

    fun setCount(n: Int) {
        count = n
        col.removeAllViews()
        for (i in 0 until n) col.addView(FrameLayout(context), LinearLayout.LayoutParams(MATCH, pageH))
    }

    /** Lompat ke halaman p setelah layout selesai. */
    fun jumpTo(p: Int) {
        pendingJump = p
        requestLayout()
    }

    /** Pindah instan (tanpa animasi) ke halaman p. */
    fun jumpNow(p: Int) {
        if (count == 0 || pageH <= 0) return
        scrollTo(0, p.coerceIn(0, count - 1) * pageH)
    }

    fun smoothTo(p: Int) {
        if (count == 0 || pageH <= 0) return
        smoothScrollTo(0, p.coerceIn(0, count - 1) * pageH)
    }

    fun currentPage(): Int = maxOf(page, 0)

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        super.onSizeChanged(w, h, ow, oh)
        if (h == pageH) return
        pageH = h
        for (i in 0 until col.childCount) col.getChildAt(i).layoutParams.height = h
        col.requestLayout()
        if (page >= 0) pendingJump = page
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        super.onLayout(changed, l, t, r, b)
        val p = pendingJump
        if (p >= 0 && pageH > 0 && count > 0 && col.height >= count * pageH) {
            pendingJump = -1
            val target = p.coerceIn(0, count - 1)
            scrollTo(0, target * pageH)
            if (page != target) { page = target; onPage?.invoke(target) }
        }
    }

    override fun onScrollChanged(l: Int, t: Int, ol: Int, ot: Int) {
        super.onScrollChanged(l, t, ol, ot)
        if (pageH <= 0 || count == 0 || pendingJump >= 0) return
        val p = ((t + pageH / 2) / pageH).coerceIn(0, count - 1)
        if (p != page) { page = p; onPage?.invoke(p) }
    }

    /** Flick selalu berhenti di foto berikut/sebelumnya, tidak melompat jauh. */
    override fun fling(velocityY: Int) {
        flung = true
        val dir = if (velocityY > 0) 1 else -1
        smoothTo(downPage + dir)
    }

    override fun dispatchTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_DOWN) { downPage = maxOf(page, 0); flung = false }
        val r = super.dispatchTouchEvent(e)
        if (e.actionMasked == MotionEvent.ACTION_UP || e.actionMasked == MotionEvent.ACTION_CANCEL) {
            post { if (!flung) snapFrom(downPage) }
        }
        return r
    }

    private fun snapFrom(base: Int) {
        if (pageH <= 0) return
        val d = scrollY - base * pageH
        val target = when {
            d > pageH * 0.2f -> base + 1
            d < -pageH * 0.2f -> base - 1
            else -> base
        }
        smoothTo(target)
    }

    /** Roda mouse/trackpad: satu putaran = satu foto. */
    override fun onGenericMotionEvent(e: MotionEvent): Boolean {
        if (e.isFromSource(InputDevice.SOURCE_CLASS_POINTER) && e.actionMasked == MotionEvent.ACTION_SCROLL) {
            val v = e.getAxisValue(MotionEvent.AXIS_VSCROLL)
            if (v != 0f && e.eventTime - lastWheel > 200) {
                lastWheel = e.eventTime
                smoothTo(currentPage() + if (v < 0) 1 else -1)
            }
            return true
        }
        return super.onGenericMotionEvent(e)
    }
}
