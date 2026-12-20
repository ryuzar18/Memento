package com.ishar.memento

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.DocumentsContract
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.ZipException
import java.util.zip.ZipFile

/** Beranda: daftar datar album dengan hairline, tombol Sort dan Add album. */
class AlbumsScreen(private val act: MainActivity) : Screen {
    companion object {
        const val REQ_IMPORT = 11
        const val REQ_EXPORT = 12
    }

    private val ctx: Context = act
    private val p = Theme.p
    private val store = act.store
    private val main = Handler(Looper.getMainLooper())
    private val pool = Executors.newFixedThreadPool(2)
    private val dateFmt = SimpleDateFormat("d MMM yyyy", Locale.ENGLISH)

    private val root = FrameLayout(ctx)
    private val list = LinearLayout(ctx)
    private val summary = UI.text(ctx, "", 14f, p.soft, tnum = true)
    private val toolbar = LinearLayout(ctx)
    private lateinit var sortBtn: Button
    private var sheetView: View? = null
    private var overlay: View? = null
    private var pendingExport: Album? = null

    override val view: View get() = root
    override val bars: Int get() = p.paper
    override val darkIcons: Boolean get() = !Theme.night

    override fun onBack(): Boolean {
        if (overlay != null) return true
        if (sheetView != null) { dismissSheet(); return true }
        return false
    }

    init {
        val col = LinearLayout(ctx)
        col.orientation = LinearLayout.VERTICAL
        col.setBackgroundColor(p.paper)

        val head = LinearLayout(ctx)
        head.orientation = LinearLayout.VERTICAL
        head.setPadding(ctx.dp(20), ctx.dp(20), ctx.dp(20), 0)
        head.addView(UI.text(ctx, "Albums", 34f, p.ink, serif = true, bold = true))
        head.addView(summary, lp(WRAP, WRAP).also { it.topMargin = ctx.dp(6) })

        toolbar.orientation = LinearLayout.HORIZONTAL
        toolbar.gravity = Gravity.CENTER_VERTICAL
        sortBtn = UI.button(ctx, "Sort: Date", Kind.TEXT, desc = "Sort") { showSort() }
        sortBtn.setPadding(0, 0, ctx.dp(16), 0)
        toolbar.addView(sortBtn, lp(WRAP, ctx.dp(44)))
        toolbar.addView(View(ctx), lp(0, 1, 1f))
        toolbar.addView(UI.button(ctx, "Add album", Kind.GOLD) { addAlbum() }, lp(WRAP, ctx.dp(44)))
        head.addView(toolbar, lp(MATCH, WRAP).also { it.topMargin = ctx.dp(18); it.bottomMargin = ctx.dp(14) })
        col.addView(head)

        list.orientation = LinearLayout.VERTICAL
        val scroll = ScrollView(ctx)
        scroll.isFillViewport = true
        scroll.isVerticalScrollBarEnabled = false
        scroll.addView(list, FrameLayout.LayoutParams(MATCH, WRAP))
        col.addView(scroll, lp(MATCH, 0, 1f))
        root.addView(col, FrameLayout.LayoutParams(MATCH, MATCH))
        refresh()
    }

    override fun release() { }

    fun refresh() {
        val all = store.sorted(store.load())
        list.removeAllViews()
        if (all.isEmpty()) {
            toolbar.visibility = View.GONE
            summary.text = "Nothing here yet"
            list.addView(emptyView(), lp(MATCH, MATCH))
        } else {
            toolbar.visibility = View.VISIBLE
            val total = all.sumOf { it.size }
            summary.text = "${all.size} ${if (all.size == 1) "album" else "albums"}, ${fmtSize(total)} in this app"
            for (a in all) list.addView(row(a))
            list.addView(UI.hairline(ctx))
        }
        sortBtn.text = "Sort: " + when (store.sort) { "name" -> "Name"; "size" -> "Size"; else -> "Date" }
    }

