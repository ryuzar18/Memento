package com.ishar.memento

import android.content.Context
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

data class Album(
    val id: String,
    var name: String,
    val added: Long,
    val size: Long,
    val count: Int,
    var last: Int
)

/** Daftar album, urutan, posisi terakhir dan putaran per foto. Tanpa Room: cukup SharedPreferences. */
class AlbumStore(ctx: Context) {
    private val sp = ctx.getSharedPreferences("memento", Context.MODE_PRIVATE)
    val root = File(ctx.filesDir, "albums").also { it.mkdirs() }

    fun dir(id: String) = File(root, id)
    fun zip(id: String) = File(dir(id), "album.zip")
    fun cover(id: String) = File(dir(id), "cover.jpg")
    fun index(id: String) = File(dir(id), "index.txt")

    @Synchronized
    fun load(): MutableList<Album> {
        val out = mutableListOf<Album>()
        val arr = try { JSONArray(sp.getString("albums", "[]")) } catch (e: Exception) { JSONArray() }
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            out.add(
                Album(
                    o.getString("id"), o.getString("name"), o.getLong("added"),
                    o.getLong("size"), o.getInt("count"), o.optInt("last", 0)
                )
            )
        }
        return out
    }

    @Synchronized
    fun save(list: List<Album>) {
        val arr = JSONArray()
        for (a in list) {
            arr.put(
                JSONObject().put("id", a.id).put("name", a.name).put("added", a.added)
                    .put("size", a.size).put("count", a.count).put("last", a.last)
            )
        }
        sp.edit().putString("albums", arr.toString()).apply()
    }

    fun add(a: Album) { val l = load(); l.add(a); save(l) }

    fun update(a: Album) {
        val l = load()
        val i = l.indexOfFirst { it.id == a.id }
        if (i >= 0) { l[i] = a; save(l) }
    }

    fun delete(id: String) {
        dir(id).deleteRecursively()
        save(load().filter { it.id != id })
        sp.edit().remove("rot_$id").apply()
    }

    /** "date" (terbaru dulu), "name", atau "size" (terbesar dulu). */
    var sort: String
        get() = sp.getString("sort", "date") ?: "date"
        set(v) { sp.edit().putString("sort", v).apply() }

    fun sorted(list: List<Album>): List<Album> = when (sort) {
        "name" -> list.sortedWith { a, b -> Zips.naturalCompare(a.name, b.name) }
        "size" -> list.sortedByDescending { it.size }
        else -> list.sortedByDescending { it.added }
    }

    fun rotations(id: String): MutableMap<Int, Int> {
        val out = mutableMapOf<Int, Int>()
        try {
            val o = JSONObject(sp.getString("rot_$id", "{}"))
            for (k in o.keys()) out[k.toInt()] = o.getInt(k)
        } catch (e: Exception) { }
        return out
    }

    fun saveRotations(id: String, map: Map<Int, Int>) {
        val o = JSONObject()
        for ((k, v) in map) if (v % 360 != 0) o.put(k.toString(), v)
        sp.edit().putString("rot_$id", o.toString()).apply()
    }
}

/** PIN disimpan sebagai hash PBKDF2 bergaram, bukan teks biasa. */
class PinStore(ctx: Context) {
    companion object { const val LENGTH = 4 }

    private val sp = ctx.getSharedPreferences("memento_pin", Context.MODE_PRIVATE)

    fun isSet() = sp.contains("hash")

    fun set(pin: String) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        sp.edit().putString("salt", b64(salt)).putString("hash", b64(hash(pin, salt)))
            .putInt("fails", 0).putLong("until", 0L).apply()
    }

    fun check(pin: String): Boolean {
        val salt = Base64.decode(sp.getString("salt", "") ?: "", Base64.NO_WRAP)
        val want = Base64.decode(sp.getString("hash", "") ?: "", Base64.NO_WRAP)
        return MessageDigest.isEqual(want, hash(pin, salt))
    }

    fun waitMs(): Long = maxOf(0L, sp.getLong("until", 0L) - System.currentTimeMillis())

    fun reset() { sp.edit().putInt("fails", 0).putLong("until", 0L).apply() }

    /** Dipanggil saat PIN salah. Mengembalikan lama tunggu (ms), 0 jika belum terkunci. */
    fun recordFail(): Long {
        val fails = sp.getInt("fails", 0) + 1
        var delay = 0L
        if (fails >= 5) delay = minOf(30_000L shl minOf(fails - 5, 4), 600_000L)
        sp.edit().putInt("fails", fails)
            .putLong("until", if (delay > 0) System.currentTimeMillis() + delay else 0L).apply()
        return delay
    }

    private fun hash(pin: String, salt: ByteArray): ByteArray =
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            .generateSecret(PBEKeySpec(pin.toCharArray(), salt, 100_000, 256)).encoded

    private fun b64(b: ByteArray) = Base64.encodeToString(b, Base64.NO_WRAP)
}
