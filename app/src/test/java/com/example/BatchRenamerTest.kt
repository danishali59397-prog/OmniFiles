package com.example

import com.example.data.files.BatchRenamerEngine
import com.example.data.model.BatchRenameRule
import com.example.data.model.CaseMode
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import com.example.data.model.RenameMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BatchRenamerTest {

    private fun item(name: String) = FileItem(
        path = "/tmp/$name",
        name = name,
        isDirectory = false,
        size = 100L,
        lastModified = 0L,
        extension = name.substringAfterLast('.', ""),
        category = FileCategory.OTHER
    )

    @Test
    fun sequentialRename_appliesZeroPadding() {
        val items = listOf(item("a.jpg"), item("b.jpg"))
        val rule = BatchRenameRule(mode = RenameMode.SEQUENTIAL, seqBaseName = "trip", seqStart = 1, seqPadding = 3)
        val out = BatchRenamerEngine.preview(items, rule)
        assertEquals(listOf("trip_001.jpg", "trip_002.jpg"), out.map { it.newName })
    }

    @Test
    fun prefixSuffix_andConflictDetection() {
        val items = listOf(item("doc.txt"), item("doc.txt"))
        val rule = BatchRenameRule(mode = RenameMode.PREFIX_SUFFIX, prefix = "pre_", suffix = "_v2")
        val out = BatchRenamerEngine.preview(items, rule)
        assertEquals("pre_doc_v2.txt", out[0].newName)
        assertTrue(out[1].hasConflict)
    }

    @Test
    fun regexReplace_transformsNames() {
        val items = listOf(item("IMG_20250101_001.png"))
        val rule = BatchRenameRule(mode = RenameMode.FIND_REPLACE, findText = "\\d{8}", replaceText = "DATE", useRegex = true)
        val out = BatchRenamerEngine.preview(items, rule)
        assertEquals("IMG_DATE_001.png", out[0].newName)
    }

    @Test
    fun caseAndExtensionSwap_workProperly() {
        val items = listOf(item("My File-Name.TXT"))
        val snake = BatchRenamerEngine.preview(items, BatchRenameRule(mode = RenameMode.CASE, caseMode = CaseMode.SNAKE))
        assertEquals("my_file_name.txt", snake[0].newName)

        val extSwap = BatchRenamerEngine.preview(items, BatchRenameRule(mode = RenameMode.EXTENSION, newExtension = ".md"))
        assertEquals("My File-Name.md", extSwap[0].newName)
    }
}
