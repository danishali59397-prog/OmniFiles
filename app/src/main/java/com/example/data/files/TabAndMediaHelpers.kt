package com.example.data.files

import com.example.data.model.BrowserTab
import com.example.data.model.FileItem
import com.example.data.model.PendingClipboard
import com.example.data.model.RenamePreview
import com.example.utils.FormatUtils
import java.util.UUID

/**
 * Pure-JVM Chrome-style multi-tab state manager (max 5 tabs) + clipboard copy/move state.
 */
data class ExplorerTabState(
    val tabs: List<BrowserTab>,
    val activeTabIndex: Int,
    val clipboard: PendingClipboard? = null
)

object ExplorerTabManager {
    const val MAX_TABS = 5

    fun canAddTab(tabs: List<BrowserTab>): Boolean = tabs.size < MAX_TABS

    fun addTab(
        tabs: List<BrowserTab>,
        path: String,
        title: String,
        tabId: String = UUID.randomUUID().toString(),
        maxTabs: Int = MAX_TABS
    ): ExplorerTabState {
        if (tabs.size >= maxTabs) {
            return ExplorerTabState(
                tabs = tabs,
                activeTabIndex = tabs.lastIndex.coerceAtLeast(0)
            )
        }
        val tab = BrowserTab(id = tabId, title = title.ifBlank { "Internal" }, path = path)
        val next = tabs + tab
        return ExplorerTabState(tabs = next, activeTabIndex = next.lastIndex)
    }

    fun selectTab(tabs: List<BrowserTab>, index: Int, fallbackIndex: Int): Int {
        return if (index in tabs.indices) index else fallbackIndex.coerceIn(0, (tabs.size - 1).coerceAtLeast(0))
    }

    fun closeTab(tabs: List<BrowserTab>, activeIndex: Int, closeIndex: Int): ExplorerTabState {
        if (tabs.size <= 1 || closeIndex !in tabs.indices) {
            return ExplorerTabState(
                tabs = tabs,
                activeTabIndex = activeIndex.coerceIn(0, (tabs.size - 1).coerceAtLeast(0))
            )
        }
        val next = tabs.filterIndexed { i, _ -> i != closeIndex }
        val nextActive = when {
            closeIndex < activeIndex -> activeIndex - 1
            else -> activeIndex
        }.coerceIn(0, next.lastIndex)
        return ExplorerTabState(tabs = next, activeTabIndex = nextActive)
    }

    fun setClipboard(items: List<FileItem>, isCut: Boolean): PendingClipboard? {
        return if (items.isEmpty()) null else PendingClipboard(items = items, isCut = isCut)
    }

    fun clearClipboard(): PendingClipboard? = null
}

/**
 * Pure-JVM dead-simple sequential batch renamer (zero confusing regex).
 * Preserves each file's original extension and prevents name collisions safely.
 */
object SimpleBatchRenamer {

    fun preview(
        items: List<FileItem>,
        baseName: String,
        startNumber: Int
    ): List<RenamePreview> {
        val rawBase = baseName.trim()
        val cleanBase = if (rawBase.isBlank()) "File" else FormatUtils.sanitizeFileName(rawBase)
        val safeStart = startNumber.coerceAtLeast(0)
        val padWidth = maxOf(2, (safeStart + (items.size - 1).coerceAtLeast(0)).toString().length)
        val used = mutableSetOf<String>()

        return items.mapIndexed { index, item ->
            val hasExt = !item.isDirectory && item.name.contains('.') && !item.name.startsWith('.')
            val dotExt = if (hasExt) ".${item.name.substringAfterLast('.')}" else ""
            val seq = (safeStart + index).toString().padStart(padWidth, '0')
            var candidate = FormatUtils.sanitizeFileName("${cleanBase}_$seq$dotExt")

            if (candidate.lowercase() in used) {
                val stem = if (hasExt) candidate.substringBeforeLast('.') else candidate
                var suffix = 2
                while ("${stem}_$suffix$dotExt".lowercase() in used) {
                    suffix++
                }
                candidate = "${stem}_$suffix$dotExt"
            }
            used.add(candidate.lowercase())
            RenamePreview(original = item, newName = candidate, hasConflict = false)
        }
    }
}

/**
 * Simple photo compression presets and PDF filename sanitization helpers.
 */
enum class CompressionPreset(val label: String, val quality: Int, val maxDim: Int, val estRatio: Double) {
    HIGH_QUALITY("High Quality (80%)", 80, 2048, 0.55),
    BALANCED("Balanced (65%)", 65, 1600, 0.35),
    SMALL_SIZE("Small Size (45%)", 45, 1280, 0.20)
}

object PdfAndCompressHelper {

    fun sanitizePdfFileName(rawName: String, fallback: String = "Photos_PDF"): String {
        val trimmed = rawName.trim()
            .removeSuffix(".pdf")
            .removeSuffix(".PDF")
            .trim(' ', '.')
        val base = if (trimmed.isBlank()) fallback else FormatUtils.sanitizeFileName(trimmed).trim(' ', '.')
        return "$base.pdf"
    }

    fun estimateCompressedBytes(totalBytes: Long, preset: CompressionPreset): Long {
        if (totalBytes <= 0L) return 0L
        return (totalBytes * preset.estRatio).toLong().coerceAtLeast(1L)
    }

    fun estimateSavingsBytes(totalBytes: Long, preset: CompressionPreset): Long {
        if (totalBytes <= 0L) return 0L
        val est = estimateCompressedBytes(totalBytes, preset)
        return (totalBytes - est).coerceAtLeast(0L)
    }
}
