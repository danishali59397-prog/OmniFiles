package com.example.data.engines

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.coroutines.coroutineContext

data class ExifAuditReport(
    val path: String,
    val name: String,
    val hasGps: Boolean,
    val gpsSummary: String?,
    val deviceModel: String?,
    val capturedDate: String?,
    val sizeBytes: Long
)

enum class TargetImageFormat(val label: String, val ext: String) {
    JPEG("JPEG", "jpg"),
    PNG("PNG", "png"),
    WEBP("WebP", "webp")
}

enum class ResolutionCap(val label: String, val maxDim: Int) {
    ORIGINAL("Original", 0),
    P1080("1080p (1920px)", 1920),
    P720("720p (1280px)", 1280)
}

data class BatchCompressResult(
    val processedCount: Int,
    val beforeBytes: Long,
    val afterBytes: Long,
    val outputDir: String
) {
    val savedBytes: Long get() = (beforeBytes - afterBytes).coerceAtLeast(0L)
}

/**
 * Privacy EXIF/GPS Scrubber & low-RAM batch image compressor/converter.
 * Uses Semaphore(2) + immediate bitmap.recycle() to keep thermals & RAM low.
 */
class ExifScrubberAndCompressor {
    private val gate = Semaphore(2)

    suspend fun inspectExif(paths: List<String>): List<ExifAuditReport> = withContext(Dispatchers.IO) {
        paths.mapNotNull { p ->
            val f = File(p)
            if (!f.exists() || !f.isFile) return@mapNotNull null
            runCatching {
                val exif = ExifInterface(f.absolutePath)
                val latLong = exif.latLong
                ExifAuditReport(
                    path = f.absolutePath,
                    name = f.name,
                    hasGps = latLong != null,
                    gpsSummary = latLong?.let { "%.5f, %.5f".format(it[0], it[1]) },
                    deviceModel = listOfNotNull(
                        exif.getAttribute(ExifInterface.TAG_MAKE),
                        exif.getAttribute(ExifInterface.TAG_MODEL)
                    ).joinToString(" ").ifBlank { null },
                    capturedDate = exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL),
                    sizeBytes = f.length()
                )
            }.getOrNull()
        }
    }

    suspend fun stripExifMetadata(
        paths: List<String>,
        backupOriginal: Boolean = true,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> }
    ): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            var count = 0
            paths.forEachIndexed { idx, p ->
                coroutineContext.ensureActive()
                gate.withPermit {
                    val src = File(p)
                    if (!src.exists() || !src.isFile) return@withPermit
                    if (backupOriginal) {
                        val backupDir = File(src.parentFile, "EXIF_Backups").apply { mkdirs() }
                        src.copyTo(File(backupDir, src.name), overwrite = true)
                    }
                    // Re-encoding through Bitmap strips every EXIF/GPS/XMP segment cleanly
                    val decoded = decodeSampled(src.absolutePath, 0) ?: return@withPermit
                    try {
                        val ext = src.extension.lowercase()
                        val tempOut = File(src.parentFile, ".clean_${src.name}")
                        val fmt = when (ext) {
                            "png" -> Bitmap.CompressFormat.PNG
                            "webp" -> webpFormat()
                            else -> Bitmap.CompressFormat.JPEG
                        }
                        FileOutputStream(tempOut).use { decoded.compress(fmt, 95, it) }
                        if (tempOut.exists() && tempOut.length() > 0L) {
                            src.delete()
                            tempOut.renameTo(src)
                            count++
                        } else {
                            tempOut.delete()
                        }
                    } finally {
                        decoded.recycle()
                    }
                }
                onProgress(idx + 1, paths.size)
            }
            count
        }
    }

    suspend fun batchCompress(
        paths: List<String>,
        format: TargetImageFormat,
        quality: Int,
        cap: ResolutionCap,
        outputDir: File? = null,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> }
    ): Result<BatchCompressResult> = withContext(Dispatchers.IO) {
        runCatching {
            if (paths.isEmpty()) error("No images selected")
            val firstParent = File(paths.first()).parentFile ?: error("Invalid path")
            val outDir = (outputDir ?: File(firstParent, "OmniFiles_Compressed")).apply { mkdirs() }
            var before = 0L
            var after = 0L
            var doneCount = 0

            paths.forEachIndexed { idx, p ->
                coroutineContext.ensureActive()
                gate.withPermit {
                    val src = File(p)
                    if (!src.exists() || !src.isFile) return@withPermit
                    before += src.length()
                    val decoded = decodeSampled(src.absolutePath, cap.maxDim) ?: return@withPermit
                    val scaled = scaleIfNeeded(decoded, cap.maxDim)
                    try {
                        val dst = File(outDir, "${src.nameWithoutExtension}.${format.ext}")
                        val fmt = when (format) {
                            TargetImageFormat.JPEG -> Bitmap.CompressFormat.JPEG
                            TargetImageFormat.PNG -> Bitmap.CompressFormat.PNG
                            TargetImageFormat.WEBP -> webpFormat()
                        }
                        FileOutputStream(dst).use { scaled.compress(fmt, quality.coerceIn(20, 100), it) }
                        after += dst.length()
                        doneCount++
                    } finally {
                        if (scaled !== decoded) scaled.recycle()
                        decoded.recycle()
                    }
                }
                onProgress(idx + 1, paths.size)
            }
            BatchCompressResult(doneCount, before, after, outDir.absolutePath)
        }
    }

    @Suppress("DEPRECATION")
    private fun webpFormat(): Bitmap.CompressFormat {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Bitmap.CompressFormat.WEBP_LOSSY
        } else {
            Bitmap.CompressFormat.WEBP
        }
    }

    private fun decodeSampled(path: String, maxDim: Int): Bitmap? {
        if (maxDim <= 0) return BitmapFactory.decodeFile(path)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / sample > maxDim * 2 || bounds.outHeight / sample > maxDim * 2) {
            sample *= 2
        }
        return BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
    }

    private fun scaleIfNeeded(src: Bitmap, maxDim: Int): Bitmap {
        if (maxDim <= 0 || maxOf(src.width, src.height) <= maxDim) return src
        val ratio = maxDim.toFloat() / maxOf(src.width, src.height)
        val tw = (src.width * ratio).toInt().coerceAtLeast(1)
        val th = (src.height * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(src, tw, th, true)
    }
}
