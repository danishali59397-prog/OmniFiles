package com.example.data.engines

import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

enum class QuickNoteFormat(val ext: String, val label: String) {
    PDF("pdf", "PDF Document"),
    MD("md", "Markdown (.md)"),
    TXT("txt", "Plain Text (.txt)")
}

/**
 * Pure Android SDK Quick Note / Clipboard-to-PDF creator.
 * Properly wraps long lines across paginated A4 pages without third-party dependencies.
 */
object NoteToPdfEngine {
    private const val A4_WIDTH = 595
    private const val A4_HEIGHT = 842
    private const val MARGIN = 44f

    suspend fun saveNote(
        outputDir: String,
        title: String,
        body: String,
        format: QuickNoteFormat
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val dir = File(outputDir).apply { mkdirs() }
            val safeBase = title.trim()
                .replace(Regex("[^a-zA-Z0-9._\\- ]"), "")
                .replace(Regex("\\s+"), "_")
                .ifBlank { "QuickNote_${System.currentTimeMillis()}" }
                .take(64)
            val file = File(dir, "$safeBase.${format.ext}")

            when (format) {
                QuickNoteFormat.TXT -> file.writeText(body)
                QuickNoteFormat.MD -> {
                    val md = if (title.isNotBlank()) "# ${title.trim()}\n\n$body" else body
                    file.writeText(md)
                }
                QuickNoteFormat.PDF -> writePdf(file, title.trim(), body)
            }
            file
        }
    }

    private fun writePdf(file: File, title: String, body: String) {
        val doc = PdfDocument()
        try {
            val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.BLACK
                textSize = 18f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
            val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(30, 35, 45)
                textSize = 11.5f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            }
            val maxWidth = A4_WIDTH - MARGIN * 2
            val lineHeight = 17f
            val lines = wrapText(body, bodyPaint, maxWidth)

            var pageNum = 1
            var lineIdx = 0
            while (lineIdx < lines.size || pageNum == 1) {
                val pageInfo = PdfDocument.PageInfo.Builder(A4_WIDTH, A4_HEIGHT, pageNum).create()
                val page = doc.startPage(pageInfo)
                val canvas = page.canvas
                canvas.drawColor(Color.WHITE)

                var y = MARGIN + 18f
                if (pageNum == 1 && title.isNotBlank()) {
                    canvas.drawText(title.take(60), MARGIN, y, titlePaint)
                    y += 14f
                    val rulePaint = Paint().apply { color = Color.rgb(210, 218, 226); strokeWidth = 1f }
                    canvas.drawLine(MARGIN, y, A4_WIDTH - MARGIN, y, rulePaint)
                    y += 22f
                }

                while (lineIdx < lines.size && y <= A4_HEIGHT - MARGIN) {
                    canvas.drawText(lines[lineIdx], MARGIN, y, bodyPaint)
                    y += lineHeight
                    lineIdx++
                }
                doc.finishPage(page)
                pageNum++
                if (lines.isEmpty()) break
            }
            FileOutputStream(file).use { doc.writeTo(it) }
        } finally {
            doc.close()
        }
    }

    private fun wrapText(text: String, paint: Paint, maxWidth: Float): List<String> {
        val out = mutableListOf<String>()
        text.replace("\r\n", "\n").split('\n').forEach { paragraph ->
            if (paragraph.isBlank()) {
                out.add("")
                return@forEach
            }
            val words = paragraph.split(' ')
            val line = StringBuilder()
            words.forEach { w ->
                val candidate = if (line.isEmpty()) w else "$line $w"
                if (paint.measureText(candidate) <= maxWidth) {
                    line.setLength(0)
                    line.append(candidate)
                } else {
                    if (line.isNotEmpty()) out.add(line.toString())
                    line.setLength(0)
                    line.append(w)
                }
            }
            if (line.isNotEmpty()) out.add(line.toString())
        }
        return out
    }
}
