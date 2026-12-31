package com.example.data.engines

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.coroutines.coroutineContext

enum class ScanFilter(val label: String) {
    ORIGINAL("Original"),
    AUTO_CONTRAST("Auto-Contrast"),
    GRAYSCALE("Grayscale"),
    CRISP_BW("Crisp B&W Scan")
}

enum class PdfPageFit(val label: String) {
    A4("A4 Page"),
    FIT_IMAGE("Fit Image")
}

/**
 * Pure-JVM PDF page range parser (unit-tested).
 * Parses expressions like "1-3, 5, 8-10" into sorted unique 0-based page indices.
 */
object PdfPageRangeParser {
    fun parseZeroBased(spec: String, totalPages: Int): List<Int> {
        if (totalPages <= 0) return emptyList()
        val trimmed = spec.trim()
        if (trimmed.isEmpty()) return (0 until totalPages).toList()

        val result = sortedSetOf<Int>()
        trimmed.split(',').forEach { part ->
            val token = part.trim()
            if (token.isEmpty()) return@forEach
            if (token.contains('-')) {
                val bounds = token.split('-', limit = 2)
                val start = bounds[0].trim().toIntOrNull() ?: return@forEach
                val end = bounds[1].trim().toIntOrNull() ?: return@forEach
                val lo = minOf(start, end).coerceIn(1, totalPages)
                val hi = maxOf(start, end).coerceIn(1, totalPages)
                for (p in lo..hi) result.add(p - 1)
            } else {
                val single = token.toIntOrNull() ?: return@forEach
                if (single in 1..totalPages) result.add(single - 1)
            }
        }
        return result.toList()
    }
}

/**
 * Streaming low-RAM offline PDF Studio powered by native Android PdfRenderer & PdfDocument.
 * Recycles every rendered/decoded Bitmap immediately in finally blocks.
 */
class PdfStudioEngine {

    suspend fun getPdfPageCount(pdfPath: String): Int = withContext(Dispatchers.IO) {
        runCatching {
            ParcelFileDescriptor.open(File(pdfPath), ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { it.pageCount }
            }
        }.getOrDefault(0)
    }