    private fun emptyView(): View {
        val v = LinearLayout(ctx)
        v.orientation = LinearLayout.VERTICAL
        v.gravity = Gravity.CENTER_VERTICAL
        v.setPadding(ctx.dp(20), 0, ctx.dp(20), ctx.dp(80))
        val frame = CoverView(ctx)
        frame.hollow = true
        v.addView(frame, lp(ctx.dp(112), ctx.dp(148)).also { it.bottomMargin = ctx.dp(32) })
        v.addView(UI.text(ctx, "No albums yet", 26f, p.ink, serif = true))
        val t = UI.text(ctx, "Pick one or more zips of photos. Memento copies them into the app, and your original zip stays where it is.", 16f, p.soft)
        t.setLineSpacing(0f, 1.2f)
        v.addView(t, lp(ctx.dp(320), WRAP).also { it.topMargin = ctx.dp(10) })
        v.addView(UI.button(ctx, "Add album", Kind.GOLD) { addAlbum() }, lp(WRAP, WRAP).also { it.topMargin = ctx.dp(24) })
        return v
    }

    private fun row(a: Album): View {
        val box = LinearLayout(ctx)
        box.orientation = LinearLayout.VERTICAL
        box.isClickable = true
        box.contentDescription = "Open ${a.name}"
        box.setOnClickListener { act.openViewer(a) }
        box.addView(UI.hairline(ctx))

        val top = LinearLayout(ctx)
        top.orientation = LinearLayout.HORIZONTAL
        top.setPadding(ctx.dp(20), ctx.dp(14), ctx.dp(20), 0)
        val cover = CoverView(ctx)
        cover.tag = a.id
        top.addView(cover, lp(ctx.dp(56), ctx.dp(76)))
        pool.execute {
            val b = BitmapFactory.decodeFile(store.cover(a.id).path)
            main.post { if (cover.tag == a.id) { cover.bmp = b; cover.invalidate() } }
        }
        val texts = LinearLayout(ctx)
        texts.orientation = LinearLayout.VERTICAL
        texts.addView(UI.text(ctx, a.name, 19f, p.ink, serif = true))
        texts.addView(UI.text(ctx, "${a.count} ${if (a.count == 1) "photo" else "photos"}, ${fmtSize(a.size)}", 14f, p.soft, tnum = true),
            lp(WRAP, WRAP).also { it.topMargin = ctx.dp(3) })
        texts.addView(UI.text(ctx, "Added ${dateFmt.format(a.added)}", 14f, p.soft, tnum = true),
            lp(WRAP, WRAP).also { it.topMargin = ctx.dp(2) })
        top.addView(texts, lp(0, WRAP, 1f).also { it.leftMargin = ctx.dp(16) })
        box.addView(top)

        val acts = LinearLayout(ctx)
        acts.orientation = LinearLayout.HORIZONTAL
        acts.setPadding(ctx.dp(20 + 56 + 16 - 12), 0, ctx.dp(8), ctx.dp(6))
        val small = 14f
        acts.addView(UI.button(ctx, "Export", Kind.TEXT, "Export ${a.name}", small) { startExport(a) }, lp(WRAP, ctx.dp(44)))
        acts.addView(UI.button(ctx, "Rename", Kind.TEXT, "Rename ${a.name}", small) { showRename(a) }, lp(WRAP, ctx.dp(44)))
        acts.addView(UI.button(ctx, "Delete", Kind.DANGER_TEXT, "Delete ${a.name}", small) { showDelete(a) }, lp(WRAP, ctx.dp(44)))
        for (i in 0 until acts.childCount) acts.getChildAt(i).setPadding(ctx.dp(12), 0, ctx.dp(12), 0)
        box.addView(acts)
        return box
    }

    // ---------- sheets ----------

