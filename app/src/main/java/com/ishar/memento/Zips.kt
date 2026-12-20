package com.ishar.memento

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.ZipFile

fun fmtSize(b: Long): String =
    if (b >= (1L shl 30)) String.format(Locale.US, "%.1f GB", b / 1073741824.0)
    else String.format(Locale.US, "%d MB", maxOf(1L, b / 1048576L))

object Zips {
    private val EXT = setOf("jpg", "jpeg", "png", "webp")

    class CancelledException : IOException("cancelled")
    class Scan(val photos: List<String>, val inFolders: Int)
    class Loaded(val bmp: Bitmap, val exif: Int)

    fun isPhotoName(n: String) = n.substringAfterLast('.', "").lowercase(Locale.ROOT) in EXT

    /** Foto di tingkat atas saja. Isi subfolder diabaikan tetapi dihitung. */
    fun scan(file: File): Scan {
        val photos = ArrayList<String>()
        var folders = 0
        ZipFile(file).use { z ->
            val en = z.entries()
            while (en.hasMoreElements()) {
                val e = en.nextElement()
                if (e.isDirectory) continue
                val n = e.name
                if (!isPhotoName(n)) continue
                if (n.contains('/') || n.contains('\\')) { folders++; continue }
                if (n.startsWith(".")) continue
                photos.add(n)
            }
        }
        photos.sortWith { a, b -> naturalCompare(a, b) }
        return Scan(photos, folders)
    }

    /** Urut natural: foto 2 sebelum foto 10, huruf besar/kecil sama. */
    fun naturalCompare(a: String, b: String): Int {
        var i = 0
        var j = 0
        while (i < a.length && j < b.length) {
            val ca = a[i]
            val cb = b[j]
            if (ca.isDigit() && cb.isDigit()) {
                var i2 = i
                while (i2 < a.length && a[i2].isDigit()) i2++
                var j2 = j
                while (j2 < b.length && b[j2].isDigit()) j2++
                val na = a.substring(i, i2).trimStart('0')
                val nb = b.substring(j, j2).trimStart('0')
                if (na.length != nb.length) return na.length - nb.length
                val c = na.compareTo(nb)
                if (c != 0) return c
                i = i2
                j = j2
            } else {
                val c = ca.lowercaseChar().compareTo(cb.lowercaseChar())
                if (c != 0) return c
                i++
                j++
            }
        }
        val rest = (a.length - i) - (b.length - j)
        return if (rest != 0) rest else a.compareTo(b)
    }

    fun copy(input: InputStream, out: OutputStream, cancel: AtomicBoolean, onProgress: (Long) -> Unit) {
        val buf = ByteArray(256 * 1024)
        var done = 0L
        var reported = 0L
        while (true) {
            if (cancel.get()) throw CancelledException()
            val n = input.read(buf)
            if (n < 0) break
            out.write(buf, 0, n)
            done += n
            if (done - reported >= 1_000_000L) { onProgress(done); reported = done }
        }
        out.flush()
        onProgress(done)
    }

    fun queryName(ctx: Context, uri: Uri): Pair<String, Long> {
        var name = "Album.zip"
        var size = -1L
        ctx.contentResolver.query(uri, null, null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val ni = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val si = c.getColumnIndex(OpenableColumns.SIZE)
                if (ni >= 0) name = c.getString(ni) ?: name
                if (si >= 0 && !c.isNull(si)) size = c.getLong(si)
            }
        }
        return name to size
    }

    /** Dekode foto dari zip, diperkecil seperlunya agar viewer tetap lancar. */
    fun decode(z: ZipFile, name: String, maxDim: Int): Loaded? {
        val e = z.getEntry(name) ?: return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        z.getInputStream(e).use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var s = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (s * 2) >= maxDim) s *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = s }
        val bmp = z.getInputStream(e).use { BitmapFactory.decodeStream(it, null, opts) } ?: return null
        return Loaded(bmp, exifDegrees(z, name))
    }

    private fun exifDegrees(z: ZipFile, name: String): Int {
        val l = name.lowercase(Locale.ROOT)
        if (!l.endsWith(".jpg") && !l.endsWith(".jpeg")) return 0
        return try {
            z.getInputStream(z.getEntry(name)).use {
                when (ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1)) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270
                    else -> 0
                }
            }
        } catch (t: Throwable) { 0 }
    }

    /** Cover kecil dari foto pertama (atau berikutnya jika rusak). */
    fun makeCover(z: ZipFile, names: List<String>, out: File): Boolean {
        for (n in names.take(5)) {
            val l = try { decode(z, n, 300) } catch (t: Throwable) { null } ?: continue
            var b = l.bmp
            if (l.exif != 0) {
                val m = Matrix()
                m.postRotate(l.exif.toFloat())
                b = Bitmap.createBitmap(b, 0, 0, b.width, b.height, m, true)
            }
            FileOutputStream(out).use { b.compress(Bitmap.CompressFormat.JPEG, 85, it) }
            return true
        }
        return false
    }

    fun extract(z: ZipFile, name: String, dest: File) {
        val e = z.getEntry(name) ?: throw IOException("Photo not found")
        z.getInputStream(e).use { i -> FileOutputStream(dest).use { o -> i.copyTo(o) } }
    }
}