    suspend fun mergePdfs(
        pdfPaths: List<String>,
        outputPath: String,
        onProgress: (donePages: Int, totalPages: Int, status: String) -> Unit = { _, _, _ -> }
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            if (pdfPaths.size < 2) error("Select at least 2 PDF files to merge")
            val totalPages = pdfPaths.sumOf { getPdfPageCount(it) }.coerceAtLeast(1)
            var done = 0
            val outDoc = PdfDocument()
            val outFile = File(outputPath)
            outFile.parentFile?.mkdirs()

            try {
                for (path in pdfPaths) {
                    coroutineContext.ensureActive()
                    val file = File(path)
                    if (!file.exists()) continue
                    ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                        PdfRenderer(pfd).use { renderer ->
                            for (i in 0 until renderer.pageCount) {
                                coroutineContext.ensureActive()
                                renderer.openPage(i).use { srcPage ->
                                    val w = srcPage.width.coerceAtLeast(1)
                                    val h = srcPage.height.coerceAtLeast(1)
                                    val scale = (1440f / maxOf(w, h)).coerceIn(1f, 2f)
                                    val bw = (w * scale).toInt().coerceAtLeast(1)
                                    val bh = (h * scale).toInt().coerceAtLeast(1)
                                    val bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
                                    try {
                                        bmp.eraseColor(Color.WHITE)
                                        srcPage.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                                        val info = PdfDocument.PageInfo.Builder(w, h, done + 1).create()
                                        val dstPage = outDoc.startPage(info)
                                        dstPage.canvas.drawBitmap(bmp, null, android.graphics.Rect(0, 0, w, h), null)
                                        outDoc.finishPage(dstPage)
                                    } finally {
                                        bmp.recycle()
                                    }
                                }
                                done++
                                onProgress(done, totalPages, "Merging ${file.name} (${i + 1})")
                            }
                        }
                    }
                }
                FileOutputStream(outFile).use { outDoc.writeTo(it) }
                outFile
            } finally {
                outDoc.close()
            }
        }
    }

    suspend fun splitPdf(
        pdfPath: String,
        rangeSpec: String,
        outputPath: String,
        onProgress: (donePages: Int, totalPages: Int) -> Unit = { _, _ -> }
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            if (pdfPath.isBlank()) error("Select a PDF file first")
            val file = File(pdfPath)
            if (!file.exists()) error("PDF file not found")
            val outFile = File(outputPath)
            outFile.parentFile?.mkdirs()
            val outDoc = PdfDocument()
            try {
                ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                    PdfRenderer(pfd).use { renderer ->
                        val indices = PdfPageRangeParser.parseZeroBased(rangeSpec, renderer.pageCount)
                        if (indices.isEmpty()) error("No valid pages in range '$rangeSpec'")
                        indices.forEachIndexed { pos, pageIdx ->
                            coroutineContext.ensureActive()
                            renderer.openPage(pageIdx).use { srcPage ->
                                val w = srcPage.width.coerceAtLeast(1)
                                val h = srcPage.height.coerceAtLeast(1)
                                val scale = (1440f / maxOf(w, h)).coerceIn(1f, 2f)
                                val bw = (w * scale).toInt().coerceAtLeast(1)
                                val bh = (h * scale).toInt().coerceAtLeast(1)
                                val bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
                                try {
                                    bmp.eraseColor(Color.WHITE)
                                    srcPage.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                                    val info = PdfDocument.PageInfo.Builder(w, h, pos + 1).create()
                                    val dstPage = outDoc.startPage(info)
                                    dstPage.canvas.drawBitmap(bmp, null, android.graphics.Rect(0, 0, w, h), null)
                                    outDoc.finishPage(dstPage)
                                } finally {
                                    bmp.recycle()
                                }
                            }
                            onProgress(pos + 1, indices.size)
                        }
                    }
                }
                FileOutputStream(outFile).use { outDoc.writeTo(it) }
                outFile
            } finally {
                outDoc.close()
            }
        }
    }

    suspend fun imagesToPdf(
        imagePaths: List<String>,
        outputPath: String,
        fit: PdfPageFit,
        filter: ScanFilter,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> }
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            if (imagePaths.isEmpty()) error("Select at least 1 image")
            val outFile = File(outputPath)
            outFile.parentFile?.mkdirs()
            val outDoc = PdfDocument()
            try {
                imagePaths.forEachIndexed { idx, path ->
                    coroutineContext.ensureActive()
                    val decoded = decodeSampledForPdf(path, 1600) ?: return@forEachIndexed
                    val processed = applyScanFilter(decoded, filter)
                    try {
                        val pageW: Int
                        val pageH: Int
                        val drawRect: android.graphics.Rect
                        if (fit == PdfPageFit.A4) {
                            pageW = 595
                            pageH = 842
                            val pad = 20
                            val availW = pageW - pad * 2
                            val availH = pageH - pad * 2
                            val scale = minOf(availW.toFloat() / processed.width, availH.toFloat() / processed.height)
                            val dw = (processed.width * scale).toInt()
                            val dh = (processed.height * scale).toInt()
                            val left = (pageW - dw) / 2
                            val top = (pageH - dh) / 2
                            drawRect = android.graphics.Rect(left, top, left + dw, top + dh)
                        } else {
                            pageW = processed.width.coerceAtLeast(1)
                            pageH = processed.height.coerceAtLeast(1)
                            drawRect = android.graphics.Rect(0, 0, pageW, pageH)
                        }
                        val info = PdfDocument.PageInfo.Builder(pageW, pageH, idx + 1).create()
                        val page = outDoc.startPage(info)
                        page.canvas.drawColor(Color.WHITE)
                        page.canvas.drawBitmap(processed, null, drawRect, Paint(Paint.FILTER_BITMAP_FLAG))
                        outDoc.finishPage(page)
                    } finally {
                        if (processed !== decoded) processed.recycle()
                        decoded.recycle()
                    }
                    onProgress(idx + 1, imagePaths.size)
                }
                FileOutputStream(outFile).use { outDoc.writeTo(it) }
                outFile
            } finally {
                outDoc.close()
            }
        }
    }

    suspend fun pdfToImages(
        pdfPath: String,
        outputDirPath: String,
        rangeSpec: String,
        asPng: Boolean = true,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> }
    ): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            if (pdfPath.isBlank()) error("Select a PDF file first")
            val file = File(pdfPath)
            if (!file.exists()) error("PDF file not found")
            val outDir = File(outputDirPath).apply { mkdirs() }
            val baseName = file.nameWithoutExtension
            var exported = 0
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    val indices = PdfPageRangeParser.parseZeroBased(rangeSpec, renderer.pageCount)
                    if (indices.isEmpty()) error("No valid pages in range")
                    indices.forEachIndexed { pos, pageIdx ->
                        coroutineContext.ensureActive()
                        renderer.openPage(pageIdx).use { page ->
                            val w = (page.width * 2).coerceAtMost(1800)
                            val h = (page.height * (w.toFloat() / page.width)).toInt().coerceAtLeast(1)
                            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                            try {
                                bmp.eraseColor(Color.WHITE)
                                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                val ext = if (asPng) "png" else "jpg"
                                val fmt = if (asPng) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
                                val target = File(outDir, "${baseName}_p${pageIdx + 1}.$ext")
                                FileOutputStream(target).use { bmp.compress(fmt, 92, it) }
                                exported++
                            } finally {
                                bmp.recycle()
                            }
                        }
                        onProgress(pos + 1, indices.size)
                    }
                }
            }
            exported
        }
    }

    private fun decodeSampledForPdf(path: String, maxDim: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / sample > maxDim * 2 || bounds.outHeight / sample > maxDim * 2) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        return BitmapFactory.decodeFile(path, opts)
    }

    private fun applyScanFilter(src: Bitmap, filter: ScanFilter): Bitmap {
        if (filter == ScanFilter.ORIGINAL) return src
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val matrix = when (filter) {
            ScanFilter.GRAYSCALE -> ColorMatrix().apply { setSaturation(0f) }
            ScanFilter.AUTO_CONTRAST -> ColorMatrix(
                floatArrayOf(
                    1.28f, 0f, 0f, 0f, -24f,
                    0f, 1.28f, 0f, 0f, -24f,
                    0f, 0f, 1.28f, 0f, -24f,
                    0f, 0f, 0f, 1f, 0f
                )
            )
            ScanFilter.CRISP_BW -> {
                val gray = ColorMatrix().apply { setSaturation(0f) }
                val contrast = ColorMatrix(
                    floatArrayOf(
                        2.1f, 0f, 0f, 0f, -155f,
                        0f, 2.1f, 0f, 0f, -155f,
                        0f, 0f, 2.1f, 0f, -155f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
                gray.postConcat(contrast)
                gray
            }
            ScanFilter.ORIGINAL -> ColorMatrix()
        }
        paint.colorFilter = ColorMatrixColorFilter(matrix)
        canvas.drawBitmap(src, 0f, 0f, paint)
        return out
    }
}
