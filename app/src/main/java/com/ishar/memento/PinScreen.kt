package com.ishar.memento

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

/** Kunci PIN: tombol angka berlabel supaya bisa ditekan lewat Voice Access. */
class PinScreen(
    private val act: MainActivity,
    private val pins: PinStore,
    private var mode: Mode,
    private val done: () -> Unit
) {
    enum class Mode { UNLOCK, CREATE, CONFIRM }

    private val ctx: Context = act
    private val p = Theme.p
    private val entered = StringBuilder()
    private var firstPin = ""

    private val prompt = UI.text(ctx, "", 16f, p.soft)
    private val message = UI.text(ctx, "", 15f, p.danger)
    private val dots = LinearLayout(ctx)
    private lateinit var action: Button

    val view: View

    init {
        val root = LinearLayout(ctx)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(p.paper)
        root.isClickable = true
        root.setPadding(ctx.dp(28), ctx.dp(56), ctx.dp(28), ctx.dp(24))

        root.addView(UI.text(ctx, "Memento", 44f, p.ink, serif = true, bold = true))
        prompt.setLineSpacing(0f, 1.2f)
        root.addView(prompt, lp(MATCH, WRAP).also { it.topMargin = ctx.dp(10) })

        dots.orientation = LinearLayout.HORIZONTAL
        dots.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
        root.addView(dots, lp(WRAP, ctx.dp(16)).also { it.topMargin = ctx.dp(40) })
        root.addView(message, lp(MATCH, WRAP).also { it.topMargin = ctx.dp(16) })
        root.addView(View(ctx), lp(MATCH, 0, 1f))
        root.addView(keypad())
        view = root
        refresh()
    }

    private fun keypad(): View {
        val box = LinearLayout(ctx)
        box.orientation = LinearLayout.VERTICAL
        box.setBackgroundColor(p.rule)
        box.setPadding(0, ctx.dp(1), 0, ctx.dp(1))
        action = UI.button(ctx, "Unlock", Kind.GOLD) { onAction() }
        val rows = listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"), listOf("Erase", "0", "ACTION"))
        rows.forEachIndexed { r, row ->
            val line = LinearLayout(ctx)
            line.orientation = LinearLayout.HORIZONTAL
            row.forEachIndexed { c, l ->
                val b: View = when (l) {
                    "ACTION" -> action
                    "Erase" -> UI.button(ctx, "Erase", Kind.KEY, bold = false) { erase() }
                    else -> UI.button(ctx, l, Kind.KEY, sp = 28f, bold = false) { digit(l) }
                }
                val lpm = lp(0, ctx.dp(72), 1f)
                if (c > 0) lpm.leftMargin = ctx.dp(1)
                if (r > 0) lpm.topMargin = ctx.dp(1)
                line.addView(b, lpm)
            }
            box.addView(line, lp(MATCH, WRAP))
        }
        return box
    }

    private fun digit(d: String) {
        if (entered.length < PinStore.LENGTH) entered.append(d)
        message.text = ""
        drawDots()
    }

    private fun erase() {
        if (entered.isNotEmpty()) entered.deleteCharAt(entered.length - 1)
        message.text = ""
        drawDots()
    }

    private fun clear() { entered.setLength(0); drawDots() }

    private fun refresh() {
        prompt.text = when (mode) {
            Mode.UNLOCK -> "Enter your PIN to open your albums."
            Mode.CREATE -> "Create a ${PinStore.LENGTH}-digit PIN. You need it every time you open Memento."
            Mode.CONFIRM -> "Enter the same PIN again to confirm."
        }
        action.text = when (mode) { Mode.UNLOCK -> "Unlock"; Mode.CREATE -> "Next"; Mode.CONFIRM -> "Save PIN" }
        message.text = ""
        drawDots()
    }

    private fun drawDots() {
        dots.removeAllViews()
        dots.contentDescription = "${entered.length} of ${PinStore.LENGTH} digits entered"
        for (i in 0 until PinStore.LENGTH) {
            val v = View(ctx)
            val g = GradientDrawable()
            g.shape = GradientDrawable.OVAL
            if (i < entered.length) g.setColor(p.goldText) else { g.setColor(0); g.setStroke(ctx.dp(1), p.goldText) }
            v.background = g
            val size = if (i < entered.length) ctx.dp(14) else ctx.dp(12)
            val lpm = lp(size, size)
            if (i > 0) lpm.leftMargin = ctx.dp(16)
            lpm.gravity = android.view.Gravity.CENTER_VERTICAL
            dots.addView(v, lpm)
        }
    }

    private fun waitText(ms: Long): String {
        val s = (ms + 999) / 1000
        return if (s >= 60) "Too many wrong tries. Try again in ${(s + 59) / 60} min." else "Too many wrong tries. Try again in $s s."
    }

    private fun onAction() {
        if (entered.length < PinStore.LENGTH) { message.text = "Enter all ${PinStore.LENGTH} digits."; return }
        val pin = entered.toString()
        when (mode) {
            Mode.UNLOCK -> {
                val wait = pins.waitMs()
                if (wait > 0) { clear(); message.text = waitText(wait); return }
                if (pins.check(pin)) {
                    pins.reset()
                    done()
                } else {
                    val d = pins.recordFail()
                    clear()
                    message.text = if (d > 0) waitText(d) else "Wrong PIN. Try again."
                }
            }
            Mode.CREATE -> { firstPin = pin; mode = Mode.CONFIRM; clear(); refresh() }
            Mode.CONFIRM -> {
                if (pin == firstPin) {
                    pins.set(pin)
                    done()
                } else {
                    mode = Mode.CREATE
                    firstPin = ""
                    clear()
                    refresh()
                    message.text = "The PINs did not match. Start again."
                }
            }
        }
    }
}
