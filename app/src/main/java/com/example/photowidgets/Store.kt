package com.example.photowidgets

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

object Store {
    private const val MAX_SIDE = 1080

    private fun p(c: Context) = c.getSharedPreferences("widgets", Context.MODE_PRIVATE)

    fun dir(c: Context) = File(c.filesDir, "photos").apply { mkdirs() }

    fun photos(c: Context, id: Int): List<String> =
        (p(c).getString("photos_$id", "") ?: "").split("|")
            .filter { it.isNotBlank() && File(dir(c), it).exists() }

    fun caption(c: Context, id: Int) = p(c).getString("caption_$id", "") ?: ""
    /** 0 — квадрат, 1 — скруглённые углы, 2 — круг */
    fun shape(c: Context, id: Int) = p(c).getInt("shape_$id", 1)
    /** true — фото заполняет весь виджет (крупнее), false — целиком с полями */
    fun fill(c: Context, id: Int) = p(c).getBoolean("fill_$id", true)
    fun interval(c: Context, id: Int) = p(c).getInt("interval_$id", 0)
    fun index(c: Context, id: Int) = p(c).getInt("index_$id", 0)
    fun setIndex(c: Context, id: Int, i: Int) = p(c).edit().putInt("index_$id", i).apply()

    fun save(c: Context, id: Int, photos: List<String>, caption: String, shape: Int, fill: Boolean, interval: Int) {
        p(c).edit()
            .putString("photos_$id", photos.joinToString("|"))
            .putString("caption_$id", caption)
            .putInt("shape_$id", shape)
            .putBoolean("fill_$id", fill)
            .putInt("interval_$id", interval)
            .putInt("index_$id", 0)
            .apply()
    }

    fun delete(c: Context, id: Int) {
        photos(c, id).forEach { File(dir(c), it).delete() }
        p(c).edit().remove("photos_$id").remove("caption_$id").remove("shape_$id")
            .remove("fill_$id").remove("interval_$id").remove("index_$id").apply()
    }

    /** Копирует фото во внутреннее хранилище, уменьшая до MAX_SIDE. */
    fun importUri(c: Context, uri: Uri): String? = try {
        val bmp = ImageDecoder.decodeBitmap(ImageDecoder.createSource(c.contentResolver, uri)) { d, info, _ ->
            val w = info.size.width
            val h = info.size.height
            val m = maxOf(w, h)
            if (m > MAX_SIDE) {
                val s = MAX_SIDE.toFloat() / m
                d.setTargetSize((w * s).toInt().coerceAtLeast(1), (h * s).toInt().coerceAtLeast(1))
            }
            d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
        val name = UUID.randomUUID().toString() + ".jpg"
        FileOutputStream(File(dir(c), name)).use { bmp.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        name
    } catch (e: Exception) {
        null
    }
}
