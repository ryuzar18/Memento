package com.ishar.memento

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout

/** Cover album dengan sudut pengait foto, seperti album kertas lama. */
class CoverView(ctx: Context) : View(ctx) {
    var bmp: Bitmap? = null
    var hollow = false

    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val fill = Paint().apply { color = Theme.p.rule; alpha = 90 }
    private val stroke = Paint().apply {
        style = Paint.Style.STROKE
        color = Theme.p.rule
        strokeWidth = ctx.dp(1).toFloat()
    }
    private val mount = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Theme.p.mount }
    private val src = Rect()
    private val dst = Rect()
    private val path = Path()

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val b = bmp
        if (b != null) {
            val s = maxOf(w / b.width, h / b.height)
            val sw = w / s
            val sh = h / s
            src.set(((b.width - sw) / 2).toInt(), ((b.height - sh) / 2).toInt(),
                ((b.width + sw) / 2).toInt(), ((b.height + sh) / 2).toInt())
            dst.set(0, 0, width, height)
            c.drawBitmap(b, src, dst, paint)
        } else if (hollow) {
            c.drawRect(0.5f, 0.5f, w - 0.5f, h - 0.5f, stroke)
        } else {
            c.drawRect(0f, 0f, w, h, fill)
        }
        val k = dp(if (hollow) 12 else 10).toFloat()
        tri(c, 0f, 0f, k, 0f, 0f, k)
        tri(c, w, 0f, w - k, 0f, w, k)
        tri(c, 0f, h, k, h, 0f, h - k)
        tri(c, w, h, w - k, h, w, h - k)
    }

    private fun tri(c: Canvas, x1: Float, y1: Float, x2: Float, y2: Float, x3: Float, y3: Float) {
        path.reset()
        path.moveTo(x1, y1)
        path.lineTo(x2, y2)
        path.lineTo(x3, y3)
        path.close()
        c.drawPath(path, mount)
    }
}

/** Bilah progres datar: jalur hairline, isi emas. */
class Bar(ctx: Context) : View(ctx) {
    var fraction = 0f
        set(v) { field = v.coerceIn(0f, 1f); invalidate() }
    private val track = Paint().apply { color = Theme.p.rule }
    private val fillP = Paint().apply { color = Theme.p.goldText }

    override fun onDraw(c: Canvas) {
        c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), track)
        c.drawRect(0f, 0f, width * fraction, height.toFloat(), fillP)
    }
}

class CheckView(ctx: Context) : View(ctx) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Theme.p.goldText
        strokeWidth = ctx.dp(2).toFloat()
    }
    private val path = Path()

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        path.reset()
        path.moveTo(w * 0.2f, h * 0.52f)
        path.lineTo(w * 0.42f, h * 0.74f)
        path.lineTo(w * 0.8f, h * 0.28f)
        c.drawPath(path, paint)
    }
}

/** Layar penuh untuk impor/ekspor yang lama. Bisa dipakai berulang untuk impor beberapa zip. */
class ProgressOverlay(ctx: Context, cancelLabel: String, onCancel: () -> Unit) : FrameLayout(ctx) {
    private val p = Theme.p
    private val heading = UI.text(ctx, "", 22f, p.ink, serif = true)
    private val noteView = UI.text(ctx, "", 16f, p.soft)
    private val bar = Bar(ctx)
    private val readout = UI.text(ctx, "", 14f, p.soft, tnum = true)
    private var total = 0L

    init {
        setBackgroundColor(p.paper)
        isClickable = true
        keepScreenOn = true
        val col = LinearLayout(ctx)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(20), 0, dp(20), dp(80))
        col.addView(heading)
        noteView.setLineSpacing(0f, 1.2f)
        col.addView(noteView, lp(MATCH, WRAP).also { it.topMargin = dp(8) })
        col.addView(bar, lp(MATCH, dp(6)).also { it.topMargin = dp(28) })
        col.addView(readout, lp(WRAP, WRAP).also { it.topMargin = dp(10) })
        val cancel = UI.button(ctx, cancelLabel, Kind.DANGER_TEXT, onClick = onCancel)
        cancel.setPadding(0, 0, dp(16), 0)
        col.addView(cancel, lp(WRAP, WRAP).also { it.topMargin = dp(20) })
        addView(col, LayoutParams(MATCH, WRAP, Gravity.CENTER_VERTICAL))
    }

    /** Mulai item baru (album berikutnya dalam antrean). */
    fun begin(title: String, note: String, total: Long) {
        this.total = total
        heading.text = title
        noteView.text = note
        bar.fraction = 0f
        readout.text = "Starting..."
    }

    fun update(done: Long) {
        if (total > 0) {
            bar.fraction = done.toFloat() / total
            readout.text = "${fmtSize(done)} of ${fmtSize(total)}"
        } else {
            readout.text = "${fmtSize(done)} copied"
        }
    }
}
