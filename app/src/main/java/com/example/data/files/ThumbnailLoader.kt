package com.example.data.files

import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.media.MediaMetadataRetriever
import android.os.Build
import android.util.LruCache
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.coroutineContext

/**
 * Ultra-low-RAM RGB_565 thumbnail loader:
 * - Dynamic cache capped at min(maxMemory / 16, 12 MB)
 * - Bounded Semaphore(2) concurrency so CPU/thermals stay cool on 2GB–4GB phones
 * - Cancellation-safe on fast LazyColumn fling/scroll
 */
class ThumbnailLoader(private val context: Context) {

    private val maxCacheBytes: Int = ((Runtime.getRuntime().maxMemory() / 16L)
        .coerceAtLeast(2L * 1024L * 1024L)
        .coerceAtMost(12L * 1024L * 1024L)).toInt()

    private val concurrencyGate = Semaphore(2)

    private val cache = object : LruCache<String, Bitmap>(maxCacheBytes) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    fun getCached(key: String): Bitmap? = cache.get(key)

    suspend fun loadThumbnail(item: FileItem): Bitmap? = withContext(Dispatchers.IO) {
        if (item.isDirectory || item.isInsideArchive) return@withContext null
        val key = "${item.path}@${item.lastModified}"
        cache.get(key)?.let { return@withContext it }

        concurrencyGate.withPermit {
            coroutineContext.ensureActive()
            cache.get(key)?.let { return@withPermit it }
            val bmp = try {
                when (item.category) {
                    FileCategory.IMAGE -> decodeSampledImage(item.path, 256)
                    FileCategory.VIDEO -> decodeVideoFrame(item.path, 256)
                    FileCategory.APK -> if (item.extension == "apk") decodeApkIcon(item.path) else null
                    else -> null
                }
            } catch (_: Throwable) {
                null
            }
            if (bmp != null) cache.put(key, bmp)
            bmp
        }
    }

    private fun decodeSampledImage(path: String, maxDim: Int): Bitmap? {
        val file = File(path)
        if (!file.exists()) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var inSampleSize = 1
        while (bounds.outWidth / inSampleSize > maxDim * 2 || bounds.outHeight / inSampleSize > maxDim * 2) {
            inSampleSize *= 2
        }
        val opts = BitmapFactory.Options().apply {
            this.inSampleSize = inSampleSize
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        return BitmapFactory.decodeFile(path, opts)
    }

    private fun decodeVideoFrame(path: String, maxDim: Int): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(path)
            val raw = retriever.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: retriever.frameAtTime
                ?: return null
            val scale = (maxDim.toFloat() / maxOf(raw.width, raw.height)).coerceAtMost(1f)
            val targetW = (raw.width * scale).toInt().coerceAtLeast(1)
            val targetH = (raw.height * scale).toInt().coerceAtLeast(1)
            val scaled = Bitmap.createScaledBitmap(raw, targetW, targetH, true)
            if (scaled !== raw) raw.recycle()
            val rgb565 = scaled.copy(Bitmap.Config.RGB_565, false)
            if (rgb565 !== scaled) scaled.recycle()
            rgb565
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    @Suppress("DEPRECATION")
    private fun decodeApkIcon(path: String): Bitmap? {
        val pm = context.packageManager
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageArchiveInfo(path, PackageManager.PackageInfoFlags.of(0))
        } else {
            pm.getPackageArchiveInfo(path, 0)
        } ?: return null
        val appInfo = info.applicationInfo ?: return null
        appInfo.sourceDir = path
        appInfo.publicSourceDir = path
        val drawable = appInfo.loadIcon(pm)
        return drawableToBitmap(drawable, 128)
    }

    private fun drawableToBitmap(drawable: Drawable, size: Int): Bitmap {
        if (drawable is BitmapDrawable && drawable.bitmap != null) {
            return Bitmap.createScaledBitmap(drawable.bitmap, size, size, true)
        }
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.RGB_565)
        val canvas = Canvas(bmp)
        drawable.setBounds(0, 0, canvas.width, canvas.height)
        drawable.draw(canvas)
        return bmp
    }

    fun clearCache() {
        cache.evictAll()
    }
}
