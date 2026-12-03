package com.example.pixelbot

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File
import java.io.FileOutputStream
import kotlin.math.min

fun Context.dp(v: Int) = (v * resources.displayMetrics.density).toInt()

/** Ayarlar: ızgara konumu ekranın oranı olarak tutulur (oyun yatayken). */
class Cfg(c: Context) {
    private val p = c.getSharedPreferences("cfg", Context.MODE_PRIVATE)
    var cl: Float get() = p.getFloat("cl", 0.209f); set(v) { p.edit().putFloat("cl", v).apply() }
    var ct: Float get() = p.getFloat("ct", 0.2125f); set(v) { p.edit().putFloat("ct", v).apply() }
    var cr: Float get() = p.getFloat("cr", 0.546f); set(v) { p.edit().putFloat("cr", v).apply() }
    var cb: Float get() = p.getFloat("cb", 0.958f); set(v) { p.edit().putFloat("cb", v).apply() }
    var delay: Long get() = p.getLong("delay", 60L); set(v) { p.edit().putLong("delay", v).apply() }
    var hex: Boolean get() = p.getBoolean("hex", false); set(v) { p.edit().putBoolean("hex", v).apply() }
}

object Store {
    private fun dir(c: Context) = File(c.filesDir, "imgs").apply { mkdirs() }
    fun names(c: Context): List<String> =
        dir(c).listFiles()?.filter { it.extension == "png" }?.sortedBy { it.name }?.map { it.nameWithoutExtension } ?: emptyList()

    fun save(c: Context, name: String, b: Bitmap) {
        val safe = name.replace(Regex("[^A-Za-z0-9_-]"), "_")
        FileOutputStream(File(dir(c), "$safe.png")).use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    fun load(c: Context, name: String): Bitmap? = BitmapFactory.decodeFile(File(dir(c), "$name.png").path)
    fun delete(c: Context, name: String) { File(dir(c), "$name.png").delete() }

    /** Ortadan kare kırp, n x n piksele küçült. */
    fun fit(src: Bitmap, n: Int): Bitmap {
        val s = min(src.width, src.height)
        var cur = Bitmap.createBitmap(src, (src.width - s) / 2, (src.height - s) / 2, s, s)
        while (cur.width > n * 2) cur = Bitmap.createScaledBitmap(cur, cur.width / 2, cur.height / 2, true)
        return Bitmap.createScaledBitmap(cur, n, n, true)
    }
}

object GamePalette {
    /** col/row: oyundaki hazır renk paletindeki konum. */
    class Entry(val col: Int, val row: Int, val rgb: Int)

    val entries = listOf(
        // satır 0 (0,0 gökkuşağı/özel renk, atlanır)
        Entry(1, 0, 0x000000), Entry(2, 0, 0xFFFFFF), Entry(3, 0, 0xE00A1E), Entry(4, 0, 0xFFA24A),
        Entry(5, 0, 0xFFDD0A), Entry(6, 0, 0x33FF00),
        Entry(0, 1, 0x00E676), Entry(1, 1, 0x5B9BE6), Entry(2, 1, 0xBF5FC8), Entry(3, 1, 0xFF69B4),
        Entry(4, 1, 0x5C4026), Entry(5, 1, 0xE01E28), Entry(6, 1, 0xFF7A00),
        Entry(0, 2, 0xF5D532), Entry(1, 2, 0x2ECC71), Entry(2, 2, 0x2F7FDB), Entry(3, 2, 0x8E3FAF),
        Entry(4, 2, 0x9B6A3C), Entry(5, 2, 0xF4614D), Entry(6, 2, 0xFFBE78),
        Entry(0, 3, 0xF5F27A), Entry(1, 3, 0x90EE9B), Entry(2, 3, 0x9CBFF0), Entry(3, 3, 0xDB8BDB),
        Entry(4, 3, 0xFFC0CB), Entry(5, 3, 0xC9A98A)
    )

    private fun dist(a: Int, b: Int): Int {
        val dr = ((a shr 16) and 255) - ((b shr 16) and 255)
        val dg = ((a shr 8) and 255) - ((b shr 8) and 255)
        val db = (a and 255) - (b and 255)
        return dr * dr + dg * dg + db * db
    }
    fun nearest(rgb: Int): Entry = entries.minByOrNull { dist(it.rgb, rgb) }!!
    fun nearestOf(rgb: Int, list: List<Int>): Int = list.minByOrNull { dist(it, rgb) }!!

    /** Hex modu: en sık kullanılan en fazla n rengi bul. */
    fun quantize(px: IntArray, n: Int): List<Int> {
        val counts = HashMap<Int, Int>()
        for (c in px) {
            if ((c ushr 24) < 128) continue
            val q = (c and 0xF8F8F8) or 0x040404
            counts[q] = (counts[q] ?: 0) + 1
        }
        return counts.entries.sortedByDescending { it.value }.take(n).map { it.key }
    }
}
