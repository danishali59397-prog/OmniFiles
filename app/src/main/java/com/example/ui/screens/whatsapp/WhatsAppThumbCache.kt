package com.example.ui.screens.whatsapp

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Tiny bounded thumbnail LRU cache (max 6 MB) for WhatsApp Suite grids.
 * Decodes scaled-down bitmaps strictly on Dispatchers.IO for 4GB RAM safety.
 */
object WhatsAppThumbCache {
    private val cache = object : LruCache<String, Bitmap>(6 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    fun get(key: String): Bitmap? = cache.get(key)

    suspend fun load(
        context: Context,
        key: String,
        file: File?,
        contentUri: Uri?,
        isVideo: Boolean
    ): Bitmap? = withContext(Dispatchers.IO) {
        cache.get(key)?.let { return@withContext it }
        val bmp = runCatching {
            if (isVideo) {
                val mmr = MediaMetadataRetriever()
                try {
                    when {
                        file != null && file.exists() -> mmr.setDataSource(file.absolutePath)
                        contentUri != null -> mmr.setDataSource(context, contentUri)
                        else -> return@runCatching null
                    }
                    mmr.getFrameAtTime(500_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)?.let { frame ->
                        scaleDown(frame, 360)
                    }
                } finally {
                    runCatching { mmr.release() }
                }
            } else {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                when {
                    file != null && file.exists() -> BitmapFactory.decodeFile(file.absolutePath, bounds)
                    contentUri != null -> context.contentResolver.openInputStream(contentUri)?.use {
                        BitmapFactory.decodeStream(it, null, bounds)
                    }
                    else -> return@runCatching null
                }
                val sample = computeInSampleSize(bounds.outWidth, bounds.outHeight, 320)
                val opts = BitmapFactory.Options().apply {
                    inSampleSize = sample
                    inPreferredConfig = Bitmap.Config.RGB_565
                }
                when {
                    file != null && file.exists() -> BitmapFactory.decodeFile(file.absolutePath, opts)
                    contentUri != null -> context.contentResolver.openInputStream(contentUri)?.use {
                        BitmapFactory.decodeStream(it, null, opts)
                    }
                    else -> null
                }
            }
        }.getOrNull()
        if (bmp != null) cache.put(key, bmp)
        bmp
    }

    private fun computeInSampleSize(width: Int, height: Int, target: Int): Int {
        var inSample = 1
        val maxDim = maxOf(width, height)
        if (maxDim <= 0) return 1
        while (maxDim / (inSample * 2) >= target) {
            inSample *= 2
        }
        return inSample
    }

    private fun scaleDown(src: Bitmap, maxDim: Int): Bitmap {
        val largest = maxOf(src.width, src.height)
        if (largest <= maxDim) return src
        val ratio = maxDim.toFloat() / largest.toFloat()
        val w = (src.width * ratio).toInt().coerceAtLeast(1)
        val h = (src.height * ratio).toInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(src, w, h, true)
        if (scaled != src) src.recycle()
        return scaled
    }
}
