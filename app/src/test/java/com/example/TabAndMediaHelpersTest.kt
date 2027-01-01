package com.example

import com.example.data.files.CompressionPreset
import com.example.data.files.ExplorerTabManager
import com.example.data.files.PdfAndCompressHelper
import com.example.data.files.SimpleBatchRenamer
import com.example.data.model.BrowserTab
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TabAndMediaHelpersTest {

    private fun fileItem(name: String, isDir: Boolean = false, size: Long = 1024L): FileItem = FileItem(
        path = "/storage/emulated/0/DCIM/$name",
        name = name,
        isDirectory = isDir,
        size = size,
        lastModified = 1_700_000_000_000L,
        extension = if (isDir) "" else name.substringAfterLast('.', ""),
        category = if (isDir) FileCategory.FOLDER else FileCategory.IMAGE
    )

    @Test
    fun multiTabAddSwitchCloseAndMaxFiveCap() {
        var tabs = listOf(BrowserTab(id = "t1", title = "Internal", path = "/storage/emulated/0"))
        var active = 0

        for (i in 2..5) {
            assertTrue(ExplorerTabManager.canAddTab(tabs))
            val added = ExplorerTabManager.addTab(tabs, "/storage/emulated/0/Tab$i", "Tab$i", tabId = "t$i")
            tabs = added.tabs
            active = added.activeTabIndex
        }
        assertEquals(5, tabs.size)
        assertEquals(4, active)
        assertFalse(ExplorerTabManager.canAddTab(tabs))

        // Adding a 6th tab must stay capped at 5
        val capped = ExplorerTabManager.addTab(tabs, "/storage/emulated/0/Tab6", "Tab6", tabId = "t6")
        assertEquals(5, capped.tabs.size)
        assertEquals(4, capped.activeTabIndex)

        // Switching tab updates active index safely
        assertEquals(1, ExplorerTabManager.selectTab(tabs, 1, active))
        assertEquals(4, ExplorerTabManager.selectTab(tabs, 99, active))

        // Closing a tab before active shifts active index left
        val afterClose = ExplorerTabManager.closeTab(tabs, activeIndex = 3, closeIndex = 1)
        assertEquals(4, afterClose.tabs.size)
        assertEquals(2, afterClose.activeTabIndex)

        // Cannot close the very last tab
        val single = listOf(BrowserTab(id = "only", title = "Internal", path = "/storage/emulated/0"))
        val kept = ExplorerTabManager.closeTab(single, 0, 0)
        assertEquals(1, kept.tabs.size)
        assertEquals(0, kept.activeTabIndex)
    }

    @Test
    fun clipboardCopyMoveAndClearState() {
        val sample = listOf(fileItem("a.jpg"), fileItem("b.jpg"))
        assertNull(ExplorerTabManager.setClipboard(emptyList(), isCut = false))

        val copied = ExplorerTabManager.setClipboard(sample, isCut = false)
        assertNotNull(copied)
        assertFalse(copied!!.isCut)
        assertEquals(2, copied.items.size)

        val moved = ExplorerTabManager.setClipboard(sample, isCut = true)
        assertNotNull(moved)
        assertTrue(moved!!.isCut)

        assertNull(ExplorerTabManager.clearClipboard())
    }

    @Test
    fun simpleBatchRenamerPreservesExtensionsAndStartsAtGivenNumber() {
        val items = listOf(
            fileItem("IMG_9821.jpg"),
            fileItem("IMG_9822.PNG"),
            fileItem("notes.txt"),
            fileItem("Album", isDir = true)
        )
        val previews = SimpleBatchRenamer.preview(items, baseName = "Trip", startNumber = 1)
        assertEquals("Trip_01.jpg", previews[0].newName)
        assertEquals("Trip_02.PNG", previews[1].newName)
        assertEquals("Trip_03.txt", previews[2].newName)
        assertEquals("Trip_04", previews[3].newName)
        assertTrue(previews.none { it.hasConflict })
    }

    @Test
    fun simpleBatchRenamerPadsAndAvoidsBlankBase() {
        val items = (1..12).map { fileItem("photo_$it.jpg") }
        val previews = SimpleBatchRenamer.preview(items, baseName = "  ", startNumber = 95)
        assertEquals("File_095.jpg", previews.first().newName)
        assertEquals("File_106.jpg", previews.last().newName)
        assertEquals(12, previews.map { it.newName.lowercase() }.toSet().size)
    }

    @Test
    fun pdfFilenameSanitizationStripsUnsafeCharsAndAddsPdfSuffix() {
        assertEquals("Vacation_2026.pdf", PdfAndCompressHelper.sanitizePdfFileName("Vacation_2026"))
        assertEquals("Receipts.pdf", PdfAndCompressHelper.sanitizePdfFileName("Receipts.pdf"))
        assertEquals("Receipts.pdf", PdfAndCompressHelper.sanitizePdfFileName("Receipts.PDF"))
        assertEquals("Photos_PDF.pdf", PdfAndCompressHelper.sanitizePdfFileName("   "))
        val sanitized = PdfAndCompressHelper.sanitizePdfFileName("My/Doc:Test?*")
        assertTrue(sanitized.endsWith(".pdf"))
        assertFalse(sanitized.contains("/"))
        assertFalse(sanitized.contains(":"))
    }

    @Test
    fun compressionEstimatesDecreaseMonotonicallyAndClampZero() {
        val total = 10_000_000L
        val high = PdfAndCompressHelper.estimateCompressedBytes(total, CompressionPreset.HIGH_QUALITY)
        val balanced = PdfAndCompressHelper.estimateCompressedBytes(total, CompressionPreset.BALANCED)
        val small = PdfAndCompressHelper.estimateCompressedBytes(total, CompressionPreset.SMALL_SIZE)

        assertTrue(high > balanced && balanced > small)
        assertEquals(total - balanced, PdfAndCompressHelper.estimateSavingsBytes(total, CompressionPreset.BALANCED))
        assertEquals(0L, PdfAndCompressHelper.estimateCompressedBytes(0L, CompressionPreset.BALANCED))
        assertEquals(0L, PdfAndCompressHelper.estimateSavingsBytes(-50L, CompressionPreset.SMALL_SIZE))
    }
}
