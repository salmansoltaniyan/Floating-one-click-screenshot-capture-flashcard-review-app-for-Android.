package com.salman.screenshotsaver.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

object ImageCache {
    private val maxKb = ((Runtime.getRuntime().maxMemory() / 1024L) / 8L).toInt().coerceAtLeast(4096)

    private val cache = object : LruCache<String, Bitmap>(maxKb) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount / 1024
    }

    fun get(filePath: String, maxSizePx: Int): Bitmap? {
        val key = "$filePath|$maxSizePx"
        val existing = cache.get(key)
        if (existing != null && !existing.isRecycled) return existing
        return null
    }

    fun loadSampled(filePath: String, maxSizePx: Int): Bitmap? {
        val key = "$filePath|$maxSizePx"
        cache.get(key)?.let { if (!it.isRecycled) return it }

        val file = File(filePath)
        if (!file.exists()) return null

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(filePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        val sample = computeInSampleSize(bounds.outWidth, bounds.outHeight, maxSizePx)
        val options = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = BitmapFactory.decodeFile(filePath, options) ?: return null
        cache.put(key, decoded)
        return decoded
    }

    private fun computeInSampleSize(width: Int, height: Int, maxSizePx: Int): Int {
        var inSampleSize = 1
        val largest = maxOf(width, height)
        while (largest / inSampleSize > maxSizePx) {
            inSampleSize *= 2
        }
        return inSampleSize.coerceAtLeast(1)
    }
}

@Composable
fun rememberLocalImageBitmap(filePath: String?, maxSizePx: Int = 720): ImageBitmap? {
    var bitmap by remember(filePath, maxSizePx) {
        mutableStateOf(
            filePath?.let { ImageCache.get(it, maxSizePx)?.asImageBitmap() }
        )
    }

    LaunchedEffect(filePath, maxSizePx) {
        if (filePath == null) {
            bitmap = null
            return@LaunchedEffect
        }
        val cached = ImageCache.get(filePath, maxSizePx)
        if (cached != null) {
            bitmap = cached.asImageBitmap()
            return@LaunchedEffect
        }
        val loaded = withContext(Dispatchers.IO) {
            ImageCache.loadSampled(filePath, maxSizePx)
        }
        bitmap = loaded?.asImageBitmap()
    }

    return bitmap
}
