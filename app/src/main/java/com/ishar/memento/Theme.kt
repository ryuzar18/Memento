package com.ishar.memento

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

class Palette(
    val paper: Int, val ink: Int, val soft: Int, val rule: Int,
    val gold: Int, val goldText: Int, val onGold: Int, val danger: Int, val mount: Int
)

object Theme {
    private val light by lazy {
        Palette(
            Color.parseColor("#EDE3CE"), Color.parseColor("#2A241B"), Color.parseColor("#5A4E3A"),
            Color.parseColor("#CBBE9F"), Color.parseColor("#C9A227"), Color.parseColor("#7E5A0B"),
            Color.parseColor("#2A241B"), Color.parseColor("#8A2B1E"), Color.parseColor("#2A241B")
        )
    }
    private val dark by lazy {
        Palette(
            Color.parseColor("#1C1814"), Color.parseColor("#E8DFCC"), Color.parseColor("#B5A98F"),
            Color.parseColor("#3A3226"), Color.parseColor("#D4AF55"), Color.parseColor("#D4AF55"),
            Color.parseColor("#1C1814"), Color.parseColor("#E07B66"), Color.parseColor("#6B5A36")
        )
    }

    lateinit var p: Palette
    var night = false
    var serif: Typeface = Typeface.SERIF
    var sans: Typeface = Typeface.SANS_SERIF

    fun init(ctx: Context) {
        night = (ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        p = if (night) dark else light
        serif = fromAsset(ctx, "fonts/LibreCaslonText-Regular.ttf") ?: Typeface.SERIF
        sans = fromAsset(ctx, "fonts/HankenGrotesk-Regular.ttf") ?: Typeface.SANS_SERIF
    }

    private fun fromAsset(ctx: Context, path: String): Typeface? =
        try { Typeface.createFromAsset(ctx.assets, path) } catch (e: Exception) { null }
}

fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density + 0.5f).toInt()
fun View.dp(v: Int): Int = context.dp(v)

const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
fun lp(w: Int, h: Int, weight: Float = 0f) = LinearLayout.LayoutParams(w, h, weight)

enum class Kind { GOLD, TEXT, OUTLINE, DANGER, DANGER_TEXT, KEY }

/** Tombol dengan umpan balik tekan yang halus (satu-satunya gerak di aplikasi). */
class PressButton(ctx: Context) : Button(ctx) {
    override fun setPressed(pressed: Boolean) {
        super.setPressed(pressed)
        alpha = if (pressed) 0.55f else 1f
    }
}

object UI {
    fun text(
        ctx: Context, s: CharSequence, sp: Float, color: Int,
        serif: Boolean = false, bold: Boolean = false, tnum: Boolean = false
    ): TextView {
        val t = TextView(ctx)
        t.text = s
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
        t.setTextColor(color)
        t.typeface = Typeface.create(if (serif) Theme.serif else Theme.sans, if (bold) Typeface.BOLD else Typeface.NORMAL)
        if (tnum) t.fontFeatureSettings = "tnum"
        return t
    }

    fun button(
        ctx: Context, label: String, kind: Kind = Kind.TEXT, desc: String? = null,
        sp: Float = 16f, fg: Int? = null, bold: Boolean = true, onClick: () -> Unit
    ): Button {
        val p = Theme.p
        val b = PressButton(ctx)
        b.text = label
        b.transformationMethod = null
        b.stateListAnimator = null
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
        b.typeface = Typeface.create(Theme.sans, if (bold) Typeface.BOLD else Typeface.NORMAL)
        b.minWidth = 0
        b.minHeight = 0
        b.minimumWidth = 0
        b.minimumHeight = ctx.dp(48)
        b.setPadding(ctx.dp(16), 0, ctx.dp(16), 0)
        b.isFocusable = true
        when (kind) {
            Kind.GOLD -> { b.background = ColorDrawable(p.gold); b.setTextColor(p.onGold) }
            Kind.TEXT -> { b.background = ColorDrawable(0); b.setTextColor(p.ink) }
            Kind.KEY -> { b.background = ColorDrawable(p.paper); b.setTextColor(p.ink) }
            Kind.DANGER -> { b.background = ColorDrawable(p.danger); b.setTextColor(p.paper) }
            Kind.DANGER_TEXT -> { b.background = ColorDrawable(0); b.setTextColor(p.danger) }
            Kind.OUTLINE -> {
                val g = GradientDrawable()
                g.setColor(0)
                g.setStroke(ctx.dp(1), p.rule)
                b.background = g
                b.setTextColor(p.ink)
            }
        }
        if (fg != null) b.setTextColor(fg)
        if (desc != null) b.contentDescription = desc
        b.setOnClickListener { onClick() }
        return b
    }

    fun hairline(ctx: Context, color: Int = Theme.p.rule): View {
        val v = View(ctx)
        v.setBackgroundColor(color)
        v.layoutParams = LinearLayout.LayoutParams(MATCH, ctx.dp(1))
        return v
    }
}