    private fun sheet(cancelable: Boolean = true, build: (LinearLayout) -> Unit) {
        dismissSheet()
        val scrim = FrameLayout(ctx)
        scrim.setBackgroundColor(0x99000000.toInt())
        scrim.isClickable = true
        if (cancelable) scrim.setOnClickListener { dismissSheet() }
        val wrap = LinearLayout(ctx)
        wrap.orientation = LinearLayout.VERTICAL
        wrap.setBackgroundColor(p.paper)
        wrap.isClickable = true
        wrap.addView(UI.hairline(ctx))
        val panel = LinearLayout(ctx)
        panel.orientation = LinearLayout.VERTICAL
        panel.setPadding(ctx.dp(20), ctx.dp(24), ctx.dp(20), ctx.dp(24))
        build(panel)
        wrap.addView(panel)
        scrim.addView(wrap, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.BOTTOM))
        root.addView(scrim, FrameLayout.LayoutParams(MATCH, MATCH))
        sheetView = scrim
    }

    private fun dismissSheet() {
        sheetView?.let {
            hideKeyboard(it)
            root.removeView(it)
        }
        sheetView = null
    }

    private fun hideKeyboard(v: View) {
        (ctx.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(v.windowToken, 0)
    }

    private fun title(t: String): TextView = UI.text(ctx, t, 24f, p.ink, serif = true)

    private fun body(t: String): TextView {
        val v = UI.text(ctx, t, 16f, p.soft)
        v.setLineSpacing(0f, 1.2f)
        return v
    }

    private fun buttons(vararg b: Button): LinearLayout {
        val r = LinearLayout(ctx)
        r.orientation = LinearLayout.HORIZONTAL
        b.forEachIndexed { i, x -> r.addView(x, lp(0, WRAP, 1f).also { if (i > 0) it.leftMargin = ctx.dp(12) }) }
        return r
    }

    private fun message(heading: String, text: String, vararg extra: Button) {
        sheet {
            it.addView(title(heading))
            it.addView(body(text), lp(MATCH, WRAP).also { l -> l.topMargin = ctx.dp(10) })
            val close = UI.button(ctx, "Close", Kind.OUTLINE) { dismissSheet() }
            it.addView(buttons(*extra, close), lp(MATCH, WRAP).also { l -> l.topMargin = ctx.dp(24) })
        }
    }

    private fun showSort() {
        sheet {
            it.addView(title("Sort albums"))
            val opts = listOf("date" to "Sort by date, newest first", "name" to "Sort by name", "size" to "Sort by size")
            for ((key, label) in opts) {
                val r = LinearLayout(ctx)
                r.orientation = LinearLayout.HORIZONTAL
                r.gravity = Gravity.CENTER_VERTICAL
                r.isClickable = true
                r.contentDescription = label
                r.setOnClickListener { store.sort = key; dismissSheet(); refresh() }
                if (key == store.sort) r.addView(CheckView(ctx), lp(ctx.dp(20), ctx.dp(20)))
                else r.addView(View(ctx), lp(ctx.dp(20), ctx.dp(20)))
                r.addView(UI.text(ctx, label, 17f, p.ink), lp(WRAP, WRAP).also { l -> l.leftMargin = ctx.dp(12) })
                it.addView(UI.hairline(ctx), lp(MATCH, ctx.dp(1)).also { l -> l.topMargin = if (key == "date") ctx.dp(12) else 0 })
                it.addView(r, lp(MATCH, ctx.dp(56)))
            }
            it.addView(UI.hairline(ctx))
        }
    }

    private fun showDelete(a: Album) {
        sheet {
            it.addView(title("Delete ${a.name}?"))
            it.addView(body("This removes the copy inside Memento. Your original zip is not touched."), lp(MATCH, WRAP).also { l -> l.topMargin = ctx.dp(10) })
            val cancel = UI.button(ctx, "Cancel", Kind.OUTLINE) { dismissSheet() }
            val del = UI.button(ctx, "Delete album", Kind.DANGER) {
                dismissSheet()
                store.delete(a.id)
                refresh()
            }
            it.addView(buttons(cancel, del), lp(MATCH, WRAP).also { l -> l.topMargin = ctx.dp(24) })
        }
    }

    private fun showRename(a: Album) {
        sheet {
            it.addView(title("Rename album"))
            val input = EditText(ctx)
            input.setText(a.name)
            input.setSelection(input.text.length)
            input.setSingleLine()
            input.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            input.imeOptions = EditorInfo.IME_ACTION_DONE
            input.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 18f)
            input.setTextColor(p.ink)
            input.typeface = Theme.sans
            input.setBackgroundColor(0)
            input.setPadding(0, ctx.dp(12), 0, ctx.dp(12))
            input.contentDescription = "Album name"
            it.addView(input, lp(MATCH, WRAP).also { l -> l.topMargin = ctx.dp(8) })
            it.addView(UI.hairline(ctx, p.goldText))
            fun save() {
                val n = input.text.toString().trim()
                if (n.isEmpty()) return
                a.name = n
                store.update(a)
                dismissSheet()
                refresh()
            }
            input.setOnEditorActionListener { _, id, _ -> if (id == EditorInfo.IME_ACTION_DONE) { save(); true } else false }
            val cancel = UI.button(ctx, "Cancel", Kind.OUTLINE) { dismissSheet() }
            val ok = UI.button(ctx, "Save name", Kind.GOLD) { save() }
            it.addView(buttons(cancel, ok), lp(MATCH, WRAP).also { l -> l.topMargin = ctx.dp(24) })
            input.requestFocus()
            input.postDelayed({
                (ctx.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).showSoftInput(input, 0)
            }, 150)
        }
    }

    // ---------- progress overlay ----------

    private fun showProgress(o: View) { hideProgress(); overlay = o; root.addView(o, FrameLayout.LayoutParams(MATCH, MATCH)) }

    private fun hideProgress() { overlay?.let { root.removeView(it) }; overlay = null }

    // ---------- import (bisa banyak zip sekaligus) ----------

    private sealed class Outcome {
        class Added(val album: Album, val skipped: Int) : Outcome()
        class Failed(val fileName: String, val title: String, val text: String, val reason: String) : Outcome()
        object Stopped : Outcome()
    }

    private fun addAlbum() {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT)
        i.addCategory(Intent.CATEGORY_OPENABLE)
        i.type = "*/*"
        i.putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("application/zip", "application/x-zip-compressed", "application/x-zip", "application/octet-stream"))
        i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
        act.skipLockOnce = true
        act.startActivityForResult(i, REQ_IMPORT)
    }

    fun onResult(req: Int, res: Int, data: Intent?) {
        if (res != Activity.RESULT_OK || data == null) { if (req == REQ_EXPORT) pendingExport = null; return }
        if (req == REQ_IMPORT) {
            val uris = ArrayList<Uri>()
            val clip = data.clipData
            if (clip != null) { for (k in 0 until clip.itemCount) uris.add(clip.getItemAt(k).uri) }
            else data.data?.let { uris.add(it) }
            if (uris.isNotEmpty()) startImport(uris)
        }
        if (req == REQ_EXPORT) {
            val uri = data.data
            val a = pendingExport
            if (uri != null && a != null) doExport(a, uri)
        }
    }

    private fun startImport(uris: List<Uri>) {
        val cancel = AtomicBoolean(false)
        val ov = ProgressOverlay(ctx, "Cancel import") { cancel.set(true) }
        showProgress(ov)
        Thread {
            var added = 0
            var skippedTotal = 0
            var stopped = false
            val failures = ArrayList<Outcome.Failed>()
            for ((n, uri) in uris.withIndex()) {
                if (cancel.get()) { stopped = true; break }
                val (fileName, total) = Zips.queryName(ctx, uri)
                val title = fileName.replace(Regex("(?i)\\.zip$"), "").ifBlank { "Album" }
                val note = if (uris.size > 1) "Album ${n + 1} of ${uris.size}. Copying into Memento."
                else "Copying into Memento. This can take a few minutes for a large zip."
                main.post { ov.begin(title, note, total) }
                when (val r = importOne(uri, fileName, title, cancel, ov)) {
                    is Outcome.Added -> { added++; skippedTotal += r.skipped }
                    is Outcome.Failed -> failures.add(r)
                    Outcome.Stopped -> stopped = true
                }
                if (stopped) break
            }
            val ok = added
            val sk = skippedTotal
            val wasStopped = stopped
            val fails = failures.toList()
            val count = uris.size
            main.post {
                hideProgress()
                refresh()
                if (wasStopped) {
                    if (ok > 0) Toast.makeText(ctx, "Import stopped. $ok added", Toast.LENGTH_SHORT).show()
                    return@post
                }
                if (count == 1 && fails.size == 1) {
                    val f = fails[0]
                    message(f.title, f.text, UI.button(ctx, "Choose another zip", Kind.GOLD) { dismissSheet(); addAlbum() })
                    return@post
                }
                if (fails.isEmpty() && sk == 0) {
                    if (ok > 1) Toast.makeText(ctx, "$ok albums added", Toast.LENGTH_SHORT).show()
                    return@post
                }
                val head = if (count == 1) "Album added" else "$ok of $count albums added"
                val sb = StringBuilder()
                if (sk > 0) sb.append("$sk photos inside folders were skipped, because Memento only reads photos at the top level of a zip.")
                for (f in fails) {
                    if (sb.isNotEmpty()) sb.append("\n\n")
                    sb.append("${f.fileName}: ${f.reason}.")
                }
                message(head, sb.toString())
            }
        }.start()
    }

    /** Salin satu zip, pindai, buat cover. Jalan di thread latar. */
    private fun importOne(uri: Uri, fileName: String, title: String, cancel: AtomicBoolean, ov: ProgressOverlay): Outcome {
        val id = UUID.randomUUID().toString()
        val dir = store.dir(id)
        dir.mkdirs()
        try {
            val target = store.zip(id)
            val input = ctx.contentResolver.openInputStream(uri) ?: throw IOException("Memento cannot read that file.")
            input.use { i -> FileOutputStream(target).use { o -> Zips.copy(i, o, cancel) { d -> main.post { ov.update(d) } } } }
            val scan = Zips.scan(target)
            if (scan.photos.isEmpty()) {
                dir.deleteRecursively()
                return if (scan.inFolders > 0) Outcome.Failed(
                    fileName, "$fileName has no photos at the top level",
                    "Memento reads JPG, PNG and WebP files placed directly in the zip. ${scan.inFolders} photos inside folders were skipped.\n\nMove the photos out of their folders, then add the zip again.",
                    "no photos at the top level"
                ) else Outcome.Failed(
                    fileName, "$fileName has no photos Memento can read",
                    "Memento reads JPG, PNG and WebP files placed directly in the zip.",
                    "no readable photos"
                )
            }
            store.index(id).writeText(scan.photos.joinToString("\n"))
            ZipFile(target).use { Zips.makeCover(it, scan.photos, store.cover(id)) }
            val album = Album(id, title, System.currentTimeMillis(), target.length(), scan.photos.size, 0)
            store.add(album)
            return Outcome.Added(album, scan.inFolders)
        } catch (e: Zips.CancelledException) {
            dir.deleteRecursively()
            return Outcome.Stopped
        } catch (e: ZipException) {
            dir.deleteRecursively()
            return Outcome.Failed(fileName, "$fileName is not a valid zip", "Choose a .zip file that contains your photos.", "not a valid zip")
        } catch (e: Exception) {
            dir.deleteRecursively()
            val m = e.message ?: ""
            val text = if (m.contains("ENOSPC") || m.contains("No space", true)) "There is not enough free storage on this phone for this album. Free up space, then try again."
            else if (m.isNotBlank()) m else "Something went wrong while copying the file."
            return Outcome.Failed(fileName, "Import failed", text, if (text.length < 60) text.trimEnd('.') else "import failed")
        }
    }

    // ---------- export ----------

    private fun startExport(a: Album) {
        pendingExport = a
        val safe = a.name.replace(Regex("[\\\\/:*?\"<>|]"), "_")
        val i = Intent(Intent.ACTION_CREATE_DOCUMENT)
        i.addCategory(Intent.CATEGORY_OPENABLE)
        i.type = "application/zip"
        i.putExtra(Intent.EXTRA_TITLE, "$safe.zip")
        act.skipLockOnce = true
        act.startActivityForResult(i, REQ_EXPORT)
    }

    private fun doExport(a: Album, uri: Uri) {
        pendingExport = null
        val src = store.zip(a.id)
        val cancel = AtomicBoolean(false)
        val ov = ProgressOverlay(ctx, "Cancel export") { cancel.set(true) }
        ov.begin(a.name, "Exporting the whole album as one zip.", src.length())
        showProgress(ov)
        Thread {
            var err: String? = null
            var cancelled = false
            try {
                val out = ctx.contentResolver.openOutputStream(uri) ?: throw IOException("Memento cannot write to that place.")
                FileInputStream(src).use { i -> out.use { o -> Zips.copy(i, o, cancel) { d -> main.post { ov.update(d) } } } }
            } catch (e: Zips.CancelledException) {
                cancelled = true
                try { DocumentsContract.deleteDocument(ctx.contentResolver, uri) } catch (t: Throwable) { }
            } catch (e: Exception) {
                err = e.message ?: "Something went wrong while exporting."
            }
            val failure = err
            val wasCancelled = cancelled
            main.post {
                hideProgress()
                if (failure != null) message("Export failed", failure)
                else if (!wasCancelled) Toast.makeText(ctx, "Album exported", Toast.LENGTH_SHORT).show()
            }
        }.start()
    }
}
